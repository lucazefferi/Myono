package app.hybrx.service;

import java.util.UUID;

import app.hybrx.dto.LoadPoint;
import app.hybrx.repository.WorkoutSessionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import app.hybrx.dto.GymCoachReply;
import app.hybrx.model.WorkoutSession;

/**
 * The gym coach's comment on a whole session, after «Termina».
 *
 * <p>Era due commenti: anche quello su un esercizio, chiesto con «Chiedi al coach» sotto ogni carta del tracker. Tolto
 * il 02/11 (Luca: <i>«Elimina chiedi al coach sotto ogni esercizio, lascia solo commento alla fine»</i>), con quello
 * sotto un blocco di una seduta a blocchi.
 *
 * <p>A separate service from {@link ChatService} rather than a mode of it, because there is no
 * conversation here to append to and no thread to store — the comment is generated once, cached
 * on the session it is about, and never replayed as history to a later call. What it
 * shares with the chat is everything that keeps a call to an external provider safe: the same
 * {@link AiBudgetGuard} ledger, the same concurrency limit, and the same sanitising step before
 * anything reaches a page (spec §7.8, §9.9, §9.10).
 *
 * <p>The prompt context is prepared separately from the provider call. That split is deliberate:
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
    /** I carichi delle sedute passate sulla stessa scheda: la volta prima di ogni esercizio (03/10). */
    private final WorkoutSessionRepository sessions;
    /** Quello che ha mangiato oggi e ieri, per il riepilogo della seduta (29/10). */
    private final EatingFigures eating;
    /**
     * Il peso del monitor, per il riepilogo della seduta (02/11): con il cibo e senza il peso scriveva «senza il peso
     * attuale non posso indicare i g/kg», con mesi di pesate salvate.
     */
    private final WeightLogService weights;

    /**
     * Quante righe (esercizio, seduta) si leggono per trovare la volta prima: dodici sedute a dieci
     * esercizi. Un tetto di sicurezza, non una finestra.
     */
    static final int LAST_TIME_ROWS = 120;

    /** Senza il blocco del profilo: le prove che costruiscono il servizio a mano. */
    public GymCoachService(OneShotCoach oneShot, GymCoachPrompt prompt, UserService users,
            OpenInjuries injuries, AthleteClock clock, AthleteNotes notes, WorkoutSessionRepository sessions,
            EatingFigures eating, WeightLogService weights) {
        this(oneShot, prompt, users, injuries, clock, notes, sessions, eating, weights, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public GymCoachService(OneShotCoach oneShot, GymCoachPrompt prompt, UserService users,
            OpenInjuries injuries, AthleteClock clock, AthleteNotes notes, WorkoutSessionRepository sessions,
            EatingFigures eating, WeightLogService weights, AthleteBasics basics) {
        this.basics = basics;
        this.oneShot = oneShot;
        this.prompt = prompt;
        this.users = users;
        this.injuries = injuries;
        this.clock = clock;
        this.notes = notes;
        this.sessions = sessions;
        this.eating = eating;
        this.weights = weights;
    }

    /**
     * Executes a previously snapshotted session request, with no JPA entity kept alive, and with what the athlete ate
     * today and yesterday: il riepilogo diceva di non avere i dati dell'alimentazione, con il monitor pieno (Luca, 28/10;
     * vedi {@link EatingFigures}), e con il peso del monitor: con il cibo e senza il peso scriveva «senza il peso attuale non
     * posso indicare i g/kg» (Luca, 02/11: «ora dice che non sa il mio peso ma ho uno storico importante nel monitor del
     * peso»). Il blocco del peso è quello della chat e della home ({@link WeightTrendPrompt}). Letti qui, dopo la
     * transazione della fotografia: sono letture brevi, ognuna con la sua.
     */
    public GymCoachReply sessionSummary(UUID userId, String context) {
        StringBuilder withEating = new StringBuilder(context);
        eating.appendTo(withEating, userId);
        withEating.append("\nBODY WEIGHT (from the weight monitor)\n");
        WeightTrendPrompt.appendTo(withEating, weights.trendFor(userId));
        return ask(userId, "gym-summary", withEating.toString());
    }

    /** Pure snapshot used inside a short transaction before a session AI call, with every last time. */
    String sessionContext(WorkoutSession session) {
        return prompt.sessionContext(session, lastTimes(session), clock.zoneOf(session.getUserId()));
    }

    /**
     * Per ogni voce della scheda, il carico piu' pesante della seduta piu' recente PRIMA di questa, con lo stesso
     * esercizio che la voce ha oggi.
     *
     * <p>Una query sola per tutta la seduta (una per esercizio e' il difetto di partenza), le stesse
     * righe del grafico del carico. Niente per una seduta libera, che non ha una scheda da cui
     * ricordare. E niente di un altro esercizio sulla stessa voce: dopo «Sostituisci» la voce della panca inclinata
     * aveva alle spalle la piana, e il coach confrontava la prima inclinata con i chili della piana (05/10). Per lui
     * e' la prima volta, ed e' vero.
     */
    private java.util.Map<UUID, LoadPoint> lastTimes(WorkoutSession session) {
        if (session.getPlanId() == null || session.getStartedAt() == null) {
            return java.util.Map.of();
        }
        java.util.Map<UUID, app.hybrx.dto.ExerciseKey> oggi = new java.util.HashMap<>();
        for (app.hybrx.model.WorkoutExerciseLog exercise : session.getExercises()) {
            if (exercise.countsForThePlan()) {
                oggi.put(exercise.getPlanExerciseId(),
                        app.hybrx.dto.ExerciseKey.ofLine(exercise.getCatalogId(), exercise.getExerciseName()));
            }
        }
        java.util.Map<UUID, LoadPoint> last = new java.util.HashMap<>();
        for (app.hybrx.dto.ExerciseLoadPoint point : sessions.loadTrendOfPlan(session.getUserId(),
                session.getPlanId(), PageRequest.of(0, LAST_TIME_ROWS))) {
            if (!point.when().isBefore(session.getStartedAt()) || !point.key().equals(oggi.get(point.planExerciseId()))) {
                continue;
            }
            LoadPoint seen = last.get(point.planExerciseId());
            if (seen == null || point.when().isAfter(seen.when()) || point.when().equals(seen.when())
                    && point.kg().compareTo(seen.kg()) > 0) {
                last.put(point.planExerciseId(), new LoadPoint(point.planExerciseId(), point.when(), point.kg()));
            }
        }
        return last;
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
        String system = prompt.systemPrompt(users.getProfile(userId).preferredLanguage());
        // In fondo al contesto della seduta: un esercizio fatto su una spalla che
        // l'atleta ha segnato come infortunata non si giudica come lo stesso esercizio su una spalla
        // sana. Vedi OpenInjuries (scan di produzione S-059).
        StringBuilder withInjuries = new StringBuilder(context);
        injuries.appendTo(withInjuries, userId, clock.today(userId));
        // E le note, che non arrivavano: "risolvi il problema del coach palestra". Chi scriveva «ho
        // mal di gamba» se lo sentiva ignorare proprio dal commento allo squat. Vedi AthleteNotes.
        notes.appendTo(withInjuries, userId, clock.today(userId), clock.zoneOf(userId));
        // E chi è (07/11, Luca: «Deve SEMPRE considerare tutto [...] per qualsiasi cosa»): età, sesso, taglia, quanto si allena.
        if (basics != null) {
            basics.appendTo(withInjuries, userId, clock.today(userId));
        }
        return oneShot.ask(userId, feature, system, withInjuries.toString(), ERRORS);
    }

    private static final OneShotCoach.ErrorKeys ERRORS = OneShotCoach.ErrorKeys.under("gym.error");

    /** Chi è l'atleta (07/11), o null nelle prove che costruiscono il servizio a mano. */
    private final AthleteBasics basics;
}
