package app.hybrx.dto;

import java.util.List;

/**
 * One training session the athlete writes down by hand, because nothing recorded it.
 *
 * <p>A run tracked on a watch arrives by itself; a walk to work, a gym session done without opening
 * the tracker, or a game of padel do not — and until this form existed they were simply missing from
 * the week, from the coach's reading of it and from the energy figure.
 *
 * <p><b>One discipline per entry, by construction.</b> The athlete picks a single sport from a
 * dropdown, so "a run and then some weights" cannot be sent as one thing: it is two entries. That is
 * not a nicety — a single row carrying both would have one duration to split between them, one
 * distance that means nothing to the gym half, and would meet two different weekly targets at once.
 * The reminder on the form says so in words; the shape of the form is what makes it true.
 *
 * <p>Strings rather than typed fields, like {@link PlannedSessionForm}: a decimal typed into a phone
 * arrives as "7,5" or "7.5" depending on the keyboard, and a binding failure on a number is an error
 * page instead of a sentence the athlete can act on. The service parses and answers with a message
 * key.
 *
 * @param sport       RUNNING, WALKING, STRENGTH or OTHER — the four the form offers
 * @param distanceKm  kilometres, for the two distance sports; ignored for the others
 * @param durationMin how long it lasted, in minutes; the one field every discipline needs, because
 *                    it is what the calorie estimate is computed from
 * @param areas       muscle groups worked, for STRENGTH only — the same list the daily check-in uses
 *                    for soreness, so the athlete points at the same body in both places
 * @param description what it was, for OTHER only: "padel", "sci di fondo", "arrampicata"
 */
public record ManualActivityForm(
        String sport,
        String distanceKm,
        String durationMin,
        List<String> areas,
        String description) {
}
