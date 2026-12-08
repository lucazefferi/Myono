package app.myono.dto;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import app.myono.model.SorenessArea;

/**
 * What the "inserisci attività manualmente" box collects.
 *
 * <p>Every field is a string, deliberately. They are parsed by the service, which answers a bad
 * number with the sentence saying what to fix; a bound {@code BigDecimal} would answer a decimal
 * typed on an Italian keyboard with a binding failure, which is an error page.
 *
 * <p>The distance arrives in two parts because it is asked for in two parts: a kilometres column and
 * a hundreds-of-metres column, side by side like the day and the month of a date. Asked for in those
 * words — <i>"menu a tendina scorrevole, con scatti di 100 m, due colonne separate, una km e una
 * metri"</i> — and the reason it is better than one field is that a distance somebody remembers is
 * never more precise than that: nobody typing a run from memory means 7,4832 km.
 *
 * <p>Dal 26/09 viaggia anche nel flash di un invio respinto, perche' il foglio torni con quello che
 * era stato scritto (taglio 5, D1): tornava con «Corsa, 0 km», e chi correggeva solo la durata
 * salvava una corsa da zero chilometri. Il flash sta nella sessione HTTP, e quello che ci sta si puo'
 * serializzare, come {@link PlannedSessionForm}.
 *
 * <p>Dal 14/11 dice anche <b>quando</b>: «Oggi», «Ieri» o «Altro giorno» con il calendario del telefono. Un tester:
 * <i>«ieri sera mi sono allenato e l'ho scritto sta mattina ma non capisco come inserirlo nella giornata di ieri»</i>.
 * Senza ora (Luca: <i>«Oggi ieri altro giorno, senza ora: le ore abbiamo scelto di toglierle»</i>); il giorno lo legge
 * {@link #dayIn}, i limiti li mette il servizio.
 *
 * @param distanceKm whole kilometres, as chosen
 * @param distanceM  the remainder in metres, in steps of one hundred
 * @param areas      the muscle groups, never null: only the coach in the chat sends them since 08/12, when the sheet
 *                   began asking for the card instead
 * @param when       {@link #TODAY}, {@link #YESTERDAY} o {@link #ANOTHER_DAY}; assente vuol dire oggi
 * @param day        il giorno del calendario, {@code 2026-11-12}, letto solo con {@link #ANOTHER_DAY}
 * @param planId     la scheda di palestra fatta, dal foglio (08/12): l'allenamento diventa la sua seduta, con gli esercizi
 *                   e le serie ({@code WorkoutSessionService.recordDone}); che sia dell'atleta lo dice la query
 */
public record ManualActivityForm(
        String sport, String distanceKm, String distanceM,
        /** Le ore, dove ce ne sono: la durata si batte in tre caselle, ore minuti secondi. */
        String durationH, String durationMin, String durationSec,
        List<String> areas, String description, String when, String day, String planId)
        implements java.io.Serializable {

    /** Le tre pastiglie di «Quando», con i valori che mandano. */
    public static final String TODAY = "TODAY";
    public static final String YESTERDAY = "YESTERDAY";
    public static final String ANOTHER_DAY = "OTHER";

    /** Quanto tiene nel flash il giorno del calendario: {@code 2026-11-12}. */
    private static final int A_DATE = 10;

    /**
     * Un allenamento fatto oggi, senza «Quando»: le prove, e una pagina aperta prima del 14/11 che non manda il giorno.
     * Il coach in chat dal 15/11 usa il costruttore intero, con il giorno ({@code CoachGestures.proposeManualWorkout}).
     */
    public ManualActivityForm(String sport, String distanceKm, String distanceM, String durationH,
            String durationMin, String durationSec, List<String> areas, String description) {
        this(sport, distanceKm, distanceM, durationH, durationMin, durationSec, areas, description, null, null);
    }

    /**
     * Senza la scheda: il coach in chat, che scrive una palestra con i gruppi muscolari, e le prove. La scheda la manda solo
     * il foglio (08/12).
     */
    public ManualActivityForm(String sport, String distanceKm, String distanceM, String durationH,
            String durationMin, String durationSec, List<String> areas, String description, String when, String day) {
        this(sport, distanceKm, distanceM, durationH, durationMin, durationSec, areas, description, when, day, null);
    }

    /**
     * Quanto tiene nel flash una casella che non e' la descrizione: piu' di ogni valore che il foglio
     * sa scrivere («STRENGTH», «720» minuti), meno di quello che una richiesta fatta a mano puo' mandare.
     */
    public static final int BOX = 8;

    /** Le zone che il foglio sa spuntare: le sole che il flash di un rifiuto riporta. */
    private static final Set<String> KNOWN_AREAS = Arrays.stream(SorenessArea.values()).map(Enum::name)
            .collect(Collectors.toUnmodifiableSet());

    public ManualActivityForm {
        areas = areas == null ? List.of() : List.copyOf(areas);
    }

    /**
     * Il modulo come torna nel flash di un rifiuto, tagliato alla misura del foglio: le parole a quella
     * del campo, le zone a quelle che il foglio conosce e una volta sola, ogni altra casella a
     * {@link #BOX} caratteri. E' quello che il foglio mostra; il salvataggio dopo lo rilegge il servizio
     * da capo, come ogni volta. Arrivava intero nella sessione:
     * la descrizione e le zone come erano state mandate (verifica del server del taglio 5, B3; la regola
     * di S-201).
     */
    public ManualActivityForm forTheFlash() {
        return new ManualActivityForm(cut(sport, BOX), cut(distanceKm, BOX), cut(distanceM, BOX),
                cut(durationH, BOX), cut(durationMin, BOX), cut(durationSec, BOX),
                areas.stream().filter(KNOWN_AREAS::contains).distinct().toList(),
                cut(description, TextLimits.MANUAL_ACTIVITY_DESCRIPTION), cut(when, BOX), cut(day, A_DATE),
                planOrNull());
    }

    /**
     * Il giorno scelto, rispetto a oggi dell'atleta: oggi senza «Quando», ieri, o il giorno del calendario. Null quando
     * non si legge - «Altro giorno» senza una data, una data scritta male, una pastiglia che il foglio non ha: il servizio
     * lo rifiuta con la frase, invece di scrivere l'allenamento su un giorno che l'atleta non ha detto.
     *
     * @param today oggi, nel fuso dell'atleta
     */
    public java.time.LocalDate dayIn(java.time.LocalDate today) {
        String chosen = strip(when);
        if (chosen == null || chosen.isEmpty() || TODAY.equals(chosen)) {
            return today;
        }
        if (YESTERDAY.equals(chosen)) {
            return today.minusDays(1);
        }
        if (!ANOTHER_DAY.equals(chosen) || day == null) {
            return null;
        }
        try {
            return java.time.LocalDate.parse(day.strip());
        } catch (java.time.format.DateTimeParseException notADate) {
            return null;
        }
    }

    /** Se questa pastiglia di «Quando» era scelta: «Oggi» quando non ne arriva nessuna. */
    public boolean saidWhen(String value) {
        String chosen = strip(when);
        return value.equals(chosen == null || chosen.isEmpty() ? TODAY : chosen);
    }

    private static String cut(String typed, int most) {
        return typed == null || typed.length() <= most ? typed : typed.substring(0, most);
    }

    /**
     * Se sulla rotella dei chilometri era stato scelto questo valore.
     *
     * <p>Qui e non nel template: le voci della rotella sono interi, il modulo arriva con stringhe, e
     * in SpEL {@code 5 == '5'} e' falso - il foglio tornava a 0 km anche con il valore in flash.
     */
    public boolean choseKm(int value) {
        return String.valueOf(value).equals(strip(distanceKm));
    }

    /** Lo stesso per la rotella dei metri. */
    public boolean choseMetres(int value) {
        return String.valueOf(value).equals(strip(distanceM));
    }

    /** La scheda scelta, se è un id; un testo che non lo è vale come nessuna scheda. */
    public java.util.Optional<java.util.UUID> plan() {
        if (planId == null || planId.isBlank()) {
            return java.util.Optional.empty();
        }
        try {
            return java.util.Optional.of(java.util.UUID.fromString(planId.strip()));
        } catch (IllegalArgumentException notAnId) {
            return java.util.Optional.empty();
        }
    }

    /** Se è questa la scheda scelta: il foglio che torna dopo un rifiuto, o dalla scheda appena caricata, la tiene. */
    public boolean chosePlan(java.util.UUID id) {
        return plan().map(id::equals).orElse(false);
    }

    /** Per il flash: l'id com'è, o niente. */
    private String planOrNull() {
        return plan().map(java.util.UUID::toString).orElse(null);
    }

    private static String strip(String typed) {
        return typed == null ? null : typed.strip();
    }

    /**
     * I secondi in tutto: ore, minuti e secondi sommati.
     *
     * <p>Qui e non nel servizio perche' e' la forma del modulo, non una regola: tre caselle sono
     * una durata sola, esattamente come i chilometri e i metri della casella sopra sono una
     * distanza sola. E «illeggibile vuol dire non l'ha detto» vale per tutte e tre: quello che non
     * si legge conta zero, e il totale a zero e' quello che il servizio rifiuta.
     *
     * <p>In secondi dal 29/09: «ho corso 10k in 54:40 ma non ho potuto mettere i 40 e mi sballa il
     * passo reale». Con i soli minuti la corsa diventava 54:00, e il passo 5:24 invece di 5:28.
     */
    public Integer totalSeconds() {
        Integer hours = whole(durationH);
        Integer minutes = whole(durationMin);
        Integer seconds = whole(durationSec);
        if (hours == null && minutes == null && seconds == null) {
            return null;
        }
        return (hours == null ? 0 : hours) * 3600 + (minutes == null ? 0 : minutes) * 60
                + (seconds == null ? 0 : seconds);
    }

    private static Integer whole(String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(typed.strip());
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }
}
