package app.hybrx.service;

import java.util.UUID;

import org.springframework.stereotype.Service;

import app.hybrx.dto.GymCoachReply;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;

/**
 * The gym coach's two comments: one exercise's deviations, and a whole session's.
 *
 * <p>A separate service from {@link ChatService} rather than a mode of it, because there is no
 * conversation here to append to and no thread to store — each comment is generated once, cached
 * on the exercise or session it is about, and never replayed as history to a later call. What it
 * shares with the chat is everything that keeps a call to an external provider safe: the same
 * {@link AiBudgetGuard} ledger, the same concurrency limit, and the same sanitising step before
 * anything reaches a page (spec §7.8, §9.9, §9.10).
 *
 * <p>The prompt context can be prepared separately from the provider call. That split is deliberate:
 * callers that own a database transaction build an immutable {@link String} snapshot while their
 * entities are attached, commit, and only then call the external provider. A slow model therefore
 * never holds a database connection open just to keep a JPA entity readable.
 *
 * <p>If anything goes wrong — no provider, budget exhausted, the call itself fails — the caller
 * gets an explanatory key and the workout keeps working without a comment. Nothing here throws.
 */
@Service
public class GymCoachService {

    private final OneShotCoach oneShot;
    private final GymCoachPrompt prompt;
    private final UserService users;
    /** Gli infortuni aperti: una spalla dolorante cambia cosa si dice di una panca. */
    private final OpenInjuries injuries;
    private final AthleteClock clock;
    /** Le note aperte: «ho mal di gamba» cambia cosa si dice di uno squat. */
    private final AthleteNotes notes;

    public GymCoachService(OneShotCoach oneShot, GymCoachPrompt prompt, UserService users,
            OpenInjuries injuries, AthleteClock clock, AthleteNotes notes) {
        this.oneShot = oneShot;
        this.prompt = prompt;
        this.users = users;
        this.injuries = injuries;
        this.clock = clock;
        this.notes = notes;
    }

    /**
     * Comments on one exercise: quello che era previsto contro quello che è stato fatto.
     *
     * <p>Rifiutava di spendere una chiamata quando niente si era scostato dal piano, e il tracker
     * offriva il bottone solo lì. Su una scheda eseguita alla lettera — il caso normale — sotto la
     * tabella non c'era più niente: <i>"perché hai tolto chiedi a Hybrx sotto l'esercizio?"</i>.
     * Chi lo preme non sta chiedendo cosa è cambiato: chiede se andava bene così, e «il piano l'hai
     * rispettato» è una risposta. Quante chiamate si pagano lo decide {@code AiBudgetGuard}, che è
     * il posto in cui si decide, e non una condizione sparsa qui.
     */
    public GymCoachReply exerciseFeedback(UUID userId, WorkoutExerciseLog exercise) {
        return exerciseFeedback(userId, exerciseContext(exercise));
    }

    /** Executes a previously snapshotted exercise request, with no JPA entity kept alive. */
    public GymCoachReply exerciseFeedback(UUID userId, String context) {
        return ask(userId, "gym-feedback", context);
    }

    /** Analyses the whole session at "Termina Allenamento": every exercise, once. */
    public GymCoachReply sessionSummary(UUID userId, WorkoutSession session) {
        return sessionSummary(userId, sessionContext(session));
    }

    /** Executes a previously snapshotted session request, with no JPA entity kept alive. */
    public GymCoachReply sessionSummary(UUID userId, String context) {
        return ask(userId, "gym-summary", context);
    }

    /** Pure snapshot used inside a short transaction before an exercise AI call. */
    String exerciseContext(WorkoutExerciseLog exercise) {
        return prompt.exerciseContext(exercise);
    }

    /** Pure snapshot used inside a short transaction before a session AI call. */
    String sessionContext(WorkoutSession session) {
        return prompt.sessionContext(session);
    }

    /**
     * The shared one-shot call, with the gym's own system prompt and its own error wording.
     *
     * <p>The budget check, the ledger entry, the concurrency slot, the metrics and the sanitising
     * used to be written out here. They are in {@link OneShotCoach} now, because the dashboard's
     * box comments need exactly the same forty lines and two copies of that is two places to get a
     * released slot or an unsanitised reply wrong.
     */
    private GymCoachReply ask(UUID userId, String feature, String context) {
        var language = users.getProfile(userId).preferredLanguage();
        // In fondo al contesto della seduta, per ogni commento: un esercizio fatto su una spalla che
        // l'atleta ha segnato come infortunata non si giudica come lo stesso esercizio su una spalla
        // sana. Vedi OpenInjuries (scan di produzione S-059).
        StringBuilder withInjuries = new StringBuilder(context);
        injuries.appendTo(withInjuries, userId, clock.today(userId));
        // E le note, che non arrivavano: "risolvi il problema del coach palestra". Chi scriveva «ho
        // mal di gamba» se lo sentiva ignorare proprio dal commento allo squat. Vedi AthleteNotes.
        notes.appendTo(withInjuries, userId, clock.today(userId), clock.zoneOf(userId));
        return oneShot.ask(userId, feature, prompt.systemPrompt(language), withInjuries.toString(),
                ERRORS);
    }

    private static final OneShotCoach.ErrorKeys ERRORS = OneShotCoach.ErrorKeys.under("gym.error");
}
