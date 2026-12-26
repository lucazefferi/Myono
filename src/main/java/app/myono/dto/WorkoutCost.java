package app.myono.dto;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Quanto è costato un allenamento alla condizione, in punti dell'anello (07/11, la condizione nuova).
 *
 * <p>Luca: <i>«Eseguo una scheda di palestra [...] evidenzia carichi, ripetizioni, riposi e stima, così come ora stima il
 * consumo calorico, stima la pesantezza dell'esercizio e si sottrae alla condizione di 100%»</i>; e <i>«I coefficienti si
 * basano sui risultati dei test a inizio piano e periodici»</i>. Un allenamento costa {@link #HARD_HOUR} punti per un'ora
 * dura, in proporzione alla durata e all'intensità; l'intensità viene, nell'ordine, da quello che l'atleta ha detto
 * («Quanto hai spinto?»), dal cardiofrequenzimetro, dal contenuto letto contro i suoi test, e altrimenti dallo sport.
 * Il recupero lo fa {@link RecoveryPace}, in {@link DashboardSummary#readiness()}.
 *
 * <p>I numeri sono una proposta, da far rivedere a Davide (regole di allenamento): stanno qui, uno per riga.
 *
 * @param activityId l'allenamento
 * @param end        quando è finito: da lì comincia a recuperare
 * @param points     quanto toglie appena finito
 * @param basis      da dove viene l'intensità
 * @param title      the workout's title, or null
 * @param sport      its sport type, or null
 */
public record WorkoutCost(UUID activityId, Instant end, double points, Basis basis, String title, String sport) {

    /** Without the name: what each estimate builds, named afterwards by {@link #named}. */
    public WorkoutCost(UUID activityId, Instant end, double points, Basis basis) {
        this(activityId, end, points, basis, null, null);
    }

    /** The same cost, weighing at least {@code floor} points: a test done flat out (26/12). */
    public WorkoutCost atLeast(double floor) {
        return new WorkoutCost(activityId, end, Math.max(points, floor), basis, title, sport);
    }

    /** The same cost with the workout's title and sport, for the condition sheet that says what it counted. */
    public WorkoutCost named(String title, String sport) {
        return new WorkoutCost(activityId, end, points, basis, title, sport);
    }

    /** Un'ora dura: il punto di partenza di ogni stima, lo stesso della condizione di prima (una seduta dura ieri ≈ 55). */
    public static final double HARD_HOUR = 55;

    /** Un allenamento da solo non porta l'anello al pavimento: due ore a tutta tolgono questo, al più. */
    public static final double MOST_PER_WORKOUT = 80;

    /** Oltre due ore la durata non conta di più: il costo lo dice già l'intensità. */
    static final double LONGEST_HOURS = 2;

    /** Lo sforzo detto che vale un'ora dura: 7, l'inizio di «Ho dato tutto». */
    static final double HARD_EFFORT = 7;

    /** Un carico TRIMP di 100 è un'ora dura. */
    static final double HARD_TRIMP = 100;

    /** Da dove viene l'intensità, dal più fidato. */
    public enum Basis {
        /** «Quanto hai spinto?», detto dall'atleta. */
        EFFORT,
        /** Il carico dal cardiofrequenzimetro (TRIMP). */
        HEART_RATE,
        /** I carichi delle serie contro il test di forza, o il passo contro il test di corsa. */
        CONTENT,
        /** La sola durata, con l'intensità tipica dello sport. */
        DURATION
    }

    /** Dallo sforzo detto, da 1 a 10, sulla durata. */
    public static WorkoutCost ofEffort(UUID activityId, Instant end, int seconds, int effort) {
        return new WorkoutCost(activityId, end, of(seconds, effort / HARD_EFFORT), Basis.EFFORT);
    }

    /** Dal carico del cardiofrequenzimetro, che contiene già la durata. */
    public static WorkoutCost ofHeartRate(UUID activityId, Instant end, double trimp) {
        return new WorkoutCost(activityId, end, Math.min(MOST_PER_WORKOUT, HARD_HOUR * trimp / HARD_TRIMP),
                Basis.HEART_RATE);
    }

    /** Da un'intensità letta dal contenuto (1 = un'ora dura), sulla durata. */
    public static WorkoutCost ofContent(UUID activityId, Instant end, int seconds, double intensity) {
        return new WorkoutCost(activityId, end, of(seconds, intensity), Basis.CONTENT);
    }

    /** Dalla durata e dallo sport. */
    public static WorkoutCost ofDuration(UUID activityId, Instant end, int seconds, String sportType) {
        return new WorkoutCost(activityId, end, of(seconds, typicalIntensity(sportType)), Basis.DURATION);
    }

    /**
     * Dalla durata e dall'intensità di uno sport «Altro» letta dal suo nome (14/11, {@code NamedSports}): 1 un'ora dura,
     * la scala di {@link #typicalIntensity}. Il motocross non pesa come una corsa qualunque.
     */
    public static WorkoutCost ofDuration(UUID activityId, Instant end, int seconds, double hourIntensity) {
        return new WorkoutCost(activityId, end, of(seconds, hourIntensity), Basis.DURATION);
    }

    /**
     * Quello che un allenamento costa con i dati del riepilogo della home: il cardiofrequenzimetro, o la durata. Per chi
     * costruisce il riepilogo senza la lettura dei costi (le prove), e come ultima strada.
     */
    public static WorkoutCost ofSummary(ActivitySummary workout) {
        int seconds = workout.durationSeconds() == null ? 0 : workout.durationSeconds();
        Instant end = workout.startTime() == null ? null : workout.startTime().plusSeconds(seconds);
        return workout.trainingLoad() != null ? ofHeartRate(workout.id(), end, workout.trainingLoad())
                : ofDuration(workout.id(), end, seconds, workout.sportType());
    }

    private static double of(int seconds, double intensity) {
        double hours = Math.min(LONGEST_HOURS, Math.max(0, seconds) / 3600.0);
        return Math.min(MOST_PER_WORKOUT, HARD_HOUR * hours * Math.max(0, intensity));
    }

    /**
     * Quanto è dura un'ora di questo sport quando non si sa altro, 1 un'ora dura. Una camminata non è una corsa, e un
     * Hyrox non è una pedalata tranquilla.
     */
    static double typicalIntensity(String sportType) {
        String sport = sportType == null ? "" : sportType.strip().toLowerCase(Locale.ROOT);
        return switch (sport) {
            case "hyrox", "crossfit", "ocr" -> 1.0;
            case "trail" -> 0.85;
            // «Altro» come la corsa (09/11, Luca: «Sport sconosciuto carica come corsa»), quando il suo nome non è stato
            // letto: con la lettura, WorkoutCosts usa l'intensità letta (14/11).
            case "running", "other" -> 0.75;
            case "strength" -> 0.7;
            case "swimming" -> 0.7;
            case "cycling" -> 0.6;
            case "hiking" -> 0.45;
            case "walking" -> 0.25;
            default -> 0.6;
        };
    }
}
