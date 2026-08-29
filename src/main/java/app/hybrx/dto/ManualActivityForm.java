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
 * @param distanceKm whole kilometres, as chosen
 * @param distanceM  the remainder in metres, in steps of one hundred
 */
public record ManualActivityForm(
        String sport, String distanceKm, String distanceM, String durationMin,
        List<String> areas, String description) {
}
