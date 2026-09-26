package app.hybrx.dto;

import java.util.List;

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
        /** Le ore, dove ce ne sono: la durata si batte in due caselle come la distanza. */
        String durationH, String durationMin,
        List<String> areas, String description) implements java.io.Serializable {

    public ManualActivityForm {
        areas = areas == null ? List.of() : List.copyOf(areas);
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
     * I minuti in tutto: ore per sessanta piu' i minuti.
     *
     * <p>Qui e non nel servizio perche' e' la forma del modulo, non una regola: due caselle sono
     * una durata sola, esattamente come i chilometri e i metri della casella sopra sono una
     * distanza sola. E «illeggibile vuol dire non l'ha detto» vale per tutte e due: quello che non
     * si legge conta zero, e il totale a zero e' quello che il servizio rifiuta.
     */
    public Integer totalMinutes() {
        Integer hours = whole(durationH);
        Integer minutes = whole(durationMin);
        if (hours == null && minutes == null) {
            return null;
        }
        return (hours == null ? 0 : hours) * 60 + (minutes == null ? 0 : minutes);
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
