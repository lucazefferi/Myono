package app.hybrx.dto;

/**
 * What the athlete typed into the "plan a session" form, before any of it has been believed.
 *
 * <p>Every field is a string, deliberately. A form where four of the seven inputs are optional
 * sends empty strings for the ones left alone, and binding those straight onto a
 * {@code LocalDate}/{@code Short}/{@code BigDecimal} turns "I did not set a time" into a binding
 * failure and a 400 page. Parsing them in the service instead means every bad value has an answer
 * the athlete can read, in their own language, above the form they were filling in.
 *
 * <p>Which is also why nothing here is validated with annotations: the rules are not "is this a
 * number" but "is this a day a human could plausibly train on", and those belong beside the ones
 * about kilometres and minutes, in one method that can say which of them failed.
 *
 * <p><b>Ogni disciplina chiede le sue cose</b> (Luca, 05/10): i chilometri le discipline a distanza, la scheda la
 * palestra, le stazioni Hyrox, la durata tutte ({@link app.hybrx.model.SportType#asksDistance}). Il modulo manda quello
 * che la disciplina chiede, e il server butta quello che non le appartiene.
 *
 * <p>Dal 26/09 viaggia anche nel flash di un invio respinto, perche' il foglio «Nuova seduta» e la
 * piega «Modifica» tornino con quello che era stato scritto: il flash sta nella sessione HTTP, e
 * quello che ci sta si puo' serializzare.
 */
public record PlannedSessionForm(
        String day, String time, String sport, String distanceKm, String durationMin,
        String planId, String note, String stations, String sportName) implements java.io.Serializable {

    /** Senza il nome di uno sport che l'app non ha (08/11): la forma di prima. */
    public PlannedSessionForm(String day, String time, String sport, String distanceKm, String durationMin,
            String planId, String note, String stations) {
        this(day, time, sport, distanceKm, durationMin, planId, note, stations, null);
    }

    /** Senza le stazioni, che chiede solo una seduta di Hyrox (05/10): la forma di prima, che ogni altro chiamante usa. */
    public PlannedSessionForm(String day, String time, String sport, String distanceKm, String durationMin,
            String planId, String note) {
        this(day, time, sport, distanceKm, durationMin, planId, note, null);
    }
}
