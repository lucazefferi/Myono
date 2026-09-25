package app.hybrx.controller;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import app.hybrx.dto.GymCoachReply;
import app.hybrx.dto.Pages;
import app.hybrx.dto.SetFields;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.TrainingHistoryService;
import app.hybrx.service.WorkoutSessionService;

/**
 * The Tracker: a workout in progress, and its finished recap.
 *
 * <p>Every action answers twice. A plain form post replies with a redirect; a request from HTMX
 * gets the tracker fragment alone, swapped in place. That difference is the whole feature here:
 * this page is open on a phone mid-set, and a full reload after every tick sent the athlete back
 * to the top of the workout to find their place again. Without JavaScript the redirect still
 * works, every button included — which matters in a gym, on whatever connection the gym has.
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

    private final WorkoutSessionService sessions;
    private final TrainingHistoryService history;
    private final CurrentUserProvider currentUser;

    public WorkoutSessionController(WorkoutSessionService sessions, TrainingHistoryService history,
            CurrentUserProvider currentUser) {
        this.sessions = sessions;
        this.history = history;
        this.currentUser = currentUser;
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
     */
    @GetMapping("/sessions")
    public String history(@RequestParam(defaultValue = "0") int page, Model model) {
        addHistory(model, page);
        return "session/list";
    }

    /**
     * Deletes one logged workout, with everything logged under it.
     *
     * <p>Answers twice like every other action here: the list alone for HTMX, swapped where the
     * athlete is standing, and a redirect for a plain form post.
     *
     * <p>The page number travels with the request so the athlete stays on the page they were
     * reading. Deleting the last row of page 3 can leave page 3 empty, which is honest — the pager
     * still offers "newer", and inventing a jump to another page would move them somewhere they did
     * not ask to be.
     */
    @PostMapping("/sessions/{sessionId}/delete")
    public String delete(@PathVariable UUID sessionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) String from,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model) {

        sessions.delete(currentUser.get().id(), sessionId);
        if (htmx != null) {
            addHistory(model, page);
            return "fragments/workout-history :: historyList";
        }
        // Deleted from inside the workout itself: home, not the history list. The workout the
        // athlete was standing in no longer exists, and the page that shows it is gone with it —
        // the home is where the "in esecuzione" reminder was, so it is where they can see that the
        // thing they just deleted has actually gone.
        if ("tracker".equals(from)) {
            return "redirect:/dashboard";
        }
        return "redirect:/sessions" + (page > 0 ? "?page=" + page : "");
    }

    /** One page of the history, for the page and for the fragment alike. */
    private void addHistory(Model model, int page) {
        UUID userId = currentUser.get().id();
        int wanted = Pages.within(page);
        model.addAttribute("workouts", history.page(userId, wanted));
        model.addAttribute("page", wanted);
        model.addAttribute("total", history.count(userId));
        model.addAttribute("pageSize", TrainingHistoryService.PAGE_SIZE);
    }

    @GetMapping("/sessions/{sessionId}")
    public String open(@PathVariable UUID sessionId, Model model) {
        UUID userId = currentUser.get().id();
        return sessions.find(userId, sessionId)
                .map(workout -> {
                    model.addAttribute("workout", workout);
                    model.addAttribute("trends", sessions.loadTrends(userId, sessionId));
                    addHeavyLegs(model, userId, sessionId);
                    return "session/index";
                })
                .orElse("redirect:/plans");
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
     * @param toggle the set to flip, sent by the tick button; absent when "Salva" was pressed
     * @param fields every field of the form, including the CSRF token and the toggle, which
     *               {@code SetFields} ignores because they do not match its prefixes
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/save")
    public String saveExercise(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(name = "toggle", required = false) UUID toggle,
            @RequestParam(name = "name", required = false) String name,
            @RequestParam Map<String, String> fields,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model,
            RedirectAttributes redirect) {

        UUID userId = currentUser.get().id();
        sessions.saveExercise(userId, sessionId, exerciseId, SetFields.parse(fields), toggle, name);
        // Qui c'era l'aggiunta di una serie, arrivata con lo stesso invio: "togli la possibilita'
        // di aggiungere una serie mentre la scheda e' in esecuzione". La seduta esegue quello che
        // la scheda dice, e una serie in piu' e' una modifica alla scheda - che si fa sulla scheda.
        // "Esercizio salvato", under the button that was pressed. Only for Salva: a tick answers
        // for itself by appearing, and a confirmation on every set ticked would be four of them
        // down one exercise. Carried by exercise id rather than as a bare flag because on a page
        // rendered whole - no scripting, so a redirect - the card is repeated once per exercise
        // and a flag would put the message under all of them.
        // La conferma appare per il salvataggio esplicito - il bottone senza script, o "Aggiungi".
        // Non per una spunta, che risponde da se' comparendo, e non per un campo lasciato: quello
        // torna con hx-swap="none", quindi questa carta non viene nemmeno ridisegnata e la conferma
        // la scopre app.js sul segnalino che e' gia' li'.
        if (toggle == null) {
            model.addAttribute("savedExerciseId", exerciseId);
            redirect.addFlashAttribute("savedExerciseId", exerciseId);
        }
        return answerWithCard(sessionId, exerciseId, null, htmx, model);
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
     * guarda a ogni campo lasciato.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/note")
    public String updateNote(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestParam(required = false) String note,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.updateExerciseNote(currentUser.get().id(), sessionId, exerciseId, note);
        return answerWithCard(sessionId, exerciseId, null, htmx, model);
    }

    /**
     * Il foglio con l'andamento dei carichi di un esercizio.
     *
     * <p>Arriva su richiesta dentro {@code #trend-slot}, che sta una volta sola in fondo alla
     * pagina: una seduta da otto esercizi vorrebbe dire otto fogli nel markup per l'unico che forse
     * verrà aperto. È la strada che fa già la cartolina da condividere.
     *
     * <p>Senza andamento non si risponde con un foglio che dice «niente»: la scritta che lo apre
     * compare solo dove un andamento c'è, quindi questo è il caso della pagina lasciata aperta
     * mentre la seduta cambiava sotto, e uno slot vuoto non apre nulla.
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
     * Aggiunge un esercizio alla seduta in corso, e basta: «Nuovo esercizio» con una serie vuota.
     *
     * <p><b>Nessun parametro</b>, perché è lo stesso comando del costruttore di schede: <i>"la
     * funzionalità aggiungi un esercizio deve funzionare come aggiungi un esercizio quando stai
     * creando la scheda, identico"</i>. Nome e serie si scrivono nella carta, dove si correggono
     * comunque.
     *
     * <p>{@code openExerciseId} fa arrivare quella carta <b>aperta</b>, ed è deciso qui e non dallo
     * script: senza JavaScript la risposta è un redirect con l'ancora sulla stessa carta, e la
     * regola resta una sola per tutte e due le strade.
     */
    @PostMapping("/sessions/{sessionId}/exercises")
    public String addExercise(@PathVariable UUID sessionId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        UUID added = sessions.addExercise(currentUser.get().id(), sessionId).orElse(null);
        model.addAttribute("openExerciseId", added);
        return answer(sessionId, added, null, htmx, model);
    }

    /**
     * Removes an exercise added by mistake during the workout.
     *
     * <p>Only an added one — the service refuses a planned exercise, because "planned and skipped" is
     * something the coach reads and deleting it would make a half-done workout look complete.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/delete")
    public String removeExercise(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.removeAddedExercise(currentUser.get().id(), sessionId, exerciseId);
        // No anchor: the exercise the redirect would have scrolled to is the one just removed.
        return answer(sessionId, null, null, htmx, model);
    }

    /**
     * "Quali di questi tieni nella scheda?" — the answer, either way.
     *
     * <p>Asked once, when the workout closes and it turns out to hold exercises the schedule does
     * not. Both answers are recorded: an empty selection means "none of these", and it has to be
     * stored, or the question comes back on every visit to a workout that is already closed.
     */
    @PostMapping("/sessions/{sessionId}/adopt")
    public String adopt(@PathVariable UUID sessionId,
            @RequestParam(name = "keep", required = false) List<UUID> keep,
            @RequestParam(name = "none", required = false) String none,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        UUID userId = currentUser.get().id();
        // "Nessuno di questi" arrives as a field on the button rather than as an empty selection,
        // because with scripts off the ticks are still in the payload — nothing clears them — and
        // reading the selection alone would keep everything the athlete just declined.
        if (none == null) {
            sessions.adoptIntoPlan(userId, sessionId, keep == null ? List.of() : keep);
        }
        // Either way the question has been answered, and an answer that is not recorded is a
        // question asked again on every visit.
        sessions.declineAdoption(userId, sessionId);
        return answer(sessionId, null, null, htmx, model);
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
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.heavyLegs(currentUser.get().id(), sessionId, exerciseId, actionOf(action));
        return answer(sessionId, exerciseId, null, htmx, model);
    }

    private static WorkoutSessionService.HeavyLegsAction actionOf(String raw) {
        for (var known : WorkoutSessionService.HeavyLegsAction.values()) {
            if (known.name().equals(raw)) {
                return known;
            }
        }
        return null;
    }

    /** Il riquadro delle gambe pesanti, dovunque si renda il tracker intero. */
    private void addHeavyLegs(Model model, UUID userId, UUID sessionId) {
        model.addAttribute("heavyLegs", sessions.heavyLegsBrief(userId, sessionId).orElse(null));
    }

    /**
     * The athlete confirms the coach's suggested heavier load for one exercise. The badge stays;
     * the prompt goes. The card is redrawn so the confirmation controls disappear.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/raise/confirm")
    public String confirmRaise(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.confirmRaise(currentUser.get().id(), sessionId, exerciseId);
        return answerWithCard(sessionId, exerciseId, null, htmx, model);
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
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.declineRaise(currentUser.get().id(), sessionId, exerciseId);
        return answerWithCard(sessionId, exerciseId, null, htmx, model);
    }


    /**
     * "Chiedi al coach": one cached comment on this exercise's deviations.
     *
     * <p>The button that posts here is only shown once a set has actually changed, but the service
     * checks the same rule again rather than trusting the page — a stale tab must not be able to
     * spend a call on an exercise that has nothing to comment on.
     */
    @PostMapping("/sessions/{sessionId}/exercises/{exerciseId}/feedback")
    public String requestFeedback(@PathVariable UUID sessionId, @PathVariable UUID exerciseId,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {
        Optional<GymCoachReply> reply = sessions.requestExerciseFeedback(
                currentUser.get().id(), sessionId, exerciseId);
        return answerWithCard(sessionId, exerciseId, refusal(reply, htmx, redirect), htmx, model);
    }

    @PostMapping("/sessions/{sessionId}/notes")
    public String updateSessionNote(@PathVariable UUID sessionId,
            @RequestParam(required = false) String notes,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        sessions.updateSessionNote(currentUser.get().id(), sessionId, notes);
        return answer(sessionId, null, null, htmx, model);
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
     * is computed from would be worse than the mistake being corrected.
     */
    @PostMapping("/sessions/{sessionId}/when")
    public String moveSession(@PathVariable UUID sessionId,
            @RequestParam(name = "when", required = false)
            @org.springframework.format.annotation.DateTimeFormat(iso =
                    org.springframework.format.annotation.DateTimeFormat.ISO.DATE_TIME)
            java.time.LocalDateTime when,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {

        boolean moved = sessions.moveTo(currentUser.get().id(), sessionId, when);
        return answer(sessionId, null, moved ? null : "session.when.refused", htmx, model);
    }

    /**
     * How long a workout written up afterwards lasted, in minutes; an empty box goes back to the
     * clock.
     *
     * <p>Davide, 25/09 (S-080): a workout logged afterwards lasted the three minutes between the
     * first and the last tap, and was worth 78 kcal instead of about 236. Only while the workout is
     * open - "Termina" closes it with this - and between 1 and 600 minutes, or the athlete is told.
     */
    @PostMapping("/sessions/{sessionId}/duration")
    public String stateDuration(@PathVariable UUID sessionId,
            @RequestParam(name = "minutes", required = false) Integer minutes,
            @RequestHeader(value = "HX-Request", required = false) String htmx, Model model) {
        boolean stated = sessions.stateDuration(currentUser.get().id(), sessionId, minutes);
        return answer(sessionId, null, stated ? null : "session.duration.refused", htmx, model);
    }

    /**
     * "Termina Allenamento": closes the workout and asks the coach for one closing analysis.
     *
     * <p>No note here. The session note has a form of its own that saves on leaving the field, and
     * this one sits beside it: it used to read {@code notes} anyway, receive nothing, and write the
     * note back empty on every finished workout (scan S-146).
     */
    @PostMapping("/sessions/{sessionId}/finish")
    public String finish(@PathVariable UUID sessionId,
            @RequestHeader(value = "HX-Request", required = false) String htmx,
            Model model, RedirectAttributes redirect) {
        Optional<GymCoachReply> reply = sessions.finish(currentUser.get().id(), sessionId);
        return answer(sessionId, null, refusal(reply, htmx, redirect), htmx, model);
    }

    /**
     * Surfaces why the coach did not answer.
     *
     * <p>A refusal is not an error the athlete caused — a busy provider or a reached cap — so it is
     * shown once as a plain notice rather than silently leaving the "ask the coach" button in place
     * with no explanation.
     *
     * @return the message key for the swapped fragment; null when there is nothing to say, or when
     *         the answer is a redirect and the key has been put in the flash instead
     */
    private String refusal(Optional<GymCoachReply> reply, String htmx, RedirectAttributes redirect) {
        String key = reply.filter(r -> !r.isAnswered()).map(GymCoachReply::messageKey).orElse(null);
        if (key != null && htmx == null) {
            // Survives the redirect, and lands in the model under the same name the fragment
            // reads - so the template has one expression, not two.
            redirect.addFlashAttribute("gymError", key);
            return null;
        }
        return key;
    }

    /**
     * One exercise card in place for HTMX, a redirect for everyone else.
     *
     * <p>For every action whose effect is contained in one card: saving its sets, ticking one of
     * them, adding one, writing its note, asking the coach about it. The sets counter in the header
     * travels with the card as an out-of-band swap — see {@code oobCounter} in the fragment — so the
     * response carries both and the page cannot end up half-updated.
     *
     * <p>Falls back to the whole tracker when the exercise is no longer there, which is what a page
     * left open after a delete looks like: swapping a card that has gone would leave the athlete
     * looking at markup for something that no longer exists.
     */
    private String answerWithCard(UUID sessionId, UUID exerciseId, String errorKey,
            String htmx, Model model) {
        if (htmx == null) {
            return "redirect:/sessions/" + sessionId + "#session-exercise-" + exerciseId;
        }
        UUID lettore = currentUser.get().id();
        return sessions.find(lettore, sessionId).map(workout -> {
            model.addAttribute("workout", workout);
            model.addAttribute("gymError", errorKey);
            model.addAttribute("trends", sessions.loadTrends(lettore, sessionId));
            addHeavyLegs(model, lettore, sessionId);
            var card = workout.exercises().stream()
                    .filter(e -> e.id().equals(exerciseId)).findFirst().orElse(null);
            if (card == null) {
                return TRACKER;
            }
            model.addAttribute("exercise", card);
            // Tells the fragment to include the header's counter. On a full page render the header
            // draws its own, and two elements with one id is invalid markup.
            model.addAttribute("oobCounter", true);
            return EXERCISE_CARD;
        }).orElse("redirect:/plans");
    }

    /**
     * The tracker in place for HTMX, a redirect for everyone else.
     *
     * @param exerciseId the exercise just worked on, so the redirect lands there rather than at the
     *                   top of a long workout; null when the action was not about one
     * @param errorKey   i18n key to show above the tracker, or null
     * @param htmx       set by HTMX on requests it makes; absent for a plain form post
     */
    private String answer(UUID sessionId, UUID exerciseId, String errorKey, String htmx, Model model) {
        if (htmx != null) {
            // A session that is not the caller's has no fragment to render. Ask the browser for
            // the library rather than swapping in an empty tracker.
            UUID userId = currentUser.get().id();
            return sessions.find(userId, sessionId).map(workout -> {
                model.addAttribute("workout", workout);
                model.addAttribute("gymError", errorKey);
                // Le miniature dei carichi viaggiano con la schermata: una lettura sola, la stessa
                // che fa la pagina intera. Senza, una spunta rimanderebbe indietro carte senza
                // curva - e l'andamento sparirebbe a meta' seduta senza che nessuno sappia perche'.
                model.addAttribute("trends", sessions.loadTrends(userId, sessionId));
                addHeavyLegs(model, userId, sessionId);
                return TRACKER;
            }).orElse("redirect:/plans");
        }
        String anchor = exerciseId == null ? "" : "#session-exercise-" + exerciseId;
        return "redirect:/sessions/" + sessionId + anchor;
    }
}
