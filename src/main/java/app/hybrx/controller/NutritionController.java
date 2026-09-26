package app.hybrx.controller;

import app.hybrx.dto.MacroTargetForm;
import app.hybrx.dto.MealCorrectionForm;
import app.hybrx.dto.MealLogged;
import app.hybrx.dto.TextLimits;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.NutritionService;
import app.hybrx.service.UserService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
 * <p><b>Un rifiuto torna com'era scritto, nella piega che l'ha fatto</b> (26/09, taglio 6, D2 e D3):
 * il pasto con le sue parole, la correzione con il testo nuovo, gli obiettivi con i numeri arrivati -
 * e la frase dentro quella piega, non in cima alla carta. Quale piega lo dice il metodo che risponde
 * ({@code nutritionSheet}), mai un parametro del browser; i valori scritti sono tagliati un carattere
 * oltre il loro campo prima del flash e del modello, come chiede S-201: il modulo del pasto è multipart,
 * e il tetto dei moduli lì non vale.
 *
 * <p>No method takes a user id from the request; it always comes from the security context, and the
 * service reaches entries only through {@code (id, userId)} (spec §7.6).
 */
@Controller
public class NutritionController {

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
        Map<String, Object> typed = java.util.Collections.singletonMap("mealTyped", cut(meal));
        if (photoLimit.blocks(userId, photos)) {
            return answer("photo.error.tooMany", null, MEAL, typed, htmx, model, redirect);
        }
        PhotoIntake.Taken taken = read(photos);
        if (taken.refused()) {
            return answer(taken.errorKey(), null, MEAL, typed, htmx, model, redirect);
        }
        MealLogged logged = nutrition.log(userId, meal, taken.images());
        return answer(logged.errorKey(), logged.advice(), MEAL, typed, htmx, model, redirect);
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
        return answer(errorKey, null, TARGETS, Map.of("macroTyped", form), htmx, model, redirect);
    }

    /** Removes one entry, for something logged that should not have been. */
    @PostMapping("/nutrition/{entryId}/delete")
    public String delete(@PathVariable UUID entryId,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        nutrition.delete(currentUser.get().id(), entryId);
        return answer(null, null, null, Map.of(), htmx, model, redirect);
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
        return answer(corrected.errorKey(), corrected.advice(), FIX + entryId,
                java.util.Collections.singletonMap("fixTyped", cut(form.getDescription())),
                htmx, model, redirect);
    }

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

    /** The fold that logs a meal, on the card: where its refusal is read. */
    private static final String MEAL = "pasto";
    /** The fold of the athlete's own ceilings. */
    private static final String TARGETS = "obiettivi";
    /** The correction of one row, followed by the row's id. */
    private static final String FIX = "fix-";

    /**
     * What was typed into a meal or a correction, for the way back: at most one character past the
     * field, so a refusal for being too long is still one, and a megabyte sent by hand does not travel
     * in the session or in the page (S-201; critica del server al piano, E4).
     */
    private static String cut(String typed) {
        if (typed == null) {
            return null;
        }
        return typed.length() > TextLimits.MEAL_TEXT + 1 ? typed.substring(0, TextLimits.MEAL_TEXT + 1) : typed;
    }

    /**
     * The card in place for HTMX, a redirect to the dashboard for everyone else.
     *
     * @param advice the coach's sentence about the meal just logged, shown once; null everywhere
     *               else, because saving a target or deleting a row is not a meal to have an
     *               opinion about
     * @param sheet  the fold whose refusal this is ({@link #MEAL}, {@link #TARGETS}, {@link #FIX} and
     *               the row): the sentence is read there, and the fold opens
     * @param typed  what the athlete wrote, under the name the card reads it by; it comes back only
     *               with a refusal
     */
    private String answer(String errorKey, String advice, String sheet, Map<String, Object> typed,
            String htmx, Model model, RedirectAttributes redirect) {
        if (htmx != null) {
            // Put on the model before the filler, which reads them and never writes over them - see
            // NutritionCardModel. Listing the card's attributes here is what made the photo control
            // vanish after the first swap.
            model.addAttribute("nutritionError", errorKey);
            model.addAttribute("nutritionAdvice", advice);
            if (errorKey != null) {
                model.addAttribute("nutritionSheet", sheet);
                typed.forEach(model::addAttribute);
            }
            cardModel.putOn(model, currentUser.get().id());
            return CARD;
        }
        if (errorKey != null) {
            // Survives the redirect, and lands in the model under the same names the swapped
            // fragment uses - so the template has one expression, not two.
            redirect.addFlashAttribute("nutritionError", errorKey);
            redirect.addFlashAttribute("nutritionSheet", sheet);
            typed.forEach((name, value) -> {
                if (value != null) {
                    redirect.addFlashAttribute(name, value);
                }
            });
        }
        if (advice != null) {
            redirect.addFlashAttribute("nutritionAdvice", advice);
        }
        return "redirect:/dashboard#nutrition";
    }
}
