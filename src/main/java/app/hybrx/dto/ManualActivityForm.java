package app.hybrx.dto;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import app.hybrx.model.SorenessArea;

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
 * @param distanceKm whole kilometres, as chosen
 * @param distanceM  the remainder in metres, in steps of one hundred
 * @param areas      the muscle groups ticked, never null: a run sends none, and a null list was a
 *                   {@code contains} on nothing when the refused sheet was drawn again
 */
public record ManualActivityForm(
        String sport, String distanceKm, String distanceM,
        /** Le ore, dove ce ne sono: la durata si batte in tre caselle, ore minuti secondi. */
        String durationH, String durationMin, String durationSec,
        List<String> areas, String description) implements java.io.Serializable {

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
                cut(description, TextLimits.MANUAL_ACTIVITY_DESCRIPTION));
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

    /** Se questa zona era spuntata. */
    public boolean ticked(String area) {
        return areas.contains(area);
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
