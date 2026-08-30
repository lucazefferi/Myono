package app.hybrx.controller;

import app.hybrx.dto.MacroTargetForm;
import app.hybrx.dto.MealCorrectionForm;
import app.hybrx.dto.MealLogged;
import app.hybrx.dto.UploadedImage;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.NutritionService;
import app.hybrx.service.UserService;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Logging what the athlete ate, and removing a mistake.
 *
 * <p>Answers twice like every other action in the application: the card alone for HTMX, swapped
 * where the athlete is standing, and a redirect to the dashboard for a plain form post. Logging a
 * meal must not scroll them back to the top of the page they were reading.
 *
 * <p>No method takes a user id from the request; it always comes from the security context, and the
 * service reaches entries only through {@code (id, userId)} (spec §7.6).
 */
@Controller
public class NutritionController {

    private static final Logger log = LoggerFactory.getLogger(NutritionController.class);

    /** The fragment every action answers with. */
    private static final String CARD = "fragments/nutrition-card :: nutritionCard";

    private final NutritionService nutrition;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final UserService users;
    private final NutritionCardModel cardModel;
    private final CurrentUserProvider currentUser;

    public NutritionController(NutritionService nutrition, UserService users,
            NutritionCardModel cardModel, CurrentUserProvider currentUser,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake) {
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.nutrition = nutrition;
        this.users = users;
        this.cardModel = cardModel;
        this.currentUser = currentUser;
    }

    /**
     * "Registra un pasto": a line of text, a photograph of the plate, or both.
     *
     * <p>The photographs are passed straight through as bytes and never stored — see
     * {@code MealEstimateService}. Reading them happens before any transaction is opened, because a
     * call to the model takes seconds and a database connection held that long is one another
     * athlete cannot have.
     */
    @PostMapping("/nutrition")
    public String logMeal(
            @RequestParam(value = "meal", required = false) String meal,
            @RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        UUID userId = currentUser.get().id();
        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(userId, photos)) {
            return answer("photo.error.tooMany", null, htmx, model, redirect);
        }
        PhotoIntake.Taken taken = read(photos);
        if (taken.refused()) {
            return answer(taken.errorKey(), null, htmx, model, redirect);
        }
        MealLogged logged = nutrition.log(userId, meal, taken.images());
        return answer(logged.errorKey(), logged.advice(), htmx, model, redirect);
    }

    /**
     * The athlete's own ceilings, replacing the estimate.
     *
     * <p>Each field is optional and an empty one is not "zero" but "work it out for me", which is why
     * nothing here defaults a missing parameter. Somebody who wants 200 g of protein types 200 into
     * one box and leaves the rest alone; clearing it later hands that number back to the formula.
     *
     * <p>The refusal is a range check and nothing more. This application gives no dietary advice, so
     * it has no opinion on whether 200 g of protein is wise — only on whether the athlete typed an
     * extra zero.
     */
    @PostMapping("/nutrition/targets")
    public String saveTargets(@ModelAttribute MacroTargetForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        String errorKey = users.updateMacroTargets(currentUser.get().id(), form);
        return answer(errorKey, htmx, model, redirect);
    }

    /** Removes one entry, for something logged that should not have been. */
    @PostMapping("/nutrition/{entryId}/delete")
    public String delete(@PathVariable UUID entryId,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        nutrition.delete(currentUser.get().id(), entryId);
        return answer(null, htmx, model, redirect);
    }

    /**
     * Corrects what a meal was, and has the figures worked out again from it.
     *
     * <p>The pencil beside a row. It used to take the four macronutrient totals as well and store
     * whatever was typed, which asked the athlete for the one thing they came here to be told —
     * Davide: <i>"i macro deve poi ricalcolarli lui, se usa l'app apposta per calcolarli"</i>. Now it
     * takes the words, and the numbers follow from them.
     *
     * <p>Answered like a meal being logged, because that is what it now is: an error when the words
     * could not be read, and the coach's sentence when there is one. Correcting to something already
     * on file spends nothing and says nothing, exactly as retyping a known meal does.
     */
    @PostMapping("/nutrition/{entryId}/correct")
    public String correct(@PathVariable UUID entryId, @ModelAttribute MealCorrectionForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        MealLogged corrected = nutrition.correct(currentUser.get().id(), entryId, form);
        return answer(corrected.errorKey(), corrected.advice(), htmx, model, redirect);
    }

    /**
     * Reads the uploads into memory, once.
     *
     * <p>{@code getBytes()} rather than a stream because every image has to be base64-encoded into
     * the request to the model anyway, and the size is capped twice: Spring rejects anything over
     * {@code spring.servlet.multipart.max-file-size} before this method runs, and the shared photo
     * rules refuse anything over their own, smaller limit.
     *
     * <p>Empty parts are dropped rather than rejected: a browser sends an empty file part for a file
     * input the athlete did not fill in, and that is not an error worth a message.
     */
    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     *
     * <p>The loop that used to live here called {@code getBytes()} on everything and judged it after,
     * so an oversized request was copied into the heap in full and then refused. It was also written
     * out five times, once per controller that takes a photograph.
     */
    private PhotoIntake.Taken read(List<MultipartFile> photos) {
        return intake.from(photos);
    }

    /** The card in place for HTMX, a redirect to the dashboard for everyone else. */
    private String answer(String errorKey, String htmx, Model model, RedirectAttributes redirect) {
        return answer(errorKey, null, htmx, model, redirect);
    }

    /**
     * @param advice the coach's sentence about the meal just logged, shown once; null everywhere
     *               else, because saving a target or deleting a row is not a meal to have an
     *               opinion about
     */
    private String answer(String errorKey, String advice, String htmx, Model model,
            RedirectAttributes redirect) {
        if (htmx != null) {
            // Through the shared filler, not by listing attributes here. Listing them here is what
            // made the photo control vanish after the first swap - see NutritionCardModel.
            cardModel.putOn(model, currentUser.get().id(), errorKey, advice);
            return CARD;
        }
        if (errorKey != null) {
            // Survives the redirect, and lands in the model under the same name the swapped
            // fragment uses - so the template has one expression, not two.
            redirect.addFlashAttribute("nutritionError", errorKey);
        }
        if (advice != null) {
            redirect.addFlashAttribute("nutritionAdvice", advice);
        }
        return "redirect:/dashboard#nutrition";
    }
}
