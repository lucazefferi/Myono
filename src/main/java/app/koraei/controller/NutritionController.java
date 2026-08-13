package app.koraei.controller;

import app.koraei.dto.MacroTargetForm;
import app.koraei.dto.MealCorrectionForm;
import app.koraei.dto.UploadedImage;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.NutritionService;
import app.koraei.service.UserService;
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
import org.springframework.web.bind.annotation.GetMapping;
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
    private final UserService users;
    private final NutritionCardModel cardModel;
    private final CurrentUserProvider currentUser;

    public NutritionController(NutritionService nutrition, UserService users,
            NutritionCardModel cardModel, CurrentUserProvider currentUser) {
        this.nutrition = nutrition;
        this.users = users;
        this.cardModel = cardModel;
        this.currentUser = currentUser;
    }

    /**
     * The monitor, on its own page.
     *
     * <p>It lived on the dashboard and was the longest card there. Davide asked for it behind an icon
     * in the top bar instead: what somebody has eaten today is asked several times a day and never
     * while reading a training chart, and the card was pushing everything about training down the page.
     *
     * <p>The page is a frame around the same fragment, filled by the same {@link NutritionCardModel} -
     * so the card, its forms and their in-place swaps are the code that already existed.
     */
    @GetMapping("/nutrition")
    public String page(Model model) {
        cardModel.putOn(model, currentUser.get().id(), null);
        return "nutrition/index";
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
        String errorKey = nutrition.log(userId, meal, read(photos));
        return answer(errorKey, htmx, model, redirect);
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
     * Corrects one entry's figures by hand.
     *
     * <p>The pencil beside a row, and the reason it exists is a bill. Deleting and logging again was
     * the documented way to fix a wrong estimate, and logging spends an AI interaction — so an athlete
     * whose photograph was read as 150 g of pasta instead of 100 paid twice: once for the misreading
     * and once for the correction. This path calls no model and spends nothing.
     *
     * <p>No range refusal to report. Out-of-range figures are dropped to null by the form rather than
     * rejected, the same way the estimator drops a reply claiming 40 000 kcal: the athlete is
     * correcting a guess, and an error page about a typo would cost more than the typo.
     */
    @PostMapping("/nutrition/{entryId}/correct")
    public String correct(@PathVariable UUID entryId, @ModelAttribute MealCorrectionForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        nutrition.correct(currentUser.get().id(), entryId, form);
        return answer(null, htmx, model, redirect);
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
    private List<UploadedImage> read(List<MultipartFile> photos) {
        List<UploadedImage> images = new ArrayList<>();
        if (photos == null) {
            return images;
        }
        for (MultipartFile photo : photos) {
            if (photo == null || photo.isEmpty()) {
                continue;
            }
            try {
                images.add(new UploadedImage(photo.getContentType(), photo.getBytes()));
            } catch (IOException e) {
                log.warn("Could not read an uploaded meal photo: {}", e.toString());
            }
        }
        return images;
    }

    /** The card in place for HTMX, a redirect to the dashboard for everyone else. */
    private String answer(String errorKey, String htmx, Model model, RedirectAttributes redirect) {
        if (htmx != null) {
            // Through the shared filler, not by listing attributes here. Listing them here is what
            // made the photo control vanish after the first swap - see NutritionCardModel.
            cardModel.putOn(model, currentUser.get().id(), errorKey);
            return CARD;
        }
        if (errorKey != null) {
            // Survives the redirect, and lands in the model under the same name the swapped
            // fragment uses - so the template has one expression, not two.
            redirect.addFlashAttribute("nutritionError", errorKey);
        }
        return "redirect:/nutrition";
    }
}
