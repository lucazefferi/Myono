package app.myono.dto;

import app.myono.model.HyroxStation;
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
        java.util.List<HyroxStation> stations) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public PlannedDay {
        stations = stations == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(stations));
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
