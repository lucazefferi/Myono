package app.hybrx.controller;

import app.hybrx.dto.WorkoutStart;
import app.hybrx.dto.PlanSaveForm;
import app.hybrx.dto.ScannedSchedule;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.dto.AthleteIntakeForm;
import app.hybrx.service.GymPlanWriter;
import app.hybrx.service.UserService;
import app.hybrx.service.ScheduleVisionService;
import app.hybrx.service.TrainingPlanService;
import app.hybrx.service.WorkoutSessionService;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The gym schedules: the library, the builder, and every edit to a template.
 *
 * <p>Every edit answers in two ways, and the reason is the athlete's place on the page. A plain
 * form post replies with a redirect, which reloads the whole builder and jumps back to the top —
 * fine for a page with one form, wrong for a schedule where removing the third set of the fifth
 * exercise threw the athlete back to the plan's title. When the request comes from HTMX the
 * builder fragment alone comes back and is swapped in place, so the page does not move. Without
 * JavaScript the redirect is still the only sane answer to a form post, and every button keeps
 * working — which matters in a gym, on whatever connection the gym has.
 *
 * <p>No method takes a user id from the request. It always comes from the security context, and
 * the service reaches exercises and sets through the caller's own plan, so an id from somebody
 * else's schedule is simply not found (spec §7.6).
 *
 * <p>Running a schedule (Tracker) is a different aggregate with its own controller: once "Esegui"
 * copies the template into a session, this controller has nothing left to do with it.
 */
@Controller
public class TrainingPlanController {

    private static final Logger log = LoggerFactory.getLogger(TrainingPlanController.class);

    /** The fragment every in-place edit answers with. */
    private static final String BUILDER = "fragments/plan-builder :: builder";

    private final TrainingPlanService plans;
    private final PhotoUploadLimit photoLimit;
    private final PhotoIntake intake;
    private final WorkoutSessionService sessions;
    private final ScheduleVisionService vision;
    private final GymPlanWriter writer;
    private final UserService users;
    private final CurrentUserProvider currentUser;

    public TrainingPlanController(
            TrainingPlanService plans, WorkoutSessionService sessions,
            ScheduleVisionService vision, GymPlanWriter writer, UserService users,
            CurrentUserProvider currentUser,
            PhotoUploadLimit photoLimit,
            PhotoIntake intake) {
        this.photoLimit = photoLimit;
        this.intake = intake;
        this.plans = plans;
        this.sessions = sessions;
        this.vision = vision;
        this.writer = writer;
        this.users = users;
        this.currentUser = currentUser;
    }

    @GetMapping("/plans")
    public String list(Model model) {
        model.addAttribute("plans", plans.all(currentUser.get().id()));
        model.addAttribute("scanAvailable", vision.isAvailable());
        return "plan/list";
    }

    /**
     * One schedule.
     *
     * <p>A schedule that is not the caller's produces the same redirect as one that never existed:
     * telling the two apart would confirm that somebody else's id is real.
     */
    @GetMapping("/plans/{planId}")
    public String open(@PathVariable UUID planId, Model model) {
        UUID userId = currentUser.get().id();
        return plans.find(userId, planId)
                .map(plan -> {
                    model.addAttribute("plan", plan);
                    model.addAttribute("scanAvailable", vision.isAvailable());
                    // The "have Hybrx write it" card, and how many days it offers by default: the
                    // athlete's own declared strength sessions a week, so the schedule and the
                    // proposed week agree about how often they train.
                    model.addAttribute("writeAvailable", writer.isAvailable());
                    model.addAttribute("suggestedDays", writer.suggestedDays(userId));
                    model.addAttribute("mostDays", GymPlanWriter.MOST_DAYS);
                    // The three questions, pre-filled with what was answered last time.
                    model.addAttribute("intake", users.getIntake(userId));
                    return "plan/index";
                })
                .orElse("redirect:/plans");
    }

    @GetMapping("/plans/new")
    public String newPlan() {
        return "plan/new";
    }

    @PostMapping("/plans/new")
    public String createStarted(
            @ModelAttribute PlanSaveForm form,
            RedirectAttributes redirect) {
        return plans.createStarted(currentUser.get().id(), form)
                .map(id -> {
                    redirect.addFlashAttribute("savedKey", "saved.plan");
                    return "redirect:/plans/" + id;
                })
                .orElse("redirect:/plans");
    }

    @PostMapping("/plans")
    public String create(@RequestParam(required = false) String name) {
        return plans.create(currentUser.get().id(), name)
                .map(id -> "redirect:/plans/" + id)
                .orElse("redirect:/plans");
    }

    /**
     * The one Save on the page: the schedule's name, every exercise and every set at once.
     *
     * <p>It replaces a Save per row. A session of five exercises with four sets each was
     * twenty-six buttons, and the athlete had to remember which of them they had pressed - so the
     * complaint was always the same, that edits had not saved. The rename endpoint is gone with
     * them; there is nothing left that changes one field on its own.
     *
     * <p>The fields are not inside this form in the markup. They sit in the rows where they are
     * read, each carrying {@code form="plan-save"}, which is what lets the add and remove buttons
     * keep their own forms - a form inside a form is not valid HTML and the browser silently drops
     * the inner one.
     */
    @PostMapping("/plans/{planId}/save")
    public String save(@PathVariable UUID planId, @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect) {
        plans.saveAll(currentUser.get().id(), planId, form);
        // "Scheda salvata", next to the button that was pressed. Asked for because the page comes
        // back looking exactly as it went - the fields already held what was typed - so there was
        // nothing on screen to tell the athlete the press had landed. Both routes are covered: the
        // model for the fragment HTMX swaps in, the flash for the redirect a browser without
        // scripting follows.
        model.addAttribute("savedKey", "saved.plan");
        redirect.addFlashAttribute("savedKey", "saved.plan");
        return answer(planId, null, null, htmx, model);
    }

    /**
     * Salva quello che l'atleta ha scritto, prima di fare qualsiasi altra cosa al costruttore.
     *
     * <p>Ogni comando di questa pagina — il "+" che apre una serie, le frecce che spostano un
     * esercizio, la crocetta che ne toglie una — risponde rimpiazzando il costruttore intero. Finche'
     * non c'era questo, premerne uno buttava via tutto quello che era stato digitato e non ancora
     * salvato: <i>"risolvi il problema dei +, frecce ecc"</i>. E' sempre stato cosi', ma da quando le
     * serie nascono gia' compilabili il gesto naturale e' "scrivo, premo +, scrivo", che e'
     * esattamente la sequenza che perdeva.
     *
     * <p>I campi arrivano perche' il markup li allega con {@code hx-include}: il browser onora
     * l'attributo {@code form} e HTMX no, quindi senza quel selettore non partirebbero.
     *
     * <p>Tollerante per costruzione. Un comando arrivato senza campi — un browser senza script, una
     * richiesta a mano — non deve cancellare niente: {@code saveAll} lascia stare le righe che il
     * modulo non nomina, e un nome vuoto non sovrascrive quello che c'e'. Il comando fa il suo
     * mestiere comunque.
     */
    private void keepWhatWasTyped(UUID planId, PlanSaveForm form) {
        if (form == null || form.getName() == null || form.getName().isBlank()) {
            return;
        }
        plans.saveAll(currentUser.get().id(), planId, form);
    }

    @PostMapping("/plans/{planId}/delete")
    public String delete(@PathVariable UUID planId) {
        plans.delete(currentUser.get().id(), planId);
        return "redirect:/plans";
    }

    /**
     * Imports a photographed schedule from the library as a brand-new plan.
     *
     * <p>The slow vision request happens before the short database transaction that stores the
     * imported plan, so reading a photo never holds a connection from the application pool.
     */
    @PostMapping("/plans/import")
    public String importPlan(
            @RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            RedirectAttributes redirect) {

        UUID userId = currentUser.get().id();
        if (photoLimit.blocks(userId, photos)) {
            redirect.addFlashAttribute("scanError", "photo.error.tooMany");
            return "redirect:/plans#nuova";
        }

        ScannedSchedule scanned = read(userId, photos);
        if (!scanned.isRead()) {
            if (scanned.messageKey() != null) {
                redirect.addFlashAttribute("scanError", scanned.messageKey());
            }
            return "redirect:/plans#nuova";
        }

        return plans.createScanned(userId, scanned.exercises())
                .map(id -> "redirect:/plans/" + id)
                .orElseGet(() -> {
                    redirect.addFlashAttribute("scanError", "plan.scan.error.couldNotCreate");
                    return "redirect:/plans#nuova";
                });
    }

    /**
     * "Analizza": reads photographs of an existing schedule and appends what they say.
     *
     * <p>Several at once, because a schedule is routinely two sheets or four screenshots — see
     * {@link ScheduleVisionService}, which sends them as pages of one document rather than as
     * separate scans.
     *
     * <p>The images are passed straight through as bytes and never stored. Reading them happens
     * before any transaction is opened, because the call to the model takes seconds and a database
     * connection held that long is one another athlete cannot have.
     */
    @PostMapping("/plans/{planId}/scan")
    public String scan(@PathVariable UUID planId,
            @RequestParam(value = "photo", required = false) List<MultipartFile> photos,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        UUID userId = currentUser.get().id();
        // Prima di leggere il file, non dopo. Il tetto AI conta le chiamate al modello e arriva
        // quando la foto e' gia' tutta nell'heap; questo bounda proprio quei megabyte.
        if (photoLimit.blocks(userId, photos)) {
            return answer(planId, "photo.error.tooMany", htmx, model);
        }
        ScannedSchedule scanned = read(userId, photos);
        if (scanned.isRead()) {
            plans.appendScanned(userId, planId, scanned.exercises());
        }
        if (htmx == null && scanned.messageKey() != null) {
            // Survives the redirect, and lands in the model under the same name the swapped
            // fragment uses - so the template has one expression, not two.
            redirect.addFlashAttribute("scanError", scanned.messageKey());
        }
        return answer(planId, scanned.messageKey(), htmx, model);
    }

    /**
     * "Scrivila tu": the coach writes the schedule for an athlete who has not got one.
     *
     * <p>The gap this closes was reported from the setup. The application asked for a schedule and
     * offered two ways to give one - photograph the sheet you train from, or type it in - and somebody
     * who has never had a schedule can do neither. This is the third door, and it is the one they need.
     *
     * <p>The first day fills the schedule they are looking at, keeping the name they gave it; any
     * further days become their own schedules. Which is why more than one day lands on the library
     * rather than back here: three new cards are the answer, and the athlete has to see all three.
     *
     * <p>A plain redirect, not an HTMX swap. It takes several seconds and it can create pages that did
     * not exist a moment ago, so the honest answer is a page load - which is also what the athlete gets
     * with scripting off.
     */
    /**
     * Has Hybrx write this schedule.
     *
     * <p>On a schedule that already has exercises this <em>appends</em>: the first day it writes goes
     * into this one, after what is there, and any further day becomes a new schedule. Nothing is
     * deleted, but nothing said so either — the card read "no schedule yet?" while doing it. So the
     * card now says what will happen and asks, and the answer is required here as well as in the
     * markup: a required checkbox is a reminder, not a check, and a request that skipped the page
     * would have mixed somebody's own exercises with the coach's without a word.
     */
    @PostMapping("/plans/{planId}/write")
    public String write(@PathVariable UUID planId, @ModelAttribute AthleteIntakeForm intake,
            @RequestParam(required = false) Integer days,
            @RequestParam(defaultValue = "false") boolean appendConfirmed,
            RedirectAttributes redirect) {

        UUID userId = currentUser.get().id();
        boolean hasExercises = plans.find(userId, planId)
                .map(plan -> !plan.exercises().isEmpty())
                .orElse(false);
        if (hasExercises && !appendConfirmed) {
            redirect.addFlashAttribute("scanError", "plan.write.error.notConfirmed");
            return "redirect:/plans/" + planId;
        }
        // Stored before the schedule is asked for, not after: what the athlete just declared is what
        // the schedule has to be written around, and it has to survive the request either way - a
        // provider that times out must not also lose the injury they typed.
        users.saveIntake(userId, intake);
        GymPlanWriter.Written written = writer.write(userId, planId,
                days == null ? writer.suggestedDays(userId) : days);

        if (written.failed()) {
            redirect.addFlashAttribute("scanError", written.errorKey());
            return "redirect:/plans/" + planId;
        }
        redirect.addFlashAttribute("successKey", "plan.write.done");
        redirect.addFlashAttribute("successArgs", written.days());
        return written.days() > 1 ? "redirect:/plans" : "redirect:/plans/" + planId;
    }

    /**
     * Reads the uploads into memory, once.
     *
     * <p>{@code getBytes()} rather than a stream because every image has to be base64-encoded into
     * the request to the model anyway, and the size is already capped twice: Spring rejects
     * anything over {@code spring.servlet.multipart.max-file-size} before this method is reached,
     * and the service refuses anything over its own, smaller limit — and refuses more than
     * {@link ScheduleVisionService#MAX_PHOTOS} of them.
     *
     * <p>Empty parts are dropped rather than rejected: a browser sends an empty file part for a
     * file input the athlete did not fill in, and that is not an error worth a message.
     */
    /**
     * The uploads, checked before they are read: see {@link PhotoIntake}.
     */
    private ScannedSchedule read(UUID userId, List<MultipartFile> photos) {
        PhotoIntake.Taken taken = intake.from(photos);
        if (taken.refused()) {
            return ScannedSchedule.unavailable(taken.errorKey());
        }
        if (taken.images().isEmpty()) {
            return ScannedSchedule.unavailable("plan.scan.error.noPhoto");
        }
        return vision.read(userId, taken.images());
    }

    /**
     * Adds one exercise, with its serie already in place.
     *
     * <p>{@code sets} is the whole of the change asked for from production: <i>"quando inserisco un
     * nuovo esercizio deve esserci un comando rapido per impostare immediatamente il numero di serie
     * senza dover ogni volta cliccare aggiungi serie"</i>. Three sets used to be three presses and
     * three round trips to create three identical empty rows.
     *
     * <p>Optional, and absent means none — which is what every caller that is not this form sends,
     * and what the form itself did before the field existed.
     */
    @PostMapping("/plans/{planId}/exercises")
    public String addExercise(@PathVariable UUID planId, @RequestParam("exerciseName") String name,
            @RequestParam(required = false) String notes,
            @RequestParam(required = false) Integer sets, @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        keepWhatWasTyped(planId, form);
        plans.addExercise(currentUser.get().id(), planId, name, notes, sets);
        model.addAttribute("savedKey", "saved.exercise");
        return answer(planId, null, htmx, model);
    }

    /**
     * Saves a whole rearrangement of the library at once.
     *
     * <p>What the grip posts, and the same wire shape as the week's: one {@code place-<id>} field per
     * schedule, renumbered by the drag from the order they ended up in on the page. One post carries
     * the lot, so dragging three schedules is one save rather than three page loads.
     */
    @PostMapping("/plans/order")
    public String reorder(@RequestParam java.util.Map<String, String> fields) {
        plans.reorder(currentUser.get().id(), placesIn(fields));
        return "redirect:/plans";
    }

    /**
     * The place each schedule was dragged to, read out of the form.
     *
     * <p>A field that is not a schedule and a place that is not a number are both skipped rather than
     * refused: the schedule then keeps the place it has, and losing the athlete's whole rearrangement
     * because one field was malformed would be the wrong trade.
     */
    private static java.util.Map<UUID, Integer> placesIn(java.util.Map<String, String> fields) {
        java.util.Map<UUID, Integer> places = new java.util.HashMap<>();
        fields.forEach((name, value) -> {
            if (!name.startsWith("place-")) {
                return;
            }
            try {
                places.put(UUID.fromString(name.substring(6)), Integer.parseInt(value.strip()));
            } catch (RuntimeException unreadable) {
                // Not an id, or not a number. Nothing to do: the place it has stands.
            }
        });
        return places;
    }

    /**
     * Moves a whole schedule one place up or down the library.
     *
     * <p><i>"Metti tasto per spostare le schede anche qua, mi urta avere ordine sballato delle
     * lettere."</i> The list was ordered by the last edit, so A-Forza, B-Metabolico and C-Ipertrofia
     * came out C, A, B.
     *
     * <p>A plain post and a redirect rather than a swap: the library is the whole page, so there is
     * no fragment smaller than it to put back, and this way it works with scripts blocked.
     */
    @PostMapping("/plans/{planId}/move")
    public String movePlan(@PathVariable UUID planId, @RequestParam String direction) {
        plans.movePlan(currentUser.get().id(), planId, "up".equals(direction));
        return "redirect:/plans";
    }

    /**
     * Moves an exercise one place up or down the schedule.
     *
     * <p>"Se aggiungo un esercizio nuovo ora va automaticamente in fondo... la progressione nelle
     * schede e' importante." Un nuovo esercizio in fondo e' giusto - e' dove lo si sta scrivendo -
     * ma poi deve poterselo portare dove va.
     *
     * <p>La direzione arriva come parametro e non come posizione: "su" e "giu'" sono cio' che il
     * pollice preme, e nessuna posizione inventata puo' entrare da qui.
     */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/move")
    public String moveExercise(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @RequestParam String direction, @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        keepWhatWasTyped(planId, form);
        plans.moveExercise(currentUser.get().id(), planId, exerciseId, "up".equals(direction));
        return answer(planId, null, htmx, model);
    }

    @PostMapping("/plans/{planId}/exercises/{exerciseId}/delete")
    public String removeExercise(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        keepWhatWasTyped(planId, form);
        plans.removeExercise(currentUser.get().id(), planId, exerciseId);
        return answer(planId, null, htmx, model);
    }

    /**
     * The "+" under an exercise: one more blank set to fill in.
     *
     * <p>No fields left to take. The row of fields is the set itself now, so this only has to open
     * another one — the athlete types into the row that appears.
     */
    @PostMapping("/plans/{planId}/exercises/{exerciseId}/sets")
    public String addSet(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        keepWhatWasTyped(planId, form);
        plans.addSet(currentUser.get().id(), planId, exerciseId);
        return answer(planId, exerciseId, null, htmx, model);
    }

    @PostMapping("/plans/{planId}/exercises/{exerciseId}/sets/{setId}/delete")
    public String removeSet(@PathVariable UUID planId, @PathVariable UUID exerciseId,
            @PathVariable UUID setId, @ModelAttribute PlanSaveForm form,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        keepWhatWasTyped(planId, form);
        plans.removeSet(currentUser.get().id(), planId, exerciseId, setId);
        return answer(planId, exerciseId, null, htmx, model);
    }

    /**
     * "Esegui Scheda": copies the template into a fresh session and opens the Tracker on it.
     *
     * <p>Always a full navigation, even from HTMX: this one leaves the builder for a different
     * page, which is a redirect's job and not a swap's.
     *
     * <p>A schedule that is not the caller's, or one the service refuses for some other reason,
     * sends the athlete back to the library rather than into a broken tracker page.
     *
     * <p>One workout at a time. Pressing "Esegui" with one already open is refused and says so, by
     * name, with the way back into it — a second tracker would be two sets of figures for one
     * afternoon, and the athlete would have to guess which one their notes belong to. The alert
     * carries the open workout itself rather than a message key, because "termina l'allenamento già
     * avviato" is only useful if it also says which one and how to reach it.
     */
    @PostMapping("/plans/{planId}/execute")
    public String execute(@PathVariable UUID planId, RedirectAttributes redirect) {
        WorkoutStart start = sessions.start(currentUser.get().id(), planId);
        if (start.started()) {
            return "redirect:/sessions/" + start.sessionId();
        }
        if (start.wasBlocked()) {
            redirect.addFlashAttribute("workoutAlreadyRunning", start.blockedBy());
        }
        return "redirect:/plans";
    }

    private String answer(UUID planId, String errorKey, String htmx, Model model) {
        return answer(planId, null, errorKey, htmx, model);
    }

    /**
     * The builder in place for HTMX, a redirect for everyone else.
     *
     * @param exerciseId the exercise just worked on, so the redirect lands there rather than at
     *                   the top of a long schedule; null when the edit was not about one
     * @param errorKey   i18n key to show above the builder, or null
     * @param htmx       set by HTMX on requests it makes; absent for a plain form post
     */
    private String answer(UUID planId, UUID exerciseId, String errorKey, String htmx, Model model) {
        if (htmx != null) {
            // A plan that has just been deleted, or was never the caller's, has no fragment to
            // render. Ask the browser for the library instead of swapping in an empty builder.
            return plans.find(currentUser.get().id(), planId).map(plan -> {
                model.addAttribute("plan", plan);
                model.addAttribute("scanAvailable", vision.isAvailable());
                model.addAttribute("scanError", errorKey);
                return BUILDER;
            }).orElse("redirect:/plans");
        }
        String anchor = exerciseId == null ? "" : "#exercise-" + exerciseId;
        return "redirect:/plans/" + planId + anchor;
    }
}
