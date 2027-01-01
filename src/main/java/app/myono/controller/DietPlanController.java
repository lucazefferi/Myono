package app.myono.controller;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.myono.dto.AthleteNow;
import app.myono.dto.DietMealTyped;
import app.myono.dto.DietToday;
import app.myono.dto.WrittenDiet;
import app.myono.security.CurrentUserProvider;
import app.myono.service.AthleteClock;
import app.myono.service.DietPlanStore;
import app.myono.service.DietVisionService;
import app.myono.service.PlanFeatures;

/**
 * «Alimentazione»: the food of today, and the plan a nutritionist wrote.
 *
 * <p>Since 26/09 (taglio 6, the mock's page 15) the nutrition monitor lives here: what was eaten today
 * against the target, the coach's reading of it, the meals, the seven days before and the athlete's own
 * targets - and under them the written plan, which is what the day was supposed to be. It was «Scheda
 * alimentare», a page for the plan alone. Since 27/09 the same monitor, the same fragment and the same
 * filler, is on the home again as well (Luca: <i>«E rimetti il monitor nutrizionale esteso in
 * homepage»</i>); what only this page has is the plan.
 *
 * <p><b>The sheets the server opens.</b> Every thing written on this page is written in a sheet - a
 * meal, the correction of one, the targets, the week, the scan - and each opens from its parameter as
 * well as from its command ({@code ?pasto}, {@code ?correggi=id}, {@code ?obiettivi}, {@code ?settimana},
 * {@code ?scheda}): without a script the command is a link, and the server sends the sheet open. One at
 * a time, and a refusal's own sheet first. {@code ?correggi} names a meal: only today's meals of this
 * athlete have a sheet on the page, and the name is only compared with their ids, so anything else -
 * another athlete's id, yesterday's, a typo - opens nothing, and is not an error page.
 *
 * <p><b>The coach's reading of the food.</b> Since 01/12 written only by its button, «Come sto andando?»
 * (Davide: «Alimentazione deve essere a zero»): the page asks for nothing as it paints. Until then the eating box's
 * advice was written the first time this page or the home was opened after the day of eating turned at 04:00.
 *
 * <p>No method takes a user id from the request: it comes from the security context every time
 * (spec §7.6).
 */
@Controller
public class DietPlanController {

    private final DietVisionService scanner;
    /** Il Cestino (20/11): il piano alimentare eliminato ci passa, e si ripristina per trenta giorni. */
    private final app.myono.service.TrashService trash;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final DietPlanStore store;
    private final CurrentUserProvider currentUser;
    private final CurrentAthlete athlete;
    private final NutritionCardModel cardModel;

    /** Cosa può il piano dell'atleta (22/11, lotto 6); tutto aperto nelle prove che costruiscono la classe a mano. */
    private PlanFeatures features = PlanFeatures.everything();

    @org.springframework.beans.factory.annotation.Autowired
    public void setPlanFeatures(PlanFeatures features) {
        this.features = features;
    }

    /** The meal said in chat, typed in the sheet when the chat's link opens it (21/12); none in hand-built tests. */
    private app.myono.service.MealMention mealMention;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setMealMention(app.myono.service.MealMention mealMention) {
        this.mealMention = mealMention;
    }

    public DietPlanController(DietVisionService scanner, DietPlanStore store,
            CurrentUserProvider currentUser, CurrentAthlete athlete,
            NutritionCardModel cardModel,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake, app.myono.service.TrashService trash) {
        this.trash = trash;
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.scanner = scanner;
        this.store = store;
        this.currentUser = currentUser;
        this.athlete = athlete;
        this.cardModel = cardModel;
    }

    @GetMapping("/diet")
    public String page(@RequestParam Map<String, String> asked, Model model) {
        UUID userId = currentUser.get().id();
        // The food of the day, through the one filler the swaps use too. Nothing is asked of the coach as the page paints:
        // the reading of the food is written by its button only, since 01/12.
        cardModel.putOn(model, userId);
        String open = NutritionCardModel.sheetToOpen(model, asked);
        model.addAttribute("openSheet", open);
        if (mealMention != null && "pasto".equals(open)) {
            mealMention.typedFor(userId, uuidOf(asked.get("dalla")))
                    .ifPresent(meal -> model.addAttribute("mealPrefill", meal));
        }
        if ("settimana".equals(open)) {
            cardModel.putTrendOn(model, userId, asked);
        }
        return "diet/index";
    }

    private static UUID uuidOf(String text) {
        if (text == null || text.length() != 36) {
            return null;
        }
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException unreadable) {
            return null;
        }
    }

    /**
     * «Piano alimentare» (22/11, Davide: «Piano alimentare pagina sua»): il piano della nutrizionista, quello che dice per oggi e
     * la scansione, in una pagina sua. Fino ad allora stava in fondo al monitor ({@code /diet}).
     */
    @GetMapping("/diet/piano")
    public String plan(@RequestParam Map<String, String> asked, Model model) {
        UUID userId = currentUser.get().id();
        AthleteNow now = athlete.now();
        WrittenDiet plan = store.current(userId);
        model.addAttribute("diet", plan);
        // Il monitor del piano alimentare è da Pro in su (22/11, lotto 6): al Gratuito non si carica né si corregge un piano, e
        // «Oggi mangi» non c'è. Il piano già caricato resta suo: si legge, e si elimina.
        boolean monitored = features.allows(userId, PlanFeatures.Feature.DIET_PLAN);
        model.addAttribute("dietPlanInThePlan", monitored);
        // What to eat today, read against the athlete's own clock rather than the server's - the
        // whole point of the box is that it says which meal is next, and "next" is a local question.
        model.addAttribute("dietToday", monitored ? DietToday.of(plan,
                AthleteClock.dayOfEatingAt(now.moment()).getDayOfWeek(), now.time()) : null);
        model.addAttribute("dietScanAvailable", monitored && scanner.isAvailable());
        // Il solo foglio della pagina è la scansione: rifiutata, o chiesta con ?scheda.
        model.addAttribute("openSheet", model.getAttribute("dietScanError") != null || asked.containsKey("scheda")
                ? "scheda" : null);
        return "diet/plan";
    }

    /**
     * «Pasti e nutrizione» (22/11, Davide: *«compartimentare ogni sezione [...] pasti e nutrizione deve aprire lo storico con il
     * comando per impostare i tetti»*): lo storico dei pasti in una pagina sua, con le stesse pastiglie del foglio (Macro / Kcal,
     * S · M · Tutto) e la riga degli obiettivi, con il loro foglio. Il monitor di oggi resta {@code /diet}, e il piano alimentare
     * la sua voce.
     */
    @GetMapping("/diet/pasti")
    public String meals(@RequestParam Map<String, String> asked, Model model) {
        UUID userId = currentUser.get().id();
        // Il foglio degli obiettivi vive anche qui (22/11): il riempitore della carta gli dà i tetti, la stima e un rifiuto
        // tornato nel flash; poi la pagina dice che è lei, perché il modulo torni qui e non al monitor.
        cardModel.putOn(model, userId);
        model.addAttribute("foodPage", NutritionCardModel.MEALS_PAGE);
        // Il solo foglio di questa pagina è quello degli obiettivi: ?settimana delle pastiglie o ?pasto non aprono niente qui.
        String open = NutritionCardModel.sheetToOpen(model, asked);
        model.addAttribute("openSheet", "obiettivi".equals(open) ? open : null);
        cardModel.putTrendOn(model, userId, asked);
        return "diet/meals";
    }

    /**
     * Il contenuto del foglio «Il tuo storico», per lo scambio: quando il foglio si apre, e a ogni pastiglia (Macro / Kcal,
     * S · M · All). {@code da} dice da quale pagina - la home o questa - perché i collegamenti senza script tornino lì; il
     * server lo legge da un elenco di due, non lo scrive chi chiede.
     */
    @GetMapping("/diet/storico")
    public String history(@RequestParam Map<String, String> asked, Model model) {
        model.addAttribute("foodPage", "home".equals(asked.get("da")) ? NutritionCardModel.HOME
                : "pasti".equals(asked.get("da")) ? NutritionCardModel.MEALS_PAGE : NutritionCardModel.FOOD_PAGE);
        cardModel.putTrendOn(model, currentUser.get().id(), asked);
        return "fragments/nutrition-card :: history";
    }

    /** The bars on the tile «Storico» of the home, when its fold opens ({@link NutritionCardModel#putPeekOn}). */
    @GetMapping("/diet/storico/anteprima")
    public String historyPeek(Model model) {
        cardModel.putPeekOn(model, currentUser.get().id());
        return "fragments/nutrition-card :: historyPeek";
    }

    /**
     * Reads the plan a nutritionist gave the athlete, from a photograph of it.
     *
     * <p>The photographs are read into memory here and never stored — same as the gym-schedule scan
     * and the meal pictures. Reading them happens before any transaction is opened, because the call
     * to the model takes seconds and a database connection held that long is one another athlete
     * cannot have.
     */
    @PostMapping("/diet/scan")
    public String scan(@RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            RedirectAttributes redirect, HttpServletRequest request, HttpServletResponse response) {
        // Con lo script il modulo parte con HTMX, perché l'invio si veda (DA-FARE §35): a lui HX-Redirect.
        return HtmxRedirect.answer(scanned(photos, redirect), redirect, request, response);
    }

    private String scanned(List<MultipartFile> photos, RedirectAttributes redirect) {
        // Prima di tutto, anche prima del tetto delle foto: una richiesta del Gratuito non legge niente (22/11, lotto 6).
        if (!features.allows(currentUser.get().id(), PlanFeatures.Feature.DIET_PLAN)) {
            return refusedScan(PlanFeatures.Feature.DIET_PLAN.messageKey(), redirect);
        }
        // Più pagine di quelle che una lettura prende: fermata prima del tetto e senza aprirne una (25/11).
        String tooMany = PhotoIntake.overTheMost(photos, PhotoIntake.DIET);
        if (tooMany != null) {
            return refusedScan(tooMany, redirect);
        }
        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(currentUser.get().id(), photos)) {
            return refusedScan("photo.error.tooMany", redirect);
        }
        PhotoIntake.Taken taken = read(photos);
        if (taken.refused()) {
            return refusedScan(taken.errorKey(), redirect);
        }
        String errorKey = scanner.scan(currentUser.get().id(), taken.images());
        if (errorKey != null) {
            return refusedScan(errorKey, redirect);
        }
        redirect.addFlashAttribute("dietSuccess", "diet.scan.saved");
        return "redirect:/diet/piano#piano";
    }

    /**
     * Toglie il piano alimentare caricato (13/11, Luca: «Non è possibile eliminare un piano alimentare caricato. Aggiungi
     * l'opzione per eliminare il piano alimentare caricato, così che io possa caricarne uno nuovo»). Il piano è quello
     * dell'atleta della sessione: nessun id arriva dal modulo. La conferma la chiede la pagina, e si torna a «Fotografa o
     * carica il piano».
     */
    @PostMapping("/diet/plan/delete")
    public String forget(RedirectAttributes redirect) {
        // Dal Cestino (20/11): copiato, poi eliminato come prima; la frase con «Ripristina» la disegna il layout.
        trash.throwAwayDietPlan(currentUser.get().id()).ifPresent(id -> redirect.addFlashAttribute("trashedId", id));
        return "redirect:/diet/piano#piano";
    }

    /**
     * Updates one meal of the current plan without accepting either a plan id or a user id from
     * the request. The day and the ordinal identify a row only inside the authenticated athlete's
     * latest plan; the store validates both again before writing the complete normalized document.
     *
     * <p><b>Un rifiuto torna nel pasto che l'ha fatto</b> (26/09, taglio 6, D7a): il redirect porta
     * all'ancora del pasto ({@code #pasto-MONDAY-1}; {@code ogni} per una scheda di un giorno solo), la
     * sua piega nasce aperta con quello che era stato scritto ({@link DietMealTyped}) e la frase sopra al
     * salva. Prima la frase stava in cima alla pagina e i campi tornavano com'erano nel database. Il
     * modulo porta anche quando è stata scritta la scheda ({@code writtenAt}): una modifica pensata su
     * una scheda non finisce su quella che l'ha sostituita ({@code DietPlanStore.updateMeal}).
     */
    @PostMapping("/diet/meal")
    public String updateMeal(@RequestParam(value = "writtenAt", required = false) String writtenAt,
            @RequestParam(defaultValue = "") String day,
            @RequestParam int mealIndex,
            @RequestParam String name,
            @RequestParam(defaultValue = "") String alternative,
            @RequestParam(value = "food", required = false) List<String> foods,
            @RequestParam(value = "amount", required = false) List<String> amounts,
            RedirectAttributes redirect) {
        String errorKey = features.allows(currentUser.get().id(), PlanFeatures.Feature.DIET_PLAN)
                ? store.updateMeal(currentUser.get().id(), writtenAt, day, mealIndex, name, alternative, foods, amounts)
                : PlanFeatures.Feature.DIET_PLAN.messageKey();
        String at = anchorOf(day, mealIndex);
        // La giornata del pasto si riapre, rifiuto o no: le giornate arrivano chiuse (25/10), e il redirect porta qui.
        redirect.addFlashAttribute("dietMealAt", at);
        if (errorKey != null) {
            redirect.addFlashAttribute("dietMealError", errorKey);
            redirect.addFlashAttribute("dietMealTyped",
                    DietMealTyped.of(at, name, foods, amounts, alternative));
        } else {
            redirect.addFlashAttribute("dietSuccess", "diet.edit.saved");
        }
        return "redirect:/diet/piano#pasto-" + at;
    }

    /**
     * Il nome di un pasto nella pagina, dal giorno e dalla posizione che il modulo manda: il giorno solo
     * se è un giorno della settimana, così niente di scritto a mano arriva nell'indirizzo del redirect.
     */
    static String anchorOf(String day, int mealIndex) {
        String which = "ogni";
        if (day != null && !day.isBlank()) {
            try {
                which = java.time.DayOfWeek.valueOf(day.strip().toUpperCase(java.util.Locale.ROOT)).name();
            } catch (IllegalArgumentException notADay) {
                which = "ogni";
            }
        }
        return which + "-" + Math.max(0, mealIndex);
    }

    /**
     * A scan that did not go through comes back in its sheet, open, with the sentence inside it and the
     * word that the pages have to be chosen again: a file does not travel in the flash. It was a
     * sentence at the top of the page, over a fold that had closed again.
     */
    private static String refusedScan(String errorKey, RedirectAttributes redirect) {
        redirect.addFlashAttribute("dietScanError", errorKey);
        return "redirect:/diet/piano?scheda=true#scheda";
    }

    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     *
     * <p>The loop that used to live here called {@code getBytes()} on everything and judged it after,
     * so an oversized request was copied into the heap in full and then refused. It was also written
     * out five times, once per controller that takes a photograph.
     */
    private PhotoIntake.Taken read(List<MultipartFile> photos) {
        return intake.from(photos, PhotoIntake.DIET);
    }
}
