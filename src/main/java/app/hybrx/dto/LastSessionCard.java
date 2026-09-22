package app.hybrx.dto;

/**
 * One discipline's most recent workout, with everything the card prints about it.
 *
 * <p>The card used to draw a single workout — the newest of all of them — and for an athlete who
 * both lifts and runs that answers half the question. The morning after a gym session, the run their
 * weekly kilometres are judged against was not on the dashboard at all. So the card draws one of
 * these per discipline, and this record is what one block needs: the workout, the two things derived
 * from the athlete's own profile and history, and the sets, which only a gym session has.
 *
 * <p>Assembled once per render rather than looked up from the template. A view that asks four
 * services for four figures per block is a view doing the controller's job, and it is how a page ends
 * up issuing a query per tile.
 *
 * @param activity      the workout itself
 * @param zone          which heart-rate zone the average sat in, or null when the athlete has no
 *                      maximum on file and for a session that recorded no heart rate at all
 * @param rating        the coach's grade for it, or the fact that it is worth asking for one
 * @param completedSets how many sets were ticked off, for a workout tracked in the application;
 *                      null for anything that arrived from a watch, which has no sets to count
 * @param volumeKg      il tonnellaggio: ripetizioni per carico, sulle sole serie spuntate. Null
 *                      per un allenamento che non è una seduta di palestra, e zero per una seduta
 *                      fatta a corpo libero — che è un numero da non stampare, vedi hasVolume()
 */
public record LastSessionCard(ActivitySummary activity, Integer zone, WorkoutRating rating,
        Integer completedSets, Integer volumeKg) {

    /**
     * L'icona di questo blocco: la sagoma della disciplina.
     *
     * <p><i>"Anche qui devi usare icone in base alla disciplina e devono essere colorate."</i> La
     * carta disegnava una linea di battito per tutto, come faceva lo storico prima: corsa,
     * camminata e nuotata si distinguevano solo leggendo la parola accanto.
     *
     * <p>La regola sta su {@link app.hybrx.model.SportType}, la stessa che legge lo storico: due
     * copie restano uguali solo finché nessuno tocca la prima.
     */
    public String iconName() {
        return app.hybrx.model.SportType.iconFor(activity.sportType());
    }

    /** La disciplina in minuscolo, che è anche il nome del colore con cui l'icona si accende. */
    public String sportSuffix() {
        return activity.sportType() == null ? ""
                : activity.sportType().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Whether to print the sets figure.
     *
     * <p>A gym session with nothing ticked off is a session that was started and abandoned, and "0
     * serie" on the dashboard is worse than the tile not being there: the card's rule everywhere else
     * is that a figure with no reading behind it is left out rather than shown as a zero.
     */
    public boolean hasSets() {
        return completedSets != null && completedSets > 0;
    }

    /**
     * Se stampare il tonnellaggio, che prende il posto della zona di battito.
     *
     * <p><i>«I palestrati se ne fregano della FC media, tanto è sempre bassa»</i> — ed è vero: un'ora
     * di bilanciere sta quasi sempre in zona 1, quindi quel riquadro diceva la stessa cosa su ogni
     * seduta di palestra. Il tonnellaggio distingue una seduta pesante da una leggera, che è
     * esattamente la domanda che quel riquadro non rispondeva.
     *
     * <p>Zero non si stampa: una seduta a corpo libero ha un tonnellaggio di zero perché non si
     * misura in chili, non perché non sia stata fatta. È la stessa regola delle serie a zero e del
     * passo che manca — un riquadro senza una lettura dietro si lascia fuori invece di scriverlo a
     * zero.
     */
    public boolean hasVolume() {
        return volumeKg != null && volumeKg > 0;
    }

    /**
     * Whether to print the duration instead of distance and pace.
     *
     * <p>The two are alternatives, not additions, and that is what keeps the grid at four tiles for
     * every kind of workout. A run says how far and how fast, and its duration is the two divided; a
     * session in the weights room has no distance at all, and how long it took is the only thing left
     * that says how much of it there was.
     */
    public boolean showsDuration() {
        return activity.durationSeconds() != null && activity.durationSeconds() > 0
                && (activity.distanceMeters() == null || activity.distanceMeters() <= 0);
    }

    /**
     * "1h 12min", or "48min" under the hour. Minutes alone read badly past ninety of them.
     *
     * <p>Never "0min". A workout that was started and finished lasted some time, and a zero on the
     * card reads as a fault rather than as a short session — the same rule the calorie estimate
     * follows, and the one that keeps the sets tile away when nothing was ticked off.
     */
    public String describeDuration() {
        int minutes = Math.max(activity.durationSeconds() / 60, 1);
        if (minutes < 60) {
            return minutes + "min";
        }
        return minutes / 60 + "h " + minutes % 60 + "min";
    }
}
