package app.myono.controller;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpServletResponse;

import app.myono.dto.ActivityDetail;
import app.myono.dto.GymCoachReply;
import app.myono.dto.Pages;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.WorkoutSetLog;
import app.myono.security.CurrentUserProvider;
import app.myono.service.TrainingHistoryService;
import app.myono.service.WatchLaps;
import app.myono.service.WorkoutSessionService;

/**
 * The Tracker: a workout in progress, and its finished recap.
 *
 * <p>Every action answers twice. A plain form post replies with a redirect; a request from HTMX
 * gets a fragment swapped in place - the one card it acted on for most actions (saving, ticking, a
 * note, the raise: {@link #answerWithCard}), the whole tracker for those that change more
 * than a card ({@link #answer}). That difference is the whole feature here:
 * this page is open on a phone mid-set, and a full reload after every tick sent the athlete back
 * to the top of the workout to find their place again. Without JavaScript the redirect still
 * works, every button included — which matters in a gym, on whatever connection the gym has.
 *
 * <p><b>An HTMX request never gets a {@code redirect:}.</b> The XHR follows it and the page it lands
 * on - the library, a whole document with its scripts - is pasted into the card that asked. A
 * workout that is not the athlete's any more (deleted in another tab, or by the sweep) answers
 * {@code HX-Redirect} instead, and HTMX navigates ({@link #gone}); the whole tracker sent to a
 * request aimed at one card is retargeted onto the tracker ({@link #onTheTracker}). Both reproduced
 * on 26/09: {@code /plans} inside a card, and «Rimuovi esercizio» doubling the page.
 *
 * <p>No method takes a user id from the request; it always comes from the security context, and
 * {@link WorkoutSessionService} reaches exercise logs and set logs only through the caller's own
 * session (spec §7.6).
 *
 * <p>The model attribute is called {@code workout}, not {@code session}. Thymeleaf reserves
 * {@code session}, {@code param} and {@code application} for the servlet's own context objects, and
 * a model attribute by one of those names is silently shadowed: {@code ${session}} resolves to the
 * HTTP session's attribute map, so the page fails at render time with "method not found on
 * SessionAttributeMap" — a 500 on the very page "Esegui Scheda" redirects to.
 * {@code ReservedTemplateVariableTest} fails the build if the name comes back.
 */
@Controller
public class WorkoutSessionController {

    /** The whole tracker, for the actions that change more than one card. */
    private static final String TRACKER = "fragments/workout-tracker :: tracker";

    /**
     * One exercise card, for the actions that change only that card.
     *
     * <p>The difference is measured, not stylistic. On a real schedule — eight exercises, four sets
     * each — the whole tracker is about 150 KB of HTML, and every tick used to send all of it back:
     * the phone reparses and re-lays-out the entire page for one checkbox, which is the five seconds
     * that were reported, and the blocked main thread is why the bottom bar stopped answering taps.
     * One card is around 8 KB.
     */
    private static final String EXERCISE_CARD = "fragments/workout-tracker :: exerciseCard";

    /** Il riquadro del riepilogo del coach, che una seduta appena finita chiede da sé (21/10). */
    private static final String SUMMARY_BOX = "fragments/workout-tracker :: summaryBox";

    /** La carta di un blocco di una seduta a blocchi, con il contatore fuori banda (09/10). */
    private static final String BLOCK_CARD = "fragments/workout-blocks :: blockCard";

    /** Where a workout that is not there any more sends the athlete: «Scegli la scheda» (the library until 24/10). */
    private static final String START_CHOICE = "/allenamento";

    /**
     * What an action on a card says when the workout closed under the page: another tab pressed
     * «Termina», or the sweep closed it ([v4.10]).
     */
    static final String ALREADY_CLOSED = "session.alreadyClosed";

    /** The sets of an exercise were not saved: a figure the server does not take (J-5). */
    static final String SET_REFUSED = "session.set.refused";

    /** {@link #answer}: the action writes only on an open workout, and a closed one says so. */
    private static final boolean WHILE_OPEN = true;

    /** {@link #answer}: the action is allowed on a finished workout too. */
    private static final boolean ANY_STATE = false;

    /** Where the coach's refusal at «Termina» is said: in place of its summary (errorAt). */
    static final String SUMMARY = "summary";

    /** Il foglio «Fine allenamento» (14/11): il suo id nella pagina, e il parametro che lo manda aperto ({@code ?fine}). */
    static final String KEEP_SHEET = "session-keep";

    /** «Salva come scheda» con tutte le schede che un atleta può avere: niente è scritto, e la seduta resta aperta. */
    static final String KEEP_FULL = "session.keep.full";

    /** The pattern the date of «Quando si è svolto» is written in, by a datetime-local field. */
    private static final java.time.format.DateTimeFormatter DATE_TIME_INPUT =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private final WorkoutSessionService sessions;
    private final TrainingHistoryService history;
    private final CurrentUserProvider currentUser;
    private final WatchLaps watchLaps;
    /** La scheda, per «per sempre nella scheda» sopra un esercizio ripreso (19/10). */
    private final app.myono.service.TrainingPlanService plans;
    private final app.myono.service.ActivityService activities;
    /** «Quanto hai spinto?» a seduta finita (07/11). */
    private final app.myono.service.EffortAsk efforts;
    /** Il nome di una «Palestra libera» nella lingua dell'atleta (14/11); nullo nelle prove, e il servizio ha il suo. */
    private final org.springframework.context.MessageSource messages;
    /** Il Cestino (20/11): una seduta eliminata dallo storico ci passa, e si ripristina per trenta giorni. */
    private final app.myono.service.TrashService trash;

    /** Se la riga di activities di una seduta finita ha le serie: i grafici ({@link #open}). */
    private app.myono.service.TelemetryQueryService telemetry;

    /** L'allenamento dei grafici, per l'unità della cadenza e fino a quando restano ({@link #open}). */
    private app.myono.service.ActivityQueryService activityQueries;

    @org.springframework.beans.factory.annotation.Autowired
    public void setActivityQueries(app.myono.service.ActivityQueryService activityQueries) {
        this.activityQueries = activityQueries;
    }

    /** Senza la domanda dello sforzo e senza le frasi: le prove che costruiscono il controller a mano. */
    public WorkoutSessionController(WorkoutSessionService sessions, TrainingHistoryService history,
            CurrentUserProvider currentUser, WatchLaps watchLaps, app.myono.service.TrainingPlanService plans,
            app.myono.service.ActivityService activities) {
        this(sessions, history, currentUser, watchLaps, plans, activities, null, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public WorkoutSessionController(WorkoutSessionService sessions, TrainingHistoryService history,
            CurrentUserProvider currentUser, WatchLaps watchLaps, app.myono.service.TrainingPlanService plans,
            app.myono.service.ActivityService activities, app.myono.service.EffortAsk efforts,
            org.springframework.context.MessageSource messages, app.myono.service.TrashService trash) {
        this.trash = trash;
        this.messages = messages;
        this.efforts = efforts;
        this.sessions = sessions;
        this.history = history;
        this.currentUser = currentUser;
        this.watchLaps = watchLaps;
        this.plans = plans;
        this.activities = activities;
    }

    /**
     * Le serie di un allenamento, per la carta dei grafici di una seduta finita (05/12). Con un setter, come
     * {@code PlanFeatures}: le prove che costruiscono il controller a mano restano com'erano, e senza la carta non c'è.
     */
    @org.springframework.beans.factory.annotation.Autowired
    public void setTelemetry(app.myono.service.TelemetryQueryService telemetry) {
        this.telemetry = telemetry;
    }

    /**
     * The history: every workout, newest first.
     *
     * <p>Until this existed the notes an athlete wrote mid-workout, and the coach's closing
     * analysis, were reachable only from the redirect that followed "Termina Allenamento". Nothing
     * linked to {@code /sessions/{id}} and there was no list, so leaving that page lost the URL —
     * stored, never shown again. This is where they live now.
     *
     * <p>And it is every workout, not only the gym ones. This page listed {@code workout_sessions}
     * and nothing else, so an athlete who had run five times that week opened their history, saw
     * three barbell sessions and reasonably concluded the runs had not been recorded. They had
     * been; they were on a page the menu did not link to. {@link TrainingHistoryService} now
     * returns both kinds in one chronological list.
     *
     * <p>The sheet to write one by hand is on this page too, and it says so ({@code manualBack}): its
     * save comes back here, and a refusal comes back here with what was typed. It went to the home
     * whatever happened (26/09, cut 5, D1).
     *
     * <p>{@code ?inserisci} sends that sheet open ({@code manualOpen}): the "+" is a link to it, so
     * without a script the server opens the sheet, where a button did nothing (26/09, cut 5). Any
     * value opens it, as {@code ?abitudini} and {@code ?nuova} do on the agenda: a boolean here would
     * answer {@code ?inserisci=abc} with a 404.
     *
     * <p>{@code ?sport=RUNNING} shows one discipline (24/10, Luca: «pillole in alto per filtrare», {@link HistoryFilter}).
     */
    @GetMapping("/sessions")
    public String history(@RequestParam(defaultValue = "0") int page,
            @RequestParam(name = "inserisci", required = false) String inserisci,
            @RequestParam(required = false) String sport, Model model) {
        addHistory(model, page, sport);
        model.addAttribute("manualBack", "/sessions");
        model.addAttribute("manualOpen", inserisci != null);
        return "session/list";
    }

    /**
     * Deletes one logged workout, with everything logged under it.
     *
     * <p>Answers twice like every other action here: the list alone for HTMX, swapped where the
     * athlete is standing, and a redirect for a plain form post.
     *
     * <p>The page number travels with the request so the athlete stays on the page they were
     * reading. Deleting the last row of page 3 can leave page 3 empty, which is honest - inventing a
     * jump to another page would move them somewhere they did not ask to be - and since 26/09 (cut 5,
     * D4) the empty page says so, «Niente in questa pagina», with a link to the last page that has
     * rows; «Più recenti» goes there too, not to the page before. The discipline travels the same way: the swap comes
     * back with the same pill lit, and its number one lower.
     */
    @PostMapping("/sessions/{sessionId}/delete")
    public String delete(@PathVariable UUID sessionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) String sport,
            @RequestParam(required = false) String from,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {

        // Dal Cestino (20/11): copiata, poi eliminata come prima. La frase con «Ripristina» la disegna il layout dopo un
        // rimando; con lo script la porta la lista scambiata (fragments/workout-history :: historyList).
        java.util.Optional<UUID> kept = trash.throwAwaySession(currentUser.get().id(), sessionId);
        if (htmx != null) {
            addHistory(model, page, sport);
            kept.ifPresent(id -> model.addAttribute("trashedInPlace", id));
            return "fragments/workout-history :: historyList";
        }
        kept.ifPresent(id -> redirect.addFlashAttribute("trashedId", id));
        // Deleted from inside the workout itself: home, not the history list. The workout the
        // athlete was standing in no longer exists, and the page that shows it is gone with it —
        // the home is where the "in esecuzione" reminder was, so it is where they can see that the
        // thing they just deleted has actually gone.
        if ("tracker".equals(from)) {
            return "redirect:/dashboard";
        }
        // La disciplina e' una delle pastiglie o niente: rimessa nell'indirizzo cosi' com'e' arrivata sarebbe testo del
        // mittente in un'intestazione.
        String chosen = HistoryFilter.of(history.countBySport(currentUser.get().id()), sport).chosenId();
        return "redirect:/sessions" + (page > 0 ? "?page=" + page : "")
                + (chosen == null ? "" : (page > 0 ? "&" : "?") + "sport=" + chosen);
    }

    /** One page of the history, of one discipline or of all, for the page and for the fragment alike. */
    private void addHistory(Model model, int page, String sport) {
        UUID userId = currentUser.get().id();
        int wanted = Pages.within(page);
        HistoryFilter filter = HistoryFilter.of(history.countBySport(userId), sport);
        model.addAttribute("filter", filter);
        model.addAttribute("workouts", history.page(userId, wanted, filter.chosen()));
        model.addAttribute("page", wanted);
        model.addAttribute("total", filter.total());
        model.addAttribute("pageSize", TrainingHistoryService.PAGE_SIZE);
    }

    /**
     * La pagina di una seduta: il tracker mentre è aperta, il riepilogo dopo.
     *
     * <p>{@code ?fine} manda aperto il foglio «Fine allenamento» (14/11), dove «Termina» porta una seduta che può diventare
     * una scheda ({@link #finish}): con lo script e senza, perché il foglio lo scrive il server con la seduta com'è adesso.
     * Su una seduta che non ne ha uno - chiusa, o tornata com'era - il parametro non apre niente. {@code ?mappa} manda aperta
     * la vista grande della mappa dei muscoli (13/12).
     */
    @GetMapping("/sessions/{sessionId}")
    public String open(@PathVariable UUID sessionId, @RequestParam(required = false) String dati,
            @RequestParam(required = false) String fine, @RequestParam(required = false) String mappa, Model model) {
        UUID userId = currentUser.get().id();
        return sessions.find(userId, sessionId)
                .map(workout -> {
                    model.addAttribute("workout", workout);
                    if (!workout.isFinished() && !workout.usesBlocks()) {
                        Optional<app.myono.dto.KeepOffer> offer = sessions.keepOffer(userId, sessionId);
                        model.addAttribute("keepOffer", offer.orElse(null));
                        if (fine != null && offer.isPresent()) {
                            model.addAttribute("openSheet", KEEP_SHEET);
                        }
                    }
                    model.addAttribute("trends", sessions.loadTrends(userId, sessionId));
                    model.addAttribute("howTo", sessions.howTo(userId, sessionId));
                    model.addAttribute("efforts", sessions.efforts(userId, sessionId));
                    addMuscleMap(model, userId, workout);
                    addHeavyLegs(model, userId, sessionId);
                    model.addAttribute("painAdvice", sessions.painAdvice(userId, workout,
                            LocaleContextHolder.getLocale()));
                    addChanges(model, userId, workout);
                    // La proposta dello scarico in cima (01/12): «Abbassa» o «Lascia così».
                    model.addAttribute("deloadOffer", sessions.deloadOffer(userId, workout));
                    model.addAttribute("pastSwaps", sessions.pastSwaps(userId, sessionId));
                    model.addAttribute("variantsUsed", sessions.variantsUsed(userId, sessionId));
                    // La carta «Dall'orologio» di una seduta a blocchi finita e unita all'allenamento dell'orologio.
                    watchLaps.card(userId, workout).ifPresent(card -> model.addAttribute("watch", card));
                    // «Carica foto o file .FIT» in fondo a una seduta finita (24/10, Luca: «Anche nella pagina
                    // dell'allenamento»): sulla sua riga di activities, che c'e' solo da «Termina». ?dati apre il foglio.
                    if (workout.finishedAt() != null) {
                        activities.activityOfSession(userId, sessionId).ifPresent(activity -> {
                            model.addAttribute("loadOnto", activity);
                            model.addAttribute("openSheet", DashboardController.addDataSheet(dati));
                            addEffort(model, userId, activity, sessionId);
                            // I grafici dell'allenamento (05/12, Davide con gli screen della corsa delle 15:53: «Prima
                            // [...] creava i grafici e tutto»): le serie stanno sulla riga di activities, da un .FIT o
                            // dagli screen caricati da qui, e questa pagina - dove portano la home e lo storico - non
                            // ne mostrava nemmeno l'ingresso. Solo quando ci sono.
                            if (telemetry != null && activityQueries != null
                                    && telemetry.hasDetailedData(activity, userId)) {
                                ActivityDetail detail = activityQueries.detail(activity, userId);
                                model.addAttribute("chartsActivity", detail);
                                model.addAttribute("chartsFromPhoto", telemetry.isEstimate(activity, userId));
                                model.addAttribute("chartsPhoneOnly", !"STRENGTH".equals(detail.sportType())
                                        && telemetry.isThePhonesAlone(activity, userId));
                            }
                            // Le calorie nella carta «Cosa hai fatto» di una registrazione dal vivo (15/11, Luca: «La
                            // pagina cosa hai fatto, la registrazione dal vivo [...] fagli mostrare le calorie»): quelle
                            // dell'allenamento che ha scritto, stimate o dell'orologio che si è unito.
                            if (workout.isRecordedLive()) {
                                activities.caloriesOf(userId, activity)
                                        .ifPresent(spent -> model.addAttribute("liveKcal", spent));
                            }
                        });
                    }
                    openMuscleMap(model, mappa);
                    return "session/index";
                })
                .orElse("redirect:" + START_CHOICE);
    }

    /**
     * One save for a whole exercise: every set's figures, and optionally one tick.
     *
     * <p>Reported with a screenshot of three "SALVA" buttons stacked down one exercise — one per set,
     * plus a tick that was its own form. Two endpoints became one, and the reason is not tidiness: a
     * value typed into a set and not yet saved was lost the moment the athlete ticked anything,
     * because the tick re-rendered the tracker from the database. Now every press sends the whole
     * exercise.
     *
     * <p>The fields arrive named {@code reps-<setId>}, {@code weight-<setId>}, {@code rest-<setId>},
     * read here into a map keyed by set. Not three parallel lists: a browser omits controls it
     * considers absent, the lists come back different lengths, and the figures land on the wrong sets
     * — silently.
     *
     * <p><b>A figure the server does not take refuses the whole save, and nothing is written</b>
     * (26/09): not the right figures beside it, not the tick, not the name. With HTMX the answer is
     * a 422 with no body - HTMX does not swap it, so the fields keep what was typed, «Esercizio
     * salvato» does not appear, and app.js says why under the grid. A client with its script gets
     * here past its own checks only with a page left open from before them: the load and the rest
     * have the server's own pattern ({@code SetFields.WEIGHT_PATTERN}, {@code REST_PATTERN}), and
     * «60.0» in a number field used to pass the browser and not the server. Without a script, back to
     * the sentence, under the sets of its card: the top of the card left it 600 points down, out of
     * the first screen at 360 (measured).
     *
     * <p>«+ Aggiungi serie» ({@code addSet}, 29/09, <i>«non c'è la possibilità di inserire nuove serie»</i>) passa da qui:
     * e' un invio dello stesso modulo, quindi quello che era scritto nei campi e non ancora salvato arriva con lui, e si
     * salva prima. La carta torna con la serie nuova. E la spunta dell'ultima serie conclude l'esercizio (24/10, al posto
     * di «Concludi e salva esercizio», che c'era dal 21/10): torna il tracker intero, con la carta conclusa chiusa e la
     * successiva aperta ({@link #concluded}).
     *
     * @param toggle the set to flip, sent by the tick button; absent when "Salva" was pressed
     * <p>E la spunta «Memorizza per prossime sedute» ({@code keep}), che viaggia con ogni invio del
     * modulo. Si scrive solo quando il modulo dice di averla mostrata ({@code keepAsked}): una casella
     * non spuntata non arriva affatto, e senza il segno un modulo che non la ha - un esercizio della
     * scheda senza serie in piu' - la toglierebbe a ogni campo lasciato.
     *
     * @param addSet present when «+ Aggiungi serie» was pressed, {@code copy} for «Copia serie precedente» (21/12); {@code removeSet} in {@code fields} (the «×» in place of the
     *               number of a set added by mistake, 08/10) carries the set's id
     * <p>In {@code fields} also {@code toggleLeft} and {@code toggleRight}, the set whose left or right side is ticked on an
     * exercise with «Braccio singolo» or «Gamba singola» (10/12), each a button of its own; and {@code singleLimb}, that
     * box, written only when {@code singleLimbAsked} says the form showed it.
     *
     * @param fields every field of the form, including the CSRF token and the toggle, which
     *               {@code SetFields} ignores because they do not match its prefixes
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/save")
    public String saveExercise(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(name = "toggle", required = false) UUID toggle,
            @RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "catalogId", required = false) String catalogId,
            @RequestParam(name = "addSet", required = false) String addSet,
            @RequestParam(name = "keep", required = false) String keep,
            @RequestParam(name = "keepAsked", required = false) String keepAsked,
            @RequestParam Map<String, String> fields,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {

        UUID userId = currentUser.get().id();
        // «Braccio singolo» / «Gamba singola» (10/12): the box redraws the card, with one tick or two per set. Read from the
        // whole form, like removeSet: an unticked box is not sent, singleLimbAsked says the form showed it.
        if (fields.containsKey("singleLimbAsked")) {
            sessions.singleLimb(userId, sessionId, exerciseId, fields.containsKey("singleLimb"));
        }
        UUID toggleLeft = idOf(fields.get("toggleLeft"));
        UUID toggleRight = idOf(fields.get("toggleRight"));
        // «Memorizza per prossime sedute» prima del resto: la spunta dell'ultima serie conclude l'esercizio (24/10), e
        // dopo non si scrive piu' niente, nemmeno la casella che viaggiava con lei.
        if (keepAsked != null) {
            sessions.keepInPlan(userId, sessionId, exerciseId, keep != null);
        }
        WorkoutSessionService.ExerciseSave saved =
                toggleLeft == null && toggleRight == null
                        ? sessions.saveExercise(userId, sessionId, exerciseId, fields, toggle, name, catalogId)
                        : sessions.saveExercise(userId, sessionId, exerciseId, fields,
                                toggleLeft != null ? toggleLeft : toggleRight,
                                toggleLeft != null ? WorkoutSetLog.Side.LEFT : WorkoutSetLog.Side.RIGHT, name, catalogId);
        if (saved == WorkoutSessionService.ExerciseSave.REFUSED) {
            if (htmx != null) {
                response.setStatus(HttpStatus.UNPROCESSABLE_ENTITY.value());
                return null;
            }
            redirect.addFlashAttribute("gymError", SET_REFUSED);
            redirect.addFlashAttribute("errorExerciseId", exerciseId);
            redirect.addFlashAttribute("errorAt", "sets");
            return "redirect:/sessions/" + sessionId + "#session-refusal-" + exerciseId;
        }
        // "Esercizio salvato", under the button that was pressed. Only for Salva - the button of a
        // page without a script: a tick answers for itself by appearing, and a confirmation on
        // every set ticked would be four of them down one exercise. A field left saves with
        // hx-swap="none", so this card is not even redrawn and app.js uncovers the flag already
        // there. Carried by exercise id rather than as a bare flag because on a page rendered whole
        // - no scripting, so a redirect - the card is repeated once per exercise and a flag would
        // put the message under all of them.
        if (addSet != null) {
            sessions.addSet(userId, sessionId, exerciseId, "copy".equals(addSet));
            return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
        }
        UUID removeSet = idOf(fields.get("removeSet"));
        if (removeSet != null) {
            sessions.removeSet(userId, sessionId, exerciseId, removeSet);
            return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
        }
        if (saved == WorkoutSessionService.ExerciseSave.CONCLUDED) {
            return concluded(sessionId, exerciseId, sessions.nextToOpen(userId, sessionId, exerciseId).orElse(null),
                    htmx, model, redirect, response);
        }
        if (toggle == null && toggleLeft == null && toggleRight == null) {
            model.addAttribute("savedExerciseId", exerciseId);
            redirect.addFlashAttribute("savedExerciseId", exerciseId);
        }
        return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
    }

    /**
     * La risposta all'ultima spunta, che conclude l'esercizio (24/10; era «Concludi e salva esercizio», 21/10): <i>«apre il
     * successivo»</i>. Cambiano due carte - quella conclusa si chiude e non si scrive più, la successiva si apre - e la
     * barra in cima, quindi con lo script il tracker
     * intero, ritargato ({@link #onTheTracker}), con la successiva segnata perché app.js la porti in vista
     * ({@code nextExerciseId}). Senza script il redirect porta alla successiva, aperta, o alla conclusa quando dopo non
     * c'è niente.
     *
     * @param next l'esercizio da aprire, o null quando sono conclusi tutti
     */
    private String concluded(UUID sessionId, UUID exerciseId, UUID next, String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<WorkoutSessionView> found = sessions.find(currentUser.get().id(), sessionId);
        if (htmx == null) {
            if (found.map(WorkoutSessionView::isFinished).orElse(false)) {
                redirect.addFlashAttribute("gymError", ALREADY_CLOSED);
                return "redirect:/sessions/" + sessionId;
            }
            if (next != null) {
                redirect.addFlashAttribute("openExerciseId", next);
            }
            return "redirect:/sessions/" + sessionId + "#session-exercise-" + (next != null ? next : exerciseId);
        }
        if (found.isEmpty()) {
            return gone(response);
        }
        model.addAttribute("openExerciseId", next);
        model.addAttribute("nextExerciseId", next);
        return onTheTracker(found.get(), found.get().isFinished() ? ALREADY_CLOSED : null, model, response);
    }

    /**
     * Salva un blocco di una seduta a blocchi (09/10, V154): le righe scritte, la spunta ({@code toggle}) e
     * «+ Aggiungi ripetuta» ({@code addRep}). Come la carta di un esercizio: con lo script risponde la carta, con il
     * contatore in cima fuori banda; un valore che non si legge e' un 422 senza corpo, che non scambia niente, e la frase
     * la dice la carta ({@code data-refused}); senza script il redirect torna alla carta con la frase.
     *
     * @param fields ogni campo del modulo: {@code time-<id>}, {@code dist-<id>}, {@code rec-<id>}, piu' il gettone e la
     *               spunta, che il servizio non legge
     */
    @PostMapping("/sessions/{sessionId}/blocks/{blockId}/save")
    public String saveBlock(@PathVariable UUID sessionId, @PathVariable UUID blockId,
            @RequestParam(name = "toggle", required = false) UUID toggle,
            @RequestParam(name = "addRep", required = false) String addRep,
            @RequestParam Map<String, String> fields,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<String> refused = sessions.saveBlock(currentUser.get().id(), sessionId, blockId, fields, toggle,
                addRep != null);
        if (refused.isPresent() && !refused.get().isEmpty()) {
            if (htmx != null) {
                response.setStatus(HttpStatus.UNPROCESSABLE_ENTITY.value());
                return null;
            }
            redirect.addFlashAttribute("gymError", refused.get());
            redirect.addFlashAttribute("errorBlockId", blockId);
            return "redirect:/sessions/" + sessionId + "#session-block-" + blockId;
        }
        return answerWithBlock(sessionId, blockId, htmx, model, redirect, response);
    }

    /** La nota di un blocco: salvata uscendo dal campo, senza scambiare niente, o con il salva senza script. */
    @PostMapping("/sessions/{sessionId}/blocks/{blockId}/note")
    public String updateBlockNote(@PathVariable UUID sessionId, @PathVariable UUID blockId,
            @RequestParam(required = false) String note,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        sessions.saveBlockNote(currentUser.get().id(), sessionId, blockId, note);
        return answerWithBlock(sessionId, blockId, htmx, model, redirect, response);
    }

    /** «+ Aggiungi un blocco»: un blocco di lavoro della seduta, aperto, e la scheda non cambia. */
    @PostMapping("/sessions/{sessionId}/blocks")
    public String addBlock(@PathVariable UUID sessionId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<UUID> added = sessions.addBlock(currentUser.get().id(), sessionId);
        if (added.isPresent()) {
            model.addAttribute("openBlockId", added.get());
            redirect.addFlashAttribute("openBlockId", added.get());
        }
        return answer(sessionId, null, null, WHILE_OPEN, htmx, model, redirect, response);
    }

    /**
     * La carta di un blocco per HTMX, un redirect per tutti gli altri: lo stesso di {@link #answerWithCard} per gli
     * esercizi - la seduta chiusa sotto la pagina risponde con il tracker intero e «gia' chiuso», quella sparita con
     * {@link #gone}.
     */
    private String answerWithBlock(UUID sessionId, UUID blockId, String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        Optional<WorkoutSessionView> found = sessions.find(currentUser.get().id(), sessionId);
        if (htmx == null) {
            if (found.map(WorkoutSessionView::isFinished).orElse(false)) {
                redirect.addFlashAttribute("gymError", ALREADY_CLOSED);
                return "redirect:/sessions/" + sessionId;
            }
            redirect.addFlashAttribute("openBlockId", blockId);
            return "redirect:/sessions/" + sessionId + "#session-block-" + blockId;
        }
        if (found.isEmpty()) {
            return gone(response);
        }
        WorkoutSessionView workout = found.get();
        if (workout.isFinished()) {
            return onTheTracker(workout, ALREADY_CLOSED, model, response);
        }
        Optional<app.myono.dto.WorkoutBlockLogView> block = workout.blocks().stream()
                .filter(one -> one.id().equals(blockId)).findFirst();
        if (block.isEmpty()) {
            return onTheTracker(workout, null, model, response);
        }
        fill(model, workout, null);
        model.addAttribute("block", block.get());
        model.addAttribute("oobCounter", true);
        return BLOCK_CARD;
    }

    /** Un id scritto nel modulo, o null: viene dal browser, e un valore che non è un id non è un errore. */
    private static UUID idOf(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.strip());
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    /**
     * Salva la nota dell'atleta su un esercizio.
     *
     * <p>C'è stata, è stata tolta su richiesta, ed è tornata quando si è visto che la colonna era
     * rimasta: <i>"se adibisce la colonna per le note esercizio ci deve essere anche il campo a
     * front-end"</i>. Le note già scritte si leggono nello storico e finiscono in due prompt del
     * coach, quindi la colonna serve — e allora serve anche il modo di scriverci.
     *
     * <p>Il modulo posta con {@code hx-swap="none"}, quindi la risposta non viene messa da nessuna
     * parte: si risponde con la carta e non con tutto il tracker perché è a quella che la nota
     * appartiene, e rispondere con il tracker intero vorrebbe dire costruire 150 KB che nessuno
     * guarda a ogni campo lasciato. Tranne su una seduta chiusa sotto la pagina: lì la risposta è il
     * tracker intero con «già chiuso», e {@code HX-Retarget} lo mette al suo posto
     * ({@link #answerWithCard}).
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/note")
    public String updateNote(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(required = false) String note,
            @RequestParam(name = "keepNote", required = false) String keepNote,
            @RequestParam(name = "keepNoteAsked", required = false) String keepNoteAsked,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        // «Memorizza appunto» travels with every save of the note, and counts only where the form showed it.
        sessions.updateExerciseNote(currentUser.get().id(), sessionId, exerciseId, note,
                keepNoteAsked == null ? null : keepNote != null);
        return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
    }

    /**
     * Il foglio con l'andamento dei carichi di un esercizio.
     *
     * <p>Arriva su richiesta dentro {@code #trend-slot}, che sta una volta sola in fondo alla
     * pagina: una seduta da otto esercizi vorrebbe dire otto fogli nel markup per l'unico che forse
     * verrà aperto. È la strada che fa già la cartolina da condividere.
     *
     * <p>La voce che lo apre c'è sempre, anche dove un andamento non c'è ancora, ed è il foglio a
     * dire cosa manca. «Niente» è il caso di un esercizio che non si trova più - la pagina lasciata
     * aperta mentre la seduta cambiava sotto - e uno slot vuoto non apre nulla.
     */
    @GetMapping("/sessions/{sessionId}/exercises/{exerciseId}/trend")
    public String loadTrend(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            Model model) {
        return sessions.loadTrend(currentUser.get().id(), sessionId, exerciseId)
                .map(trend -> {
                    model.addAttribute("trend", trend);
                    return "fragments/load-trend :: sheet";
                })
                .orElse("fragments/load-trend :: nothing");
    }

    /**
     * «Trend tempi» di un blocco (09/10): il foglio dentro {@code #trend-slot}, come quello dei carichi. Si apre sempre,
     * e dove un andamento non c'e' lo dice; «niente» solo per un blocco che non c'e' piu'.
     */
    @GetMapping("/sessions/{sessionId}/blocks/{blockId}/trend")
    public String blockTrend(@PathVariable UUID sessionId, @PathVariable UUID blockId, Model model) {
        UUID reader = currentUser.get().id();
        Optional<app.myono.dto.WorkoutBlockLogView> block = sessions.find(reader, sessionId)
                .flatMap(workout -> workout.blocks().stream().filter(one -> one.id().equals(blockId)).findFirst());
        Optional<app.myono.dto.BlockTrendView> trend = sessions.blockTrend(reader, sessionId, blockId);
        if (block.isEmpty() || trend.isEmpty()) {
            return "fragments/load-trend :: nothing";
        }
        model.addAttribute("block", block.get());
        model.addAttribute("trend", trend.get());
        return "fragments/block-trend :: sheet";
    }

    /**
     * Aggiunge un esercizio alla seduta in corso, e basta: «Nuovo esercizio» con una serie vuota.
     *
     * <p><b>Nessun parametro</b>, perché è lo stesso comando del costruttore di schede: <i>"la
     * funzionalità aggiungi un esercizio deve funzionare come aggiungi un esercizio quando stai
     * creando la scheda, identico"</i>. Nome e serie si scrivono nella carta, dove si correggono
     * comunque.
     *
     * <p>{@code openExerciseId} fa arrivare quella carta <b>aperta</b>, ed è deciso qui e non dallo
     * script: senza JavaScript la risposta è un redirect con l'ancora sulla stessa carta e lo stesso
     * {@code openExerciseId} nel flash ({@link #answer}), e la regola resta una sola per tutte e due
     * le strade. Il flash mancava, e la carta arrivava chiusa con «AGGIUNTO» come unica cosa in vista
     * (verifica browser, 26/09, D2).
     */
    @PostMapping("/sessions/{sessionId}/exercises")
    public String addExercise(@PathVariable UUID sessionId,
            @RequestParam(name = "catalogId", required = false) List<String> catalogIds,
            @RequestParam(name = "name", required = false) String name,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        // Dal catalogo con i filtri (25/11): gli esercizi scelti, o il nome scritto; senza nessuno dei due, il «+» di sempre.
        // Gli id del catalogo non hanno virgole: la lista che Spring spezza sulla virgola con un valore solo non li tocca.
        boolean chosen = (catalogIds != null && !catalogIds.isEmpty()) || (name != null && !name.isBlank());
        UUID added = (chosen ? sessions.addFromCatalog(userId, sessionId, catalogIds, name, language())
                : sessions.addExercise(userId, sessionId)).orElse(null);
        model.addAttribute("openExerciseId", added);
        return answer(sessionId, added, null, WHILE_OPEN, htmx, model, redirect, response);
    }

    /**
     * Removes an exercise added by mistake during the workout.
     *
     * <p>Only an added one — the service refuses a planned exercise, because "planned and skipped" is
     * something the coach reads and deleting it would make a half-done workout look complete.
     *
     * <p>The whole tracker in reply, because the counter and the question at the end change too: the
     * form aims at {@code #workout-tracker}. It aimed at the card, and the tracker went inside it -
     * two trackers, ten cards, two counters, on every removal with the script (26/09, P12).
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/delete")
    public String removeExercise(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        sessions.removeAddedExercise(currentUser.get().id(), sessionId, exerciseId);
        // No anchor: the exercise the redirect would have scrolled to is the one just removed.
        return answer(sessionId, null, null, WHILE_OPEN, htmx, model, redirect, response);
    }

    /**
     * Gambe pesanti prima di una corsa dura: togli per oggi, rimetti, alleggerisci, torna
     * all'esercizio della scheda, o «non è gambe pesanti».
     *
     * <p>Tutto il tracker in risposta e non la sola carta, perché cambiano due cose: il riquadro in
     * cima e la carta dell'esercizio. Un'azione sconosciuta non fa niente - il nome arriva dal
     * browser, e si legge come un valore di un elenco chiuso.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/legs")
    public String heavyLegs(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(name = "action", required = false) String action,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        sessions.heavyLegs(currentUser.get().id(), sessionId, exerciseId, actionOf(action));
        return answer(sessionId, exerciseId, null, WHILE_OPEN, htmx, model, redirect, response);
    }

    /**
     * Il foglio «Sostituisci per oggi» di un esercizio della seduta (08/10): fino a quattro esercizi dello stesso
     * movimento, calcolati da Java e senza modello. Arriva dentro {@code #trend-slot}, come il trend e come il foglio
     * «Sostituisci» della scheda. «Niente» per una seduta chiusa o non sua, o un esercizio che non c'è più: uno slot
     * vuoto non apre nulla.
     */
    @GetMapping("/sessions/{sessionId}/exercises/{exerciseId}/similar")
    public String similarToday(@PathVariable UUID sessionId, @PathVariable UUID exerciseId, Model model) {
        UUID userId = currentUser.get().id();
        return sessions.todaySwapsFor(userId, sessionId, exerciseId)
                .map(swap -> {
                    app.myono.service.CatalogSheet.Sheet all = catalogSheets == null ? null
                            : catalogSheets.toReplace(userId, swap.catalogId(), swap.options());
                    model.addAttribute("todaySwap", new TodaySwapSheet(sessionId, exerciseId, swap, language(), all));
                    return "fragments/replace-exercise :: today";
                })
                .orElse("fragments/load-trend :: nothing");
    }

    /**
     * Cosa mostra il foglio «Sostituisci per oggi»: la seduta e la riga a cui risponde, e le alternative.
     */
    public record TodaySwapSheet(UUID sessionId, UUID exerciseId, WorkoutSessionService.TodaySwap swap,
            String language, app.myono.service.CatalogSheet.Sheet all) {

        /** Senza «O cerca fra tutti»: le alternative e basta. */
        public TodaySwapSheet(UUID sessionId, UUID exerciseId, WorkoutSessionService.TodaySwap swap, String language) {
            this(sessionId, exerciseId, swap, language, null);
        }
    }

    /**
     * Il catalogo con i filtri sotto alle alternative di «Sostituisci per oggi» (25/11). Con un setter e opzionale: le
     * prove che costruiscono il controller a mano hanno il foglio di prima.
     */
    private app.myono.service.CatalogSheet catalogSheets;

    @org.springframework.beans.factory.annotation.Autowired
    public void setCatalogSheets(app.myono.service.CatalogSheet catalogSheets) {
        this.catalogSheets = catalogSheets;
    }

    /**
     * Il valore della scelta «Un altro esercizio» nel foglio con le alternative (02/11, Luca: «Alcuni esercizi non posso
     * scriverli io»): il nome scritto a mano sta nello stesso modulo delle carte, e parte anche quando si sceglie una carta,
     * vuoto. Vale il nome solo con questa scelta, o senza scelta (il modulo del foglio che le alternative non le ha).
     */
    public static final String SWAP_OTHER = "altro";

    /**
     * Mette per oggi l'alternativa scelta nel foglio, il nome che l'atleta ha scritto (anche fuori dal catalogo, con la scelta {@link #SWAP_OTHER}), o con
     * {@code undo} rimette l'esercizio della scheda. Solo questa seduta: la scheda non cambia. L'id lo controlla il servizio: le alternative, o uno contato allo stesso modo; un id che non lo
     * è non scrive niente. Torna la carta, come per il dolore.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/swap")
    public String swapToday(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(name = "catalogId", required = false) String catalogId,
            @RequestParam(name = "undo", required = false) String undo,
            @RequestParam(name = "name", required = false) String name,
            @RequestParam(name = "pickedId", required = false) String pickedId,
            @RequestParam(name = "sets", required = false) String sets,
            @RequestParam(name = "reps", required = false) String reps,
            @RequestParam(name = "kg", required = false) String kg,
            @RequestParam(name = "rest", required = false) String rest,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID reader = currentUser.get().id();
        WorkoutSessionService.TodayFigures figures = new WorkoutSessionService.TodayFigures(sets, reps, kg, rest);
        if (undo != null) {
            sessions.swapToday(reader, sessionId, exerciseId, null, language(), WorkoutSessionService.TodayFigures.NONE);
        } else if (name != null && (catalogId == null || SWAP_OTHER.equals(catalogId))) {
            sessions.swapTodayToName(reader, sessionId, exerciseId, name, pickedId, figures);
        } else if (catalogId != null && !SWAP_OTHER.equals(catalogId)) {
            sessions.swapToday(reader, sessionId, exerciseId, catalogId, language(), figures);
        }
        return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
    }

    /** «it» o «en», la lingua della pagina: i nomi del catalogo si scrivono in quella. */
    private static String language() {
        return "en".equals(LocaleContextHolder.getLocale().getLanguage()) ? "en" : "it";
    }

    private static WorkoutSessionService.HeavyLegsAction actionOf(String raw) {
        for (var known : WorkoutSessionService.HeavyLegsAction.values()) {
            if (known.name().equals(raw)) {
                return known;
            }
        }
        return null;
    }

    /**
     * La scelta davanti all'avviso del dolore sopra un esercizio (lotto 2, 06/10): «Abbassa» o «Decido io», e dal 06/11 dopo la
     * scelta l'avviso non c'è più («Rimetti» è stato tolto). Solo
     * l'azione arriva dal browser, letta da un elenco chiuso; i chili li ricalcola il servizio dalle cause aperte. Torna
     * la carta, come per l'aumento del coach.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/pain")
    public String painChoice(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(name = "action", required = false) String action,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        sessions.painChoice(currentUser.get().id(), sessionId, exerciseId, painChoiceOf(action));
        return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
    }

    /**
     * La risposta alla sostituzione dell'ultima volta, sopra un esercizio (19/10): {@code take} con la chiave dell'esercizio
     * di allora, {@code no}, {@code today}, {@code forever}. Le scelte le controlla il servizio contro le sue proposte e lo
     * stato della riga; «per sempre» cambia prima la scheda, e chiude la domanda solo se la scheda l'ha presa. Torna la carta.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/past-swap")
    public String pastSwap(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(name = "answer", required = false) String answer,
            @RequestParam(name = "key", required = false) String key,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        if ("take".equals(answer)) {
            sessions.takePastSwap(userId, sessionId, exerciseId, key);
        } else if ("no".equals(answer)) {
            sessions.declinePastSwap(userId, sessionId, exerciseId);
        } else if ("today".equals(answer)) {
            sessions.keepPastSwapToday(userId, sessionId, exerciseId);
        } else if ("forever".equals(answer)) {
            sessions.pastSwapForGood(userId, sessionId, exerciseId)
                    .filter(good -> plans.replaceForGood(userId, good.planId(), good.planExerciseId(), good.name(),
                            good.catalogId(), LocaleContextHolder.getLocale().getLanguage()))
                    .ifPresent(good -> sessions.keptInThePlan(userId, sessionId, exerciseId));
        }
        return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
    }

    private static app.myono.service.GymPain.Choice painChoiceOf(String raw) {
        for (var known : app.myono.service.GymPain.Choice.values()) {
            if (known.name().equals(raw)) {
                return known;
            }
        }
        return null;
    }

    /**
     * L'elenco «Cosa ti consiglio di cambiare» in cima alla scheda (20/11), dove si rende il tracker: dalle gambe pesanti e dagli
     * avvisi del dolore già nel modello, quindi sempre dopo di loro.
     */
    @SuppressWarnings("unchecked")
    private void addChanges(Model model, UUID userId, WorkoutSessionView workout) {
        model.addAttribute("changes", sessions.changesBrief(userId, workout,
                (WorkoutSessionService.HeavyLegsBrief) model.getAttribute("heavyLegs"),
                (Map<UUID, app.myono.service.GymPain.Advice>) model.getAttribute("painAdvice"),
                LocaleContextHolder.getLocale()).orElse(null));
    }

    /**
     * «Ho capito» sull'elenco in cima alla scheda (20/11): lo chiude per questa seduta, e il tracker torna senza. L'atleta è
     * quello della sessione; un'altra seduta non cambia niente.
     */
    @PostMapping("/sessions/{sessionId}/changes/seen")
    public String changesSeen(@PathVariable UUID sessionId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        sessions.seeChanges(currentUser.get().id(), sessionId);
        return answer(sessionId, null, null, false, htmx, model, redirect, response);
    }

    /**
     * «Abbassa» o «Lascia così» sotto la proposta dello scarico (01/12, Luca: «Scarico deve essere una proposta»). Dal modulo
     * arriva solo la scelta: i carichi li calcola il server.
     */
    @PostMapping("/sessions/{sessionId}/deload")
    public String deload(@PathVariable UUID sessionId,
            @RequestParam(name = "action", required = false) String action,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        if ("lower".equals(action) || "keep".equals(action)) {
            sessions.decideDeload(currentUser.get().id(), sessionId, "lower".equals(action));
        }
        return answer(sessionId, null, null, false, htmx, model, redirect, response);
    }

    /** Il riquadro delle gambe pesanti, dovunque si renda il tracker intero. */
    private void addHeavyLegs(Model model, UUID userId, UUID sessionId) {
        model.addAttribute("heavyLegs", sessions.heavyLegsBrief(userId, sessionId).orElse(null));
    }

    /**
     * «Imposta una variante» (23/12, Luca: «un comando "imposta una variante" che apre box di testo»): the free text typed in
     * the card, or a chip of one used before; empty takes the variant away. The card comes back with the name of the
     * variant, and with the loads, the trend and «l'ultima volta» of that variant.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/variante")
    public String variant(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(name = "variant", required = false) String variant,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        sessions.variant(currentUser.get().id(), sessionId, exerciseId, variant);
        return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
    }

    /**
     * The athlete confirms the coach's suggested heavier load for one exercise. The badge stays;
     * the prompt goes. The card is redrawn so the confirmation controls disappear.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/raise/confirm")
    public String confirmRaise(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        sessions.confirmRaise(currentUser.get().id(), sessionId, exerciseId);
        return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
    }

    /**
     * L'atleta tiene il carico precedente: ogni serie torna giù del passo e il segno sparisce,
     * perché nessun aumento è avvenuto.
     *
     * <p><b>Questo metodo non c'era, e il bottone lo chiamava lo stesso</b> — <i>"e il tasto tieni
     * il precedente non funziona"</i>. Il modulo postava a {@code /raise/decline}, che non era
     * mappato da nessuna parte: la richiesta tornava 404, e HTMX su una risposta che non è 2xx non
     * scambia niente. Nessun errore, nessun movimento, la pagina identica a prima — la forma di
     * guasto più silenziosa che questa applicazione abbia, già scritta in {@code CLAUDE.md}.
     *
     * <p>Il servizio invece c'era, completo e con la sua prova: {@code declineRaise} riportava giù
     * le serie e cancellava il segno, e non lo chiamava nessuno. È la regola dei doppioni vista
     * dall'altro lato — codice morto che sembra vivo perché la schermata lo nomina.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/raise/decline")
    public String declineRaise(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        sessions.declineRaise(currentUser.get().id(), sessionId, exerciseId);
        return answerWithCard(sessionId, exerciseId, htmx, model, redirect, response);
    }

    /**
     * La nota della seduta. Con lo script si salva uscendo dal campo, con {@code hx-swap="none"}, e
     * «Nota salvata» lo mette app.js.
     *
     * <p>Senza script il redirect porta alla nota ({@code #session-note}) con «Nota salvata» accanto
     * al bottone: portava in cima alla pagina, e niente diceva dove si guardava che la nota era
     * salvata (verifica browser, 26/09, D6). Su una seduta chiusa sotto la pagina non si scrive
     * niente, e la pagina dice «già chiuso» invece di «Nota salvata».
     */
    @PostMapping("/sessions/{sessionId}/notes")
    public String updateSessionNote(@PathVariable UUID sessionId,
            @RequestParam(required = false) String notes,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        sessions.updateSessionNote(userId, sessionId, notes);
        if (htmx == null && sessions.find(userId, sessionId).map(workout -> !workout.isFinished()).orElse(false)) {
            redirect.addFlashAttribute("sessionNoteSaved", true);
            return "redirect:/sessions/" + sessionId + "#session-note";
        }
        return answer(sessionId, null, null, WHILE_OPEN, htmx, model, redirect, response);
    }

    /**
     * Corrects when the session happened.
     *
     * <p>The date and time arrive as a wall clock from an {@code <input type="datetime-local">} and
     * are read in the athlete's own zone by the service: "venerdì 18:30" is a different instant in
     * Rome and in Denver, and only the athlete's zone makes it the one they meant.
     *
     * <p>A moment in the future, or further back than the service allows, is refused rather than
     * clamped, and the athlete is told - storing a date nobody chose in the field every other figure
     * is computed from would be worse than the mistake being corrected. Told <b>in the fold, open,
     * with the date as it was typed</b> ({@link #refusedInTheFold}): it came back closed with the
     * stored date, and without a script with no sentence at all (26/09, P9).
     */
    @PostMapping("/sessions/{sessionId}/when")
    public String moveSession(@PathVariable UUID sessionId,
            @RequestParam(name = "when", required = false)
            @org.springframework.format.annotation.DateTimeFormat(iso =
                    org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME)
            java.time.LocalDateTime when,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {

        if (sessions.moveTo(currentUser.get().id(), sessionId, when)) {
            return answer(sessionId, null, null, ANY_STATE, htmx, model, redirect, response);
        }
        return refusedInTheFold(sessionId, "session.when.refused", "typedWhen",
                when == null ? null : when.format(DATE_TIME_INPUT), htmx, model, redirect, response);
    }

    /**
     * How long a workout written up afterwards lasted, in minutes; an empty box goes back to the
     * clock.
     *
     * <p>Davide, 25/09 (S-080): a workout logged afterwards lasted the three minutes between the
     * first and the last tap, and was worth 78 kcal instead of about 236. Only while the workout is
     * open - "Termina" closes it with this - and between 1 and 600 minutes, or the athlete is told,
     * in the fold with the minutes as typed, like the date.
     *
     * <p><b>Three outcomes, not two</b>, like the sets ({@code ExerciseSave}): on a workout closed
     * under the page the duration is not refused for what was typed, and the fold said «da 1 a 600
     * minuti» over a 60 that was fine (verifica delle prove, 26/09). It says «già chiuso» instead.
     */
    @PostMapping("/sessions/{sessionId}/duration")
    public String stateDuration(@PathVariable UUID sessionId,
            @RequestParam(name = "minutes", required = false) Integer minutes,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        if (sessions.stateDuration(userId, sessionId, minutes)
                || sessions.find(userId, sessionId).map(WorkoutSessionView::isFinished).orElse(true)) {
            return answer(sessionId, null, null, WHILE_OPEN, htmx, model, redirect, response);
        }
        return refusedInTheFold(sessionId, "session.duration.refused", "typedMinutes", minutes,
                htmx, model, redirect, response);
    }

    /**
     * A date or a duration refused: the sentence, the fold of «Quando si è svolto» open, and the
     * value as it was typed - in the model for HTMX, in the flash for a page without a script, which
     * used to lose the sentence in the redirect. Accepted, the fold comes back closed and nothing
     * typed is carried: the stored value is the right one.
     */
    private String refusedInTheFold(UUID sessionId, String key, String typedName, Object typed,
            String htmx, Model model, RedirectAttributes redirect, HttpServletResponse response) {
        if (htmx == null) {
            redirect.addFlashAttribute("gymError", key);
            redirect.addFlashAttribute("whenOpen", true);
            if (typed != null) {
                redirect.addFlashAttribute(typedName, typed);
            }
            return "redirect:/sessions/" + sessionId;
        }
        model.addAttribute("whenOpen", true);
        model.addAttribute(typedName, typed);
        return answer(sessionId, null, key, ANY_STATE, htmx, model, redirect, response);
    }

    /**
     * "Termina Allenamento": closes the workout and shows the recap at once (Luca, 21/10: <i>«deve passare
     * immediatamente a una schermata di riepilogo»</i> - it waited, under «Un attimo…», for the coach's summary).
     *
     * <p>With a script the recap asks for the summary itself, once it is on screen ({@code summaryPending}, then
     * {@link #summary}). Without one there is nobody to ask afterwards, so the summary is asked here, before the
     * redirect, as it always was - and a coach that did not answer says why where its summary would be.
     *
     * <p>No note here. The session note has a form of its own that saves on leaving the field, and
     * this one sits beside it: it used to read {@code notes} anyway, receive nothing, and write the
     * note back empty on every finished workout (scan S-146).
     *
     * <p><b>Il foglio «Fine allenamento»</b> (14/11, {@link app.myono.dto.KeepOffer}). Una «Palestra libera», o una seduta di
     * una scheda in cui oggi si sono aggiunti o sostituiti esercizi, a «Termina» non si chiude: va a {@code ?fine}, dove il
     * foglio arriva aperto ({@link #open}), e si chiude da lì con la scelta ({@code keep}). Lo decide il server con la seduta
     * di adesso, e non la pagina: un esercizio sostituito per oggi cambia una carta sola, e un bottone disegnato prima
     * direbbe la cosa sbagliata. Senza script è lo stesso giro, con un rimando; con lo script un {@code HX-Redirect}, e il
     * foglio manda la scelta con htmx, così la pagina che arriva chiede il riepilogo da sé come sempre.
     * <ul>
     * <li>{@code new}: una scheda nuova con gli esercizi di oggi ({@code TrainingPlanService.createFromWorkout}), con il nome
     * del campo o quello proposto; una seduta libera diventa la prima della scheda ({@code becomesThePlan}), e una scheda
     * cambiata resta com'era, senza imparare niente da questa seduta ({@code finish} con la scheda che non impara). Con
     * tutte le schede che può avere non si scrive niente e la seduta resta aperta, con la frase.</li>
     * <li>{@code update}, solo per una scheda: la scheda prende i cambi di oggi per le due strade che c'erano già -
     * «Memorizza per prossime sedute» per gli esercizi aggiunti, «per sempre nella scheda» per quelli sostituiti
     * ({@code keepChangesInThePlan}) - e «Termina» fa il resto, come sempre.</li>
     * <li>{@code today}: «Termina», e la scheda resta com'era: le spunte «Memorizza» messe sopra le carte si tolgono
     * ({@code onlyForToday}), i carichi la scheda li impara come sempre.</li>
     * </ul>
     */
    @PostMapping("/sessions/{sessionId}/finish")
    public String finish(@PathVariable UUID sessionId,
            @RequestParam(name = "keep", required = false) String keep,
            @RequestParam(name = "name", required = false) String name,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        Optional<app.myono.dto.KeepOffer> offer = sessions.keepOffer(userId, sessionId);
        // La scheda di partenza impara dalla seduta, tranne con «Salva come scheda nuova»: lì resta com'era (14/11).
        boolean thePlanLearns = true;
        if (offer.isPresent()) {
            KeepChoice choice = KeepChoice.of(keep);
            if (choice == null || choice == KeepChoice.UPDATE && offer.get().free()) {
                return askToKeep(sessionId, htmx, response);
            }
            if (choice == KeepChoice.NEW && !keptAsANewPlan(userId, sessionId, offer.get(), name)) {
                if (htmx != null) {
                    return answer(sessionId, null, KEEP_FULL, WHILE_OPEN, htmx, model, redirect, response);
                }
                redirect.addFlashAttribute("gymError", KEEP_FULL);
                return "redirect:/sessions/" + sessionId;
            }
            if (choice == KeepChoice.UPDATE) {
                keepTheChanges(userId, sessionId);
            }
            if (choice == KeepChoice.TODAY && !offer.get().free()) {
                sessions.onlyForToday(userId, sessionId);
            }
            thePlanLearns = choice != KeepChoice.NEW || offer.get().free();
        }
        boolean closed = thePlanLearns ? sessions.finish(userId, sessionId) : sessions.finish(userId, sessionId, false);
        if (htmx != null) {
            model.addAttribute("summaryPending", closed);
            return answer(sessionId, null, null, ANY_STATE, htmx, model, redirect, response);
        }
        String refused = closed ? unanswered(sessions.summarise(userId, sessionId)) : null;
        // The coach that did not answer is said once, where its summary would be: in red at the top
        // as well, it was two sentences for one absence, and the first read as an error right after
        // finishing (verifica browser, 26/09, D6). Survives the redirect, and lands in the model under
        // the same name the fragment reads - so the template has one expression, not two.
        if (refused != null) {
            redirect.addFlashAttribute("gymError", refused);
            redirect.addFlashAttribute("errorAt", SUMMARY);
        }
        return answer(sessionId, null, null, ANY_STATE, null, model, redirect, response);
    }

    /** Le tre risposte del foglio «Fine allenamento», lette da un elenco chiuso: il valore arriva dal browser. */
    enum KeepChoice {
        NEW, UPDATE, TODAY;

        static KeepChoice of(String raw) {
            for (KeepChoice known : values()) {
                if (known.name().equalsIgnoreCase(raw == null ? "" : raw.strip())) {
                    return known;
                }
            }
            return null;
        }
    }

    /**
     * Il foglio «Fine allenamento», aperto dal server: a {@code ?fine} con l'ancora sul foglio, un rimando a un invio normale
     * e {@code HX-Redirect} a htmx (mai un {@code redirect:} a htmx).
     */
    private static String askToKeep(UUID sessionId, String htmx, HttpServletResponse response) {
        String sheet = "/sessions/" + sessionId + "?fine#" + KEEP_SHEET;
        if (htmx == null) {
            return "redirect:" + sheet;
        }
        response.setHeader("HX-Redirect", sheet);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return null;
    }

    /**
     * «Salva come scheda»: la scheda nuova con gli esercizi di oggi, e una seduta libera che ne diventa la prima. Le due
     * scritture sono di due servizi; se la seconda non va (la seduta è già della scheda di un invio di prima), la prima si
     * toglie.
     *
     * @return false quando la scheda non è nata (l'atleta ha già tutte quelle che può avere)
     */
    private boolean keptAsANewPlan(UUID userId, UUID sessionId, app.myono.dto.KeepOffer offer, String name) {
        String named = name == null || name.isBlank() ? offer.proposedName() : name;
        Optional<app.myono.service.TrainingPlanService.FromWorkout> written =
                plans.createFromWorkout(userId, named, offer.exercises());
        if (written.isEmpty()) {
            return false;
        }
        // Un secondo invio dello stesso foglio (senza script, un doppio tocco) trova la seduta già della scheda del primo:
        // la scheda scritta per niente se ne va, invece di restare una copia orfana in «Le tue schede» (la revisione del 14/11).
        if (offer.free() && !sessions.becomesThePlan(userId, sessionId, written.get().planId(), written.get().name(),
                written.get().lines())) {
            plans.delete(userId, written.get().planId());
        }
        return true;
    }

    /**
     * «Aggiorna «NOME»»: gli esercizi aggiunti prendono «Memorizza», e ogni sostituito va nella scheda come «per sempre»
     * sopra la carta ({@link #pastSwap}) - la scheda lo prende, poi la riga conta per la voce.
     */
    private void keepTheChanges(UUID userId, UUID sessionId) {
        for (WorkoutSessionService.PlanChange change : sessions.keepChangesInThePlan(userId, sessionId)) {
            WorkoutSessionService.ForGood good = change.good();
            if (plans.replaceForGood(userId, good.planId(), good.planExerciseId(), good.name(), good.catalogId(),
                    LocaleContextHolder.getLocale().getLanguage())) {
                sessions.keptInThePlan(userId, sessionId, change.exerciseLogId());
            }
        }
    }

    /**
     * «Palestra libera» in «Scegli la scheda» (14/11): una seduta di palestra senza scheda, e il tracker vuoto. Il rifiuto -
     * un allenamento già aperto - torna alla palestra di «Scegli la scheda», che dice quale e porta dentro, come «Esegui».
     */
    @PostMapping("/allenamento/palestra-libera")
    public String startFree(RedirectAttributes redirect) {
        String name = messages == null ? null
                : messages.getMessage("session.free.name", null, null, LocaleContextHolder.getLocale());
        app.myono.dto.WorkoutStart start = sessions.startFree(currentUser.get().id(), name);
        if (start.started()) {
            return "redirect:/sessions/" + start.sessionId();
        }
        if (start.wasBlocked()) {
            redirect.addFlashAttribute("workoutAlreadyRunning", start.blockedBy());
        }
        if (start.refusalKey() != null) {
            // Il tetto delle sedute del giorno (14/11): la frase in cima a «Scegli la scheda».
            redirect.addFlashAttribute("startRefusal", start.refusalKey());
        }
        return "redirect:" + START_CHOICE + "?sport=" + app.myono.model.SportType.STRENGTH.id();
    }

    /**
     * Il riepilogo del coach, chiesto dalla pagina di una seduta appena finita quando è sullo schermo (21/10): il
     * riquadro intero, con il riepilogo o con il perché non c'è. Un riepilogo già scritto torna com'è e non costa
     * niente. Una seduta d'altri, aperta o sparita risponde con il riquadro com'è, senza chiedere niente.
     */
    @PostMapping("/sessions/{sessionId}/summary")
    public String summary(@PathVariable UUID sessionId, Model model, HttpServletResponse response) {
        UUID userId = currentUser.get().id();
        String refused = unanswered(sessions.summarise(userId, sessionId));
        Optional<WorkoutSessionView> found = sessions.find(userId, sessionId);
        if (found.isEmpty()) {
            return gone(response);
        }
        model.addAttribute("workout", found.get());
        if (refused != null) {
            model.addAttribute("gymError", refused);
            model.addAttribute("errorAt", SUMMARY);
        }
        return SUMMARY_BOX;
    }

    /**
     * Why the coach did not answer, or null when it did (or was not asked).
     *
     * <p>A refusal is not an error the athlete caused — a busy provider or a reached cap — so it is
     * shown once as a plain notice, in place of the summary, rather than an empty box with no
     * explanation.
     */
    private static String unanswered(Optional<GymCoachReply> reply) {
        return reply.filter(r -> !r.isAnswered()).map(GymCoachReply::messageKey).orElse(null);
    }

    /**
     * One exercise card in place for HTMX, a redirect for everyone else.
     *
     * <p>For every action whose effect is contained in one card: saving its sets, ticking one of
     * them, writing its note, the coach's raise. The sets counter in the
     * header - the numbers and the bar - travels with the card as an out-of-band swap (see
     * {@code oobCounter} and {@code setsCounter} in the fragment), so the response carries both and
     * the page cannot end up half-updated. And the card is told its number in the workout
     * ({@code exerciseNumber}), which the disc in its head shows and which a card on its own cannot
     * know.
     *
     * <p><b>The whole tracker, retargeted, when the card is not the answer.</b> On a workout closed
     * under the page (another tab, the sweep), with «Questo allenamento è già chiuso»: the card came
     * back in its read-only form without a word, the rest went on counting, and a field left said
     * «Esercizio salvato» over nothing saved (26/09, P7). And when the exercise is not there any
     * more: swapping a card that has gone would leave the athlete looking at markup for something
     * that no longer exists. Either way the request aimed at the card, so the answer carries
     * {@code HX-Retarget} ({@link #onTheTracker}); {@code oobCounter} stays out of the model, or the
     * tracker's own counter would ride out of band and leave the header without one.
     *
     * <p>Without a script: a redirect to the card, open ({@code openExerciseId} in the flash, as the
     * builder does), or to the recap with the same sentence. It came back closed, and for every
     * card after the first the next set meant scrolling up and opening it again (verifica browser,
     * 26/09, D2).
     */
    private String answerWithCard(UUID sessionId, UUID exerciseId, String htmx,
            Model model, RedirectAttributes redirect, HttpServletResponse response) {
        UUID reader = currentUser.get().id();
        Optional<WorkoutSessionView> found = sessions.find(reader, sessionId);
        if (htmx == null) {
            if (found.map(WorkoutSessionView::isFinished).orElse(false)) {
                redirect.addFlashAttribute("gymError", ALREADY_CLOSED);
                return "redirect:/sessions/" + sessionId;
            }
            redirect.addFlashAttribute("openExerciseId", exerciseId);
            return "redirect:/sessions/" + sessionId + "#session-exercise-" + exerciseId;
        }
        if (found.isEmpty()) {
            return gone(response);
        }
        WorkoutSessionView workout = found.get();
        if (workout.isFinished()) {
            return onTheTracker(workout, ALREADY_CLOSED, model, response);
        }
        int at = workout.exercises().stream().map(WorkoutExerciseLogView::id).toList().indexOf(exerciseId);
        if (at < 0) {
            return onTheTracker(workout, null, model, response);
        }
        fill(model, workout, null);
        model.addAttribute("exercise", workout.exercises().get(at));
        // Il numero del disco: la carta sola non sa dove sta nella seduta, e la risposta a una spunta
        // sulla terza carta la rimetterebbe senza il suo «3» (ridisegno del tracker, 26/09).
        model.addAttribute("exerciseNumber", at + 1);
        // Tells the fragment to include the header's counter. On a full page render the header
        // draws its own, and two elements with one id is invalid markup.
        model.addAttribute("oobCounter", true);
        return EXERCISE_CARD;
    }

    /**
     * The whole tracker, for a request that aimed at one card: {@code HX-Retarget} and
     * {@code HX-Reswap} put it where the tracker is, and they win over the card's {@code outerHTML}
     * and over a field's {@code hx-swap="none"}. Without them it went inside the card - two
     * trackers, two running counters, and a rest that never stopped (26/09).
     */
    private String onTheTracker(WorkoutSessionView workout, String errorKey, Model model,
            HttpServletResponse response) {
        fill(model, workout, errorKey);
        response.setHeader("HX-Retarget", "#workout-tracker");
        response.setHeader("HX-Reswap", "outerHTML");
        return TRACKER;
    }

    /**
     * A workout that is not the athlete's any more - deleted in another tab, or by the sweep after
     * two hours with nothing ticked. HTMX is told to go to «Scegli la scheda» ({@code HX-Redirect}, with a
     * 204, as {@code OnboardingGate} does): a {@code redirect:} is followed by the XHR, and the whole
     * library page, scripts included, landed inside the card (26/09, P8).
     */
    private static String gone(HttpServletResponse response) {
        response.setHeader("HX-Redirect", START_CHOICE);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
        return null;
    }

    /** La carta «Quanto hai spinto?» di questa seduta finita, se il suo allenamento non lo dice ancora (07/11). */
    private void addEffort(Model model, UUID userId, UUID activity, UUID sessionId) {
        if (efforts == null) {
            return;
        }
        efforts.forActivity(userId, activity, LocaleContextHolder.getLocale()).ifPresent(card -> {
            model.addAttribute("effortAsk", card);
            model.addAttribute("effortBack", sessionId.toString());
        });
    }

    /** «Muscoli al lavoro» on a finished gym or CrossFit workout (10/12, 13/12); nothing while it runs, or on other blocks. */
    private void addMuscleMap(Model model, UUID userId, WorkoutSessionView workout) {
        if (muscleWork != null && workout.isFinished()
                && (!workout.usesBlocks() || workout.sport() == app.myono.model.SportType.CROSSFIT)) {
            muscleWork.ofSession(userId, workout.id()).ifPresent(map -> model.addAttribute("muscleMap", map));
        }
    }

    /** {@code ?mappa} sends the large muscle map open (13/12), when there is one and no other sheet is open. */
    static void openMuscleMap(Model model, String mappa) {
        if (mappa != null && model.getAttribute("muscleMap") != null && model.getAttribute("openSheet") == null) {
            model.addAttribute("openSheet", app.myono.dto.MuscleMap.SHEET);
        }
    }

    /** Injected by setter: the tests that build this controller by hand are many, and those that leave it out draw no map. */
    private app.myono.service.MuscleWork muscleWork;

    @org.springframework.beans.factory.annotation.Autowired
    void setMuscleWork(app.myono.service.MuscleWork muscleWork) {
        this.muscleWork = muscleWork;
    }

    /** What the whole tracker reads, for the swap and the retarget alike. */
    private void fill(Model model, WorkoutSessionView workout, String errorKey) {
        UUID reader = currentUser.get().id();
        model.addAttribute("workout", workout);
        model.addAttribute("gymError", errorKey);
        // «Termina» chiede o no di confermare a seconda del foglio «Fine allenamento» (14/11): viaggia con ogni risposta.
        model.addAttribute("keepOffer", workout.isFinished() || workout.usesBlocks() ? null
                : sessions.keepOffer(reader, workout.id()).orElse(null));
        addMuscleMap(model, reader, workout);
        // «Quanto hai spinto?» con lo scambio di «Termina» (07/11): la riga di activities la seduta la scrive lì.
        if (workout.isFinished()) {
            activities.activityOfSession(reader, workout.id())
                    .ifPresent(activity -> addEffort(model, reader, activity, workout.id()));
        }
        if (workout.usesBlocks()) {
            // Una seduta a blocchi non ha miniature dei carichi, gambe pesanti o avvisi sugli esercizi (09/10).
            model.addAttribute("trends", Map.of());
            model.addAttribute("painAdvice", Map.of());
            model.addAttribute("pastSwaps", Map.of());
            model.addAttribute("howTo", Map.of());
            model.addAttribute("efforts", Map.of());
            return;
        }
        // Le miniature dei carichi viaggiano con la schermata: una lettura sola, la stessa che fa la
        // pagina intera. Senza, una spunta rimanderebbe indietro carte senza curva - e l'andamento
        // sparirebbe a meta' seduta senza che nessuno sappia perche'.
        model.addAttribute("trends", sessions.loadTrends(reader, workout.id()));
        // «Come si esegue» della scheda (12/10): viaggia con ogni carta, come le miniature, o sparirebbe dopo una spunta.
        model.addAttribute("howTo", sessions.howTo(reader, workout.id()));
        model.addAttribute("efforts", sessions.efforts(reader, workout.id()));
        addHeavyLegs(model, reader, workout.id());
        // L'avviso del dolore sopra gli esercizi (lotto 2, 06/10): viaggia con ogni carta, come le miniature.
        model.addAttribute("painAdvice", sessions.painAdvice(reader, workout, LocaleContextHolder.getLocale()));
        addChanges(model, reader, workout);
        model.addAttribute("deloadOffer", sessions.deloadOffer(reader, workout));
        // La sostituzione dell'ultima volta sopra gli esercizi (19/10): viaggia con ogni carta, come l'avviso del dolore.
        model.addAttribute("pastSwaps", sessions.pastSwaps(reader, workout.id()));
        // Le varianti già usate sotto «Imposta una variante» (23/12): viaggiano con ogni carta, come le miniature.
        model.addAttribute("variantsUsed", sessions.variantsUsed(reader, workout.id()));
    }

    /**
     * The tracker in place for HTMX, a redirect for everyone else.
     *
     * <p>Every form that answers here aims at {@code #workout-tracker}, or swaps nothing (the
     * session note). A workout that is not the caller's any more has no tracker to render:
     * {@link #gone}.
     *
     * <p><b>An action that writes only on an open workout says «già chiuso»</b> when the workout
     * closed under the page ({@link #WHILE_OPEN}): «Rimuovi esercizio», the heavy legs, adding an
     * exercise, the duration. They answered with the recap and not a word, while the actions on a
     * card said it (verifiche del server D2 e delle prove, 26/09). The date and the question at the
     * end are allowed on a closed workout, and say nothing of the kind.
     *
     * <p>Without a script the card the action was about comes back open, with {@code openExerciseId}
     * in the flash, and the anchor lands on it under the bar ({@code .session-exercise},
     * {@code scroll-margin-top}).
     *
     * @param exerciseId    the exercise just worked on, so the redirect lands there rather than at
     *                      the top of a long workout; null when the action was not about one
     * @param errorKey      i18n key to show above the tracker, or null
     * @param onlyWhileOpen whether the action writes only on an open workout
     * @param htmx          set by HTMX on requests it makes; absent for a plain form post
     */
    private String answer(UUID sessionId, UUID exerciseId, String errorKey, boolean onlyWhileOpen,
            String htmx, Model model, RedirectAttributes redirect, HttpServletResponse response) {
        UUID reader = currentUser.get().id();
        if (htmx != null) {
            return sessions.find(reader, sessionId).map(workout -> {
                boolean closed = onlyWhileOpen && workout.isFinished();
                fill(model, workout, closed ? ALREADY_CLOSED : errorKey);
                return TRACKER;
            }).orElseGet(() -> gone(response));
        }
        if (onlyWhileOpen && sessions.find(reader, sessionId).map(WorkoutSessionView::isFinished).orElse(false)) {
            redirect.addFlashAttribute("gymError", ALREADY_CLOSED);
            return "redirect:/sessions/" + sessionId;
        }
        if (exerciseId == null) {
            return "redirect:/sessions/" + sessionId;
        }
        redirect.addFlashAttribute("openExerciseId", exerciseId);
        return "redirect:/sessions/" + sessionId + "#session-exercise-" + exerciseId;
    }
}
