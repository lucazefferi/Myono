package app.myono.dto;

import app.myono.model.HyroxStation;
import app.myono.model.RunSession;
import app.myono.model.SessionKind;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * Una giornata del programma: cosa c'è, e con che numeri.
 *
 * <p>NUMERI E NON UNA FRASE. La tentazione è tenere una stringa già scritta — "6×1000 m @ 4:15 con
 * 90″ di recupero" — ed è la stessa tentazione che in questa applicazione è già costata due volte:
 * una frase è italiano dentro un record, non si traduce, non si confronta con quello che l'atleta ha
 * poi corso, e non si può ricalcolare quando il feedback dice "troppo volume". I campi sono separati,
 * e la frase la compone il bundle con i suoi argomenti.
 *
 * <p>Quasi tutti i campi sono nulli quasi sempre, ed è voluto: una sala pesi ha i minuti e non ha il
 * passo, un lungo ha i chilometri e non ha le ripetizioni. Un record con sette campi opzionali è più
 * onesto di sette record che si somigliano, perché la giornata è una sola cosa e la lista che la
 * contiene deve poterle mettere tutte in fila.
 */
public record PlannedDay(
        LocalDate day,
        SessionKind kind,

        /** Il totale della seduta, riscaldamento e defaticamento compresi. Nullo se non si corre. */
        BigDecimal km,

        /** Quante volte. 6, in "6×1000". */
        Integer reps,

        /** Quanto lunga è una ripetizione, in metri. 1000, in "6×1000". */
        Integer repMetres,

        /** Il bersaglio di passo della ripetizione, in secondi al chilometro. */
        Integer repPaceSecPerKm,

        /** Il recupero fra una e l'altra, in secondi. */
        Integer recoverySec,

        /** Per la sala pesi e i circuiti, dove il chilometraggio non vuol dire niente. */
        Integer minutes,

        /**
         * Le stazioni, per la corsa compromessa: una dopo ogni frazione, nell'ordine di gara.
         *
         * <p>Vuota per ogni altra seduta. Dentro la giornata e non in una nota accanto perché è la
         * frazione ad averle attaccate: <i>"stazioni associate alla frazione di corsa"</i> — sei
         * ripetute da mille metri sono un allenamento di corsa, sei ripetute ognuna seguita dalla
         * sua stazione sono un allenamento di Hyrox, e la differenza sta tutta qui.
         */
        java.util.List<HyroxStation> stations,

        /** Which running session the day is, in a marathon or half block (20/12); null elsewhere. */
        RunSession session,

        /** The last metres of a long run with a fast finish ({@link RunSession#LONG_FINISH}); null otherwise. */
        Integer finishMetres,

        /** The pace of those last metres, in seconds per kilometre. */
        Integer finishPaceSecPerKm) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public PlannedDay {
        stations = stations == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(stations));
    }

    /** A day without a named running session: Hyrox, the gym, rest, the race. */
    public PlannedDay(LocalDate day, SessionKind kind, BigDecimal km, Integer reps, Integer repMetres,
            Integer repPaceSecPerKm, Integer recoverySec, Integer minutes, java.util.List<HyroxStation> stations) {
        this(day, kind, km, reps, repMetres, repPaceSecPerKm, recoverySec, minutes, stations, null, null, null);
    }

    public static PlannedDay rest(LocalDate day) {
        return new PlannedDay(day, SessionKind.REST, null, null, null, null, null, null,
                java.util.List.of());
    }

    public static PlannedDay run(LocalDate day, SessionKind kind, BigDecimal km,
            Integer paceSecPerKm) {
        return new PlannedDay(day, kind, km, null, null, paceSecPerKm, null, null,
                java.util.List.of());
    }

    public static PlannedDay intervals(LocalDate day, SessionKind kind, BigDecimal km, int reps,
            int repMetres, int repPaceSecPerKm, int recoverySec) {
        return new PlannedDay(day, kind, km, reps, repMetres, repPaceSecPerKm, recoverySec, null,
                java.util.List.of());
    }

    /** A named easy, medium or long run: km at one pace; {@code strides} short strides after it, or none. */
    public static PlannedDay run(LocalDate day, SessionKind kind, RunSession session, BigDecimal km,
            int paceSecPerKm, Integer strides) {
        return new PlannedDay(day, kind, km, strides, null, paceSecPerKm, null, null, java.util.List.of(), session,
                null, null);
    }

    /** A named quality session: reps of {@code repMetres} at a pace, with a recovery. */
    public static PlannedDay intervals(LocalDate day, RunSession session, BigDecimal km, int reps, int repMetres,
            int repPaceSecPerKm, int recoverySec) {
        return new PlannedDay(day, SessionKind.QUALITY, km, reps, repMetres, repPaceSecPerKm, recoverySec, null,
                java.util.List.of(), session, null, null);
    }

    /** The long run with its last {@code finishMetres} at {@code finishPace}. */
    public static PlannedDay longWithFinish(LocalDate day, BigDecimal km, int paceSecPerKm, int finishMetres,
            int finishPaceSecPerKm) {
        return new PlannedDay(day, SessionKind.LONG_RUN, km, null, null, paceSecPerKm, null, null, java.util.List.of(),
                RunSession.LONG_FINISH, finishMetres, finishPaceSecPerKm);
    }

    /** The same session on another day. */
    public PlannedDay on(LocalDate other) {
        return new PlannedDay(other, kind, km, reps, repMetres, repPaceSecPerKm, recoverySec, minutes, stations, session,
                finishMetres, finishPaceSecPerKm);
    }

    /** Le stesse ripetute, ognuna con la sua stazione dietro: la corsa compromessa di Hyrox. */
    public static PlannedDay compromised(LocalDate day, BigDecimal km, int reps, int repMetres,
            int repPaceSecPerKm, int recoverySec, java.util.List<HyroxStation> stations) {
        return new PlannedDay(day, SessionKind.COMPROMISED, km, reps, repMetres, repPaceSecPerKm,
                recoverySec, null, java.util.List.copyOf(stations));
    }

    public static PlannedDay gym(LocalDate day, SessionKind kind, int minutes) {
        return new PlannedDay(day, kind, null, null, null, null, null, minutes,
                java.util.List.of());
    }

    public boolean hasStations() {
        return stations != null && !stations.isEmpty();
    }

    public DayOfWeek weekday() {
        return day.getDayOfWeek();
    }

    public boolean isRest() {
        return kind.isRest();
    }

    public boolean hasIntervals() {
        return reps != null && repMetres != null;
    }

    public boolean hasKm() {
        return km != null;
    }

    public boolean hasMinutes() {
        return minutes != null;
    }

    /** Whether the day is a named running session of a marathon or half block. */
    public boolean hasSession() {
        return session != null;
    }

    /** The key of the session's name in the bundle, {@code programme.session.threshold}, or null. */
    public String sessionKey() {
        return session == null ? null : "programme.session." + session.messageSuffix();
    }

    /**
     * Which numbers the programme page shows for the day, as the suffix of a {@code programme.detail.*} key: {@code
     * threshold}, {@code fartlek}, {@code hills}, {@code reps}, {@code strides}, {@code finish} or {@code km}; null for
     * a day without a run.
     */
    public String detail() {
        if (hasIntervals()) {
            return session == RunSession.THRESHOLD ? "threshold"
                    : session == RunSession.FARTLEK ? "fartlek"
                    : session == RunSession.HILLS ? "hills" : "reps";
        }
        if (session == RunSession.STRIDES && reps != null) {
            return "strides";
        }
        if (session == RunSession.LONG_FINISH && finishMetres != null) {
            return "finish";
        }
        return hasKm() ? "km" : null;
    }

    /** How long one threshold rep lasts, in whole minutes, from its metres and pace. */
    public Integer repMinutes() {
        return repMetres == null || repPaceSecPerKm == null ? null
                : (int) Math.round(repMetres * (double) repPaceSecPerKm / 60_000);
    }

    /** The fast finish of a long run in kilometres, {@code 6}, or null. */
    public Integer finishKm() {
        return finishMetres == null ? null : finishMetres / 1000;
    }

    /** The pace of the fast finish, written like {@link #pace()}. */
    public String finishPace() {
        return finishPaceSecPerKm == null ? null : mmss(finishPaceSecPerKm);
    }

    /**
     * Il passo scritto come lo legge un corridore: {@code 4:15}, non {@code 255}.
     *
     * <p>In Java e non nel template. È una formattazione di un numero, non una parola: si scrive
     * identica in italiano e in inglese, e farla al modello o alla pagina vorrebbe dire due posti in
     * cui può uscire {@code 4:5} invece di {@code 4:05}.
     */
    public String pace() {
        return repPaceSecPerKm == null ? null : mmss(repPaceSecPerKm);
    }

    /**
     * Il giorno come lo legge chi guarda un programma: {@code lun 14}.
     *
     * <p>In Java e non nel template, come ogni altra data qui dentro: i nomi dei giorni vengono dal
     * locale del JDK, che li sa in tutte e due le lingue, e la pagina non deve conoscere nessun
     * formato. Vedi {@code WeekAtAGlance.dayName}, che fa la stessa cosa per la striscia in home.
     */
    public String label(java.util.Locale locale) {
        return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, locale)
                + " " + day.getDayOfMonth();
    }

    public static String mmss(int seconds) {
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }
}
