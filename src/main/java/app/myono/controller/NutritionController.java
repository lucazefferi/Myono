package app.myono.controller;

import app.myono.dto.MacroTargetForm;
import app.myono.dto.MealCorrectionForm;
import app.myono.dto.MealLogged;
import app.myono.dto.TextLimits;
import app.myono.security.CurrentUserProvider;
import app.myono.service.NutritionService;
import app.myono.service.UserService;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * Logging what the athlete ate, correcting it, removing a mistake, and the athlete's own targets.
 *
 * <p>The food of the day lives on {@code /diet}, «Alimentazione», since 26/09 (taglio 6), and since 27/09
 * the same monitor is on the home again (Luca: <i>«E rimetti il monitor nutrizionale esteso in
 * homepage»</i>). So every answer knows where it goes back to: {@code /diet}, or the home when the form
 * was the home's ({@code back}, on every form of the card, read from a closed list - anything else is
 * {@code /diet}, as the manual activity reads its own).
 *
 * <p>Three ways out, like every sheet of the application:
 * <ul>
 *   <li><b>done, with HTMX</b>: the container swapped where the athlete is standing - the whole food of
 *       the day ({@link #CARD}), on either page, with its links pointing back to that page - with the
 *       coach's sentence about the meal just logged;</li>
 *   <li><b>refused, with HTMX</b>: the sentence alone, into the sheet that sent it - or, for a meal on the
 *       home, the fold of the monitor, which has the same form and the same slot since 27/09
 *       ({@code HX-Retarget} on its error slot, {@code HX-Reswap: innerHTML}). The sheet is not swapped,
 *       so what was typed and the photo chosen stay where they are (piano del taglio, J4). Which sheet
 *       is said by the method answering, never by the browser. A refusal about the photo says the photo
 *       has to be chosen again, and the page drops it: sending it again would be paid again;</li>
 *   <li><b>without HTMX</b>: a redirect to the page it came from - a meal logged from the home to its
 *       fold ({@code #pasto}), where the coach's sentence about it is; a refusal reopens its sheet
 *       ({@code ?pasto}, the fold on the home; {@code ?correggi}, {@code ?obiettivi}) with what was typed in the flash - cut one
 *       character past its field (S-201: the meal form is multipart, and the form ceiling does not hold
 *       there). A file cannot travel in the flash: the sheet says to choose it again.</li>
 * </ul>
 *
 * <p>No method takes a user id from the request; it always comes from the security context, and the
 * service reaches entries only through {@code (id, userId)} (spec §7.6).
 */
@Controller
public class NutritionController {

    /** The food of the day, on {@code /diet} and on the home: what every action answers with. */
    private static final String CARD = "fragments/nutrition-card :: nutritionCard";

    /** A refusal, alone, for the error slot of the sheet that sent it. */
    private static final String SHEET_ERROR = "fragments/nutrition-card :: sheetError";

    /** The home, the one other page the card is on. Anything else goes back to {@code /diet}. */
    private static final String HOME = NutritionCardModel.HOME;

    /** «Alimentazione», the card's own page. */
    private static final String FOOD_PAGE = NutritionCardModel.FOOD_PAGE;

    /** The meal sheet: its id, its parameter, and its anchor. */
    private static final String MEAL = "pasto";
    /** The sheet of the athlete's own ceilings. */
    private static final String TARGETS = "obiettivi";
    /** The correction of one row, followed by the row's id. */
    private static final String FIX = "fix-";

    /** The refusals that are about the photograph: sending the same one again would be refused again. */
    private static final Set<String> ABOUT_THE_PHOTO = Set.of("nutrition.error.notReadable",
            "nutrition.error.tooManyPhotos", "nutrition.error.notAMealPhoto");

    private final NutritionService nutrition;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final UserService users;
    private final NutritionCardModel cardModel;
    private final CurrentUserProvider currentUser;
    /**
     * L'anello toglie i pasti di ieri sotto l'obiettivo (29/10): un pasto, una correzione, una riga tolta o un obiettivo
     * cambiato lo ricalcolano subito, anche quando cambiano oggi, perché fra mezzanotte e le 04:00 oggi è ancora ieri.
     */
    private final app.myono.service.DashboardService dashboard;
    /** Il Cestino (20/11): un pasto eliminato ci passa, e si ripristina per trenta giorni. */
    private final app.myono.service.TrashService trash;

    public NutritionController(NutritionService nutrition, UserService users,
            NutritionCardModel cardModel, CurrentUserProvider currentUser,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake, app.myono.service.DashboardService dashboard, app.myono.service.TrashService trash) {
        this.trash = trash;
        this.dashboard = dashboard;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.nutrition = nutrition;
        this.users = users;
        this.cardModel = cardModel;
        this.currentUser = currentUser;
    }

    /**
     * "Registra un pasto": a line of text, a photograph of the plate, or both - on today, or since 14/11 on a day up
     * to three back («Registra un pasto passato»).
     *
     * <p>The photographs are passed straight through as bytes and never stored — see
     * {@code MealEstimateService}. Reading them happens before any transaction is opened, because a
     * call to the model takes seconds and a database connection held that long is one another
     * athlete cannot have.
     *
     * <p>The day is read first, before the photo limit spends anything and before a file is read: a day out of reach
     * ({@link NutritionService#dayOfMeal}) is a refusal like the others, with the words and the choice kept.
     *
     * @param back {@code /dashboard} when the form was the home's (the fold of its monitor); anything else is {@code /diet} - the
     *             same on every form of the card
     * @param when the choice under «Registra un pasto passato»: absent while it is closed, which is today
     * @param day  the day from the phone's calendar, {@code 2026-11-13}
     */
    @PostMapping("/nutrition")
    public String logMeal(
            @RequestParam(value = "meal", required = false) String meal,
            @RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            @RequestParam(value = "back", required = false) String back,
            @RequestParam(value = "when", required = false) String when,
            @RequestParam(value = "day", required = false) String day,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect, HttpServletResponse response) {

        UUID userId = currentUser.get().id();
        // What was typed and chosen, for the way back without a script: the choice and the day are short words, and a
        // longer one sent by hand is cut like the meal.
        Map<String, Object> typed = new java.util.HashMap<>();
        typed.put("mealTyped", cut(meal));
        typed.put("mealWhen", cut(when, CHOICE));
        typed.put("mealDay", cut(day, CHOICE));
        Answer answer = new Answer(MEAL, pageOf(back), sentAPhoto(photos), typed, htmx, model, redirect, response);
        // Più foto di quelle che un pasto prende: fermata qui, prima di ogni conto e senza aprirne una (25/11).
        String tooMany = PhotoIntake.overTheMost(photos, PhotoIntake.MEAL);
        if (tooMany != null) {
            return answer.with(tooMany);
        }
        java.time.LocalDate on = nutrition.dayOfMeal(userId, when, day);
        if (on == null) {
            return answer.with("nutrition.error.dayOutOfReach");
        }
        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(userId, photos)) {
            return answer.with("photo.error.tooMany");
        }
        PhotoIntake.Taken taken = read(photos);
        if (taken.refused()) {
            return answer.with(taken.errorKey());
        }
        MealLogged logged = nutrition.log(userId, meal, taken.images(), on);
        dashboard.invalidate(userId);
        return answer.with(logged.errorKey());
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
     * extra zero. A refused form comes back as it was typed ({@code macroTyped}).
     */
    @PostMapping("/nutrition/targets")
    public String saveTargets(@ModelAttribute MacroTargetForm form,
            @RequestParam(value = "back", required = false) String back,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect, HttpServletResponse response) {

        String errorKey = users.updateMacroTargets(currentUser.get().id(), form);
        dashboard.invalidate(currentUser.get().id());
        return new Answer(TARGETS, pageOf(back), false, Map.of("macroTyped", form), htmx, model, redirect,
                response).with(errorKey);
    }

    /** Removes one entry, for something logged that should not have been. It has no refusal. */
    @PostMapping("/nutrition/{entryId}/delete")
    public String delete(@PathVariable UUID entryId,
            @RequestParam(value = "back", required = false) String back,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect, HttpServletResponse response) {

        // Dal Cestino (20/11): copiato, poi eliminato come prima. La frase con «Ripristina»: dopo un rimando la disegna il
        // layout, con lo script la carta scambiata.
        trash.throwAwayMeal(currentUser.get().id(), entryId).ifPresent(id -> {
            if (htmx != null) {
                model.addAttribute("trashedInPlace", id);
            } else {
                redirect.addFlashAttribute("trashedId", id);
            }
        });
        dashboard.invalidate(currentUser.get().id());
        return new Answer(null, pageOf(back), false, Map.of(), htmx, model, redirect, response)
                .with(null);
    }

    /**
     * Corrects what a meal was, and has the figures worked out again from it.
     *
     * <p>The row opens its sheet. It used to take the four macronutrient totals as well and store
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
            @RequestParam(value = "back", required = false) String back,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect, HttpServletResponse response) {

        MealLogged corrected = nutrition.correct(currentUser.get().id(), entryId, form);
        dashboard.invalidate(currentUser.get().id());
        return new Answer(FIX + entryId, pageOf(back), false,
                java.util.Collections.singletonMap("fixTyped", cut(form.getDescription())),
                htmx, model, redirect, response).with(corrected.errorKey());
    }

    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     *
     * <p>The loop that used to live here called {@code getBytes()} on everything and judged it after,
     * so an oversized request was copied into the heap in full and then refused. It was also written
     * out five times, once per controller that takes a photograph.
     */
    private PhotoIntake.Taken read(List<MultipartFile> photos) {
        return intake.from(photos, PhotoIntake.MEAL);
    }

    /**
     * The page the form was sent from, from a closed list: the home, «Pasti e nutrizione» (22/11, Davide: «Insegna terza pagina a
     * cui tornare» - the targets' sheet lives on the meals history too), or {@code /diet} for anything else.
     */
    private static String pageOf(String back) {
        return HOME.equals(back) ? HOME : NutritionCardModel.MEALS_PAGE.equals(back) ? NutritionCardModel.MEALS_PAGE : FOOD_PAGE;
    }

    /** Whether a file was chosen at all: an empty file input still sends one empty part. */
    private static boolean sentAPhoto(List<MultipartFile> photos) {
        return photos != null && photos.stream().anyMatch(photo -> photo != null && !photo.isEmpty());
    }

    /**
     * What was typed into a meal or a correction, for the way back: at most one character past the
     * field, so a refusal for being too long is still one, and a megabyte sent by hand does not travel
     * in the session or in the page (S-201; critica del server al piano, E4).
     */
    private static String cut(String typed) {
        return cut(typed, TextLimits.MEAL_TEXT + 1);
    }

    /** The longest a choice or a day of the meal form can be: «yesterday», «2026-11-13». */
    private static final int CHOICE = 10;

    /** At most {@code most} characters of what came in, or null. */
    private static String cut(String typed, int most) {
        if (typed == null) {
            return null;
        }
        return typed.length() > most ? typed.substring(0, most) : typed;
    }

    /**
     * One answer, whatever the action: see the class comment for the three ways out. An inner class
     * and not a record, because the swap goes through the shared filler and the signed-in athlete.
     */
    private final class Answer {
        private final String sheet;
        private final boolean fromHome;
        private final String page;
        private final boolean withPhoto;
        private final Map<String, Object> typed;
        private final String htmx;
        private final Model model;
        private final RedirectAttributes redirect;
        private final HttpServletResponse response;

        /**
         * @param sheet     the sheet whose refusal this is ({@link #MEAL}, {@link #TARGETS}, {@link #FIX}
         *                  and the row), or null for an action that has none (the X)
         * @param page      the page the form was sent from ({@link #pageOf})
         * @param withPhoto a photograph was sent: it has to be chosen again after a refusal
         * @param typed     what the athlete wrote, under the name the sheet reads it by; it comes back
         *                  only with a refusal
         */
        Answer(String sheet, String page, boolean withPhoto, Map<String, Object> typed,
                String htmx, Model model, RedirectAttributes redirect, HttpServletResponse response) {
            this.sheet = sheet;
            this.page = page;
            this.fromHome = HOME.equals(page);
            this.withPhoto = withPhoto;
            this.typed = typed;
            this.htmx = htmx;
            this.model = model;
            this.redirect = redirect;
            this.response = response;
        }

        String with(String errorKey) {
            if (htmx != null) {
                return errorKey == null ? done() : refusedInPlace(errorKey);
            }
            if (errorKey != null) {
                // Survives the redirect, and lands in the model under the same names the sheet reads:
                // the page opens it and draws what was typed.
                redirect.addFlashAttribute("nutritionError", errorKey);
                redirect.addFlashAttribute("nutritionSheet", sheet);
                if (withPhoto) {
                    redirect.addFlashAttribute("photoAgain", true);
                }
                typed.forEach((name, value) -> {
                    if (value != null) {
                        redirect.addFlashAttribute(name, value);
                    }
                });
                return "redirect:" + page() + "?" + parameterOf(sheet) + "#" + sheet;
            }
            // A meal lands on the meals on /diet, and on the card on the home, where its figures moved. Until
            // 02/10 it landed on the coach's sentence about it, in the meal's fold on the home: the sentence
            // is gone (MealLogged), and the fold stays closed.
            // «Pasti e nutrizione» non ha la carta: si torna allo storico, sotto alla riga degli obiettivi.
            if (NutritionCardModel.MEALS_PAGE.equals(page)) {
                return "redirect:" + page() + "#andamento";
            }
            return "redirect:" + page() + (MEAL.equals(sheet) && !fromHome ? "#pasti" : "#nutrition");
        }

        /** The page the form was sent from: the home, «Pasti e nutrizione», or {@code /diet}. */
        private String page() {
            return page;
        }

        /**
         * The container swapped, with everything the page draws in it. Through the shared filler, not
         * by listing attributes here: listing them here is what made the photo control vanish after
         * the first swap - see {@link NutritionCardModel}. The same container on both pages, with its
         * links pointing back to the one it was sent from.
         */
        private String done() {
            cardModel.putSwapOn(model, currentUser.get().id(), fromHome);
            return CARD;
        }

        private String refusedInPlace(String errorKey) {
            model.addAttribute("nutritionError", errorKey);
            model.addAttribute("photoAgain", withPhoto
                    && (errorKey.startsWith("photo.") || ABOUT_THE_PHOTO.contains(errorKey)));
            response.setHeader("HX-Retarget", "#" + sheet + "-error");
            response.setHeader("HX-Reswap", "innerHTML");
            return SHEET_ERROR;
        }
    }

    /** The query parameter that opens a sheet from the server: {@code ?pasto}, {@code ?correggi=id}. */
    private static String parameterOf(String sheet) {
        if (sheet.startsWith(FIX)) {
            return "correggi=" + sheet.substring(FIX.length());
        }
        return sheet + "=true";
    }
}
