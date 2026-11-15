package app.myono.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * One line of the athlete's training history, whatever kind of training it was.
 *
 * <p>"Storico allenamenti" listed gym sessions and nothing else. Everything the athlete had run,
 * ridden or swum — every workout imported and every FIT file they uploaded — lived on a
 * different page that was not in the menu. So an athlete who had run four times that week opened
 * their history and saw only the barbell work, and reasonably concluded the runs had not been
 * recorded.
 *
 * <p>They had been. The two kinds of workout are stored in two tables, for good reasons — a gym
 * session is a set-by-set log against a schedule, an imported activity is a stream of samples with
 * a pace — and the page had simply been built over one of them. History is not a table; it is what
 * the athlete did, in the order they did it.
 *
 * <p>So: one row shape covering both, with the fields each kind happens to have and nulls where it
 * has none. Deliberately thin. It carries what a list line shows and where to go for the rest,
 * because the two detail pages stay as they are — a set log and a pace chart are different things
 * to read, and merging those would be merging the wrong thing.
 *
 * @param kind      which of the two this is, and therefore where the link goes
 * @param id        the row's own id in its own table
 * @param when      when the workout started
 * @param label     the schedule's name, or the athlete's title for the activity, or the sport
 * @param sport     the sport for an imported activity or a block workout done here (V154), null for a gym session
 * @param distanceKm  distance where there is one
 * @param durationMin duration where there is one: for an activity its working time ({@code ActivityTime}: the athlete's
 *     own, else the moving time, else the elapsed); for a gym session the elapsed time, pauses included; for a live run
 *     (10/10) the working time of the workout it wrote - the watch's, if one joined -, else the session's moving time
 * @param paceSecondsPerKm the pace, for an activity that has one and for a live run (the workout's, or the session's
 *     within an hour a kilometre, {@code Pace.SLOWEST_S_PER_KM}); null otherwise. Distance, duration and pace come
 *     from one source per row, never column by column (10/10). It is here because the two fields above cannot always
 *     produce it: a gym duration is elapsed while a pace is measured moving, and dividing one by the other gives a
 *     figure that is nowhere on the athlete's screen. The coach's prompt did exactly that and told an athlete they had
 *     raced at 5:11 when they had run 4:49 — see DashboardCommentService.appendThisWeek
 * @param setsDone    sets completed, gym only
 * @param setsTotal   sets planned, gym only
 * @param inProgress  a gym session started and never finished
 * @param personalBest the classic distance this workout is the athlete's fastest at — {@code "5k"},
 *     {@code "10k"}, {@code "half"} or {@code "marathon"} — or null, which is almost every row. Filled
 *     in by the service from one query over the account, not by the query that built the row: it is a
 *     fact about a workout's place among all the others, which no single row can know
 * @param workoutId the workout behind the row, where the records are: the row's own id for an imported activity, the
 *     companion activity for a live run (10/10), null otherwise. A 10 km record run with the phone never had its crown,
 *     because the crown was looked up on the session's id
 * @param calories the calories of the workout, or null (15/11, Luca: «lo storico, sì, fagli mostrare le calorie»): of the
 *     activity for an imported or hand-written row, of the workout the session wrote for a session done here - a gym
 *     session, a block schedule, a live recording. Null without them, and zero is never shown ({@link #showsCalories})
 */
public record HistoryRow(
        Kind kind,
        UUID id,
        Instant when,
        String label,
        String sport,
        Double distanceKm,
        Integer durationMin,
        Double paceSecondsPerKm,
        Integer setsDone,
        Integer setsTotal,
        boolean inProgress,
        String personalBest,
        UUID workoutId,
        Integer calories) {

    /** Without the calories: a row built before the history read them, and the rows of the tests that do not need them. */
    public HistoryRow(Kind kind, UUID id, Instant when, String label, String sport, Double distanceKm,
            Integer durationMin, Double paceSecondsPerKm, Integer setsDone, Integer setsTotal, boolean inProgress,
            String personalBest, UUID workoutId) {
        this(kind, id, when, label, sport, distanceKm, durationMin, paceSecondsPerKm, setsDone, setsTotal, inProgress,
                personalBest, workoutId, null);
    }

    /** A row whose workout is itself, for an imported activity, or none: every row but a live run's. */
    public HistoryRow(Kind kind, UUID id, Instant when, String label, String sport, Double distanceKm,
            Integer durationMin, Double paceSecondsPerKm, Integer setsDone, Integer setsTotal, boolean inProgress,
            String personalBest) {
        this(kind, id, when, label, sport, distanceKm, durationMin, paceSecondsPerKm, setsDone, setsTotal, inProgress,
                personalBest, kind == Kind.ACTIVITY ? id : null);
    }

    /** Where a row came from, which is the only thing the template branches on. */
    public enum Kind {
        /** Logged in the app against a schedule: {@code /sessions/{id}}. */
        GYM,
        /** Imported from a device or a connected account: {@code /activities/{id}}. */
        ACTIVITY
    }

    /**
     * Una seduta di palestra. Una seduta fatta qui con una scheda a blocchi (V154, 09/10) e' una seduta ma non palestra:
     * porta il suo sport, e si legge come una corsa o una nuotata - la sagoma, il «gym» del coach - pur restando una
     * seduta ({@link #isSession}).
     */
    public boolean isGym() {
        return kind == Kind.GYM && sport == null;
    }

    /** Una seduta seguita qui, di palestra o a blocchi: il collegamento al tracker e la X che la cancella. */
    public boolean isSession() {
        return kind == Kind.GYM;
    }

    /** The link for this row, which differs by kind and is the reason {@link #kind} exists. */
    public String href() {
        return (isSession() ? "/sessions/" : "/activities/") + id;
    }

    public boolean isPersonalBest() {
        return personalBest != null;
    }

    /**
     * La disciplina in minuscolo, che è anche il nome del colore con cui l'icona si accende.
     *
     * <p>Il colore è un terzo strato sopra due che ci sono già — la sagoma e la parola accanto —
     * quindi nessuno deve riconoscere una disciplina dal colore: <i>"anche qui devi usare icone in
     * base alla disciplina e devono essere colorate"</i>.
     */
    public String sportSuffix() {
        return isGym() ? "strength"
                : sport == null ? "" : sport.toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * L'icona della riga: la sagoma della disciplina.
     *
     * <p><i>"Fagli mettere queste icone nello storico, al posto di queste."</i> Ogni riga portava
     * lo stesso segno — una linea di battito per tutto ciò che non era palestra — quindi una corsa,
     * una camminata e una nuotata si distinguevano solo leggendo la parola accanto. Le sagome
     * esistono già e sono quelle che l'applicazione usa dove le discipline si scelgono e si
     * pianificano: la scarpa, il bilanciere, le due impronte.
     *
     * <p>Una seduta di palestra non ha una disciplina scritta in riga — {@code sport} è null per
     * costruzione — ed è per questo che il bilanciere si decide dal tipo di riga. Dal campo si
     * decide comunque, perché la palestra arriva anche dall'altra parte: un'attività importata
     * dall'orologio può essere «strength», e deve portare lo stesso bilanciere di una seduta
     * tracciata qui — è la stessa cosa fatta, e due icone direbbero che sono due cose.
     *
     * <p><b>Una per ogni disciplina</b>: <i>"per ogni attività usa l'icona appropriata, non solo
     * quelle 3"</i>. Corsa, bicicletta, nuoto, camminata, trekking e palestra hanno la loro; la
     * bicicletta è stata disegnata per l'occasione, perché era l'unica che mancava.
     *
     * <p>Restano al segno generico <b>TRAINING</b> e <b>OTHER</b>, e non è una mancanza: sono le
     * due voci che non nominano nessuna disciplina — «allenamento» e «altro» — e la linea di
     * battito è esattamente ciò che vogliono dire. Un'icona specifica lì sarebbe una disciplina
     * inventata per riempire un posto.
     */
    public String iconName() {
        if (isGym()) {
            return "sport-strength";
        }
        // La regola sta sulla disciplina: e' un fatto suo, e la leggono anche la carta dell'ultima
        // sessione e la legenda del volume. Due copie restano uguali solo finche' nessuno tocca la
        // prima.
        return app.myono.model.SportType.iconFor(sport);
    }

    /**
     * The same row with its record noted.
     *
     * <p>A copy rather than a setter, because a record has no setters and should not: the row is read
     * by the coach's prompt builders as well as by the page, and a mutable view object shared between
     * them is a bug waiting for a reason.
     */
    public HistoryRow withPersonalBest(String distance) {
        return new HistoryRow(kind, id, when, label, sport, distanceKm, durationMin,
                paceSecondsPerKm, setsDone, setsTotal, inProgress, distance, workoutId, calories);
    }

    /**
     * Se la riga dice le calorie, sotto la sua cifra (15/11): solo con un numero vero, mai «0 kcal», e mai per una seduta
     * ancora aperta, che una cifra non ce l'ha.
     */
    public boolean showsCalories() {
        return !inProgress && calories != null && calories > 0;
    }

    /** "4:49" — minutes and seconds per kilometre, or null when this row has no measured pace. */
    public String describePace() {
        if (paceSecondsPerKm == null || paceSecondsPerKm <= 0) {
            return null;
        }
        int total = (int) Math.round(paceSecondsPerKm);
        return total / 60 + ":" + String.format(java.util.Locale.ROOT, "%02d", total % 60);
    }
}
