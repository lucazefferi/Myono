package app.myono.dto;

/**
 * One discipline's most recent workout, with everything the card prints about it.
 *
 * <p>The card used to draw a single workout — the newest of all of them — and for an athlete who
 * both lifts and runs that answers half the question. The morning after a gym session, the run their
 * weekly kilometres are judged against was not on the dashboard at all. So the card draws one of
 * these per discipline, and this record is what one block needs: the workout, the two things derived
 * from the athlete's own profile and history, and the tonnage, which only a gym session has.
 *
 * <p>Assembled once per render rather than looked up from the template. A view that asks four
 * services for four figures per block is a view doing the controller's job, and it is how a page ends
 * up issuing a query per tile.
 *
 * @param activity      the workout itself
 * @param zone          which heart-rate zone the average sat in, or null when the athlete has no
 *                      maximum on file and for a session that recorded no heart rate at all
 * @param rating        the coach's grade for it, or the fact that it is worth asking for one
 * @param volumeKg      il volume: quello della mappa dei muscoli quando la carta ne ha una (withMuscles), altrimenti
 *                      ripetizioni per carico, sulle sole serie spuntate. Null
 *                      per un allenamento che non è una seduta di palestra, e zero per una seduta
 *                      fatta a corpo libero — che è un numero da non stampare, vedi hasVolume()
 * @param activeKcal    le calorie attive dell'allenamento: le totali meno il riposo dei suoi minuti
 *                      ({@code RestingMetabolism.activeKcal}), quelle che il monitor del cibo e la home
 *                      contano. Null quando non si possono dire: senza calorie, senza durata, senza peso
 * @param muscles       the muscle map of a gym workout done here, drawn in place of the tonnage (13/12); null when
 *                      nothing in it is placed on a muscle, or it is not a gym workout done here
 * @param heart         the heart-rate line of a workout that is not a gym session (13/12), a tile of its own before
 *                      «Valuta questo allenamento»; null without readings
 * @param fires         the flames the athlete's followers gave it (14/12), shown to the athlete under the row; null when
 *                      there are none or they were not read
 * @param bySport       the silhouette of what its sport works (22/12), for a row with neither of the two above; null when it
 *                      has one of them, or nobody asked
 */
public record LastSessionCard(ActivitySummary activity, Integer zone, WorkoutRating rating,
        Integer volumeKg, Integer activeKcal, MuscleMap muscles, HeartPreview heart, WorkoutFires fires, MuscleMap bySport) {

    /** Without the silhouette of its sport. */
    public LastSessionCard(ActivitySummary activity, Integer zone, WorkoutRating rating, Integer volumeKg,
            Integer activeKcal, MuscleMap muscles, HeartPreview heart, WorkoutFires fires) {
        this(activity, zone, rating, volumeKg, activeKcal, muscles, heart, fires, null);
    }

    /** Without the flames. */
    public LastSessionCard(ActivitySummary activity, Integer zone, WorkoutRating rating, Integer volumeKg,
            Integer activeKcal, MuscleMap muscles, HeartPreview heart) {
        this(activity, zone, rating, volumeKg, activeKcal, muscles, heart, null);
    }

    /** Without the heart-rate line. */
    public LastSessionCard(ActivitySummary activity, Integer zone, WorkoutRating rating, Integer volumeKg,
            Integer activeKcal, MuscleMap muscles) {
        this(activity, zone, rating, volumeKg, activeKcal, muscles, null);
    }

    /** Without the muscle map. */
    public LastSessionCard(ActivitySummary activity, Integer zone, WorkoutRating rating, Integer volumeKg,
            Integer activeKcal) {
        this(activity, zone, rating, volumeKg, activeKcal, null, null);
    }

    /** Senza le attive: per chi costruisce una carta che non le mostra. */
    public LastSessionCard(ActivitySummary activity, Integer zone, WorkoutRating rating, Integer volumeKg) {
        this(activity, zone, rating, volumeKg, null);
    }

    /**
     * The same card with its muscle map, and the map's volume in place of the sum of the written loads (23/12, Luca: «Conta
     * il volume più alto sempre»): the card said 8.149 kg and the page of the same workout 11.539, by two rules.
     */
    public LastSessionCard withMuscles(MuscleMap map) {
        Integer volume = map == null ? volumeKg : Integer.valueOf((int) Math.min(Integer.MAX_VALUE, map.totalKg()));
        return new LastSessionCard(activity, zone, rating, volume, activeKcal, map, heart, fires, bySport);
    }

    /** The same card with its heart-rate line. */
    public LastSessionCard withHeart(HeartPreview line) {
        return new LastSessionCard(activity, zone, rating, volumeKg, activeKcal, muscles, line, fires, bySport);
    }

    /** The same card with the flames its followers gave it. */
    public LastSessionCard withFires(WorkoutFires given) {
        return new LastSessionCard(activity, zone, rating, volumeKg, activeKcal, muscles, heart, given, bySport);
    }

    /** The same card with the silhouette of what its sport works. */
    public LastSessionCard withSport(MuscleMap map) {
        return new LastSessionCard(activity, zone, rating, volumeKg, activeKcal, muscles, heart, fires, map);
    }

    /**
     * The silhouette on the closed row of «Attività recenti» (22/12, Luca: «Attività recenti deve sempre mostrare battito o
     * silouette»): of its exercises, or of its sport when it has no heart line either; null when the row draws the line.
     */
    public MuscleMap rowMuscles() {
        return muscles != null ? muscles : heart == null ? bySport : null;
    }

    /** The heart-rate line on the closed row; null when the row draws the muscles of its exercises, or there is no line. */
    public HeartPreview rowHeart() {
        return muscles == null ? heart : null;
    }

    /** Where the heart-rate line opens (13/12): the workout's page, at its charts. */
    public String heartHref() {
        return detailsHref() + "#charts";
    }

    /**
     * Where the silhouettes open the large map (13/12): the workout's page with the sheet open. Only for a workout done
     * here, the only one with a map.
     */
    public String musclesHref() {
        return detailsHref() + "?mappa#muscoli";
    }

    /**
     * «di cui 232 attive» sotto le calorie totali (Luca, 28/09): la carta dice 353 totali, la home e il
     * monitor 232 bruciate, e niente diceva che sono lo stesso allenamento in due unita'. Solo quando le
     * attive sono meno delle totali: uguali, la riga ripeterebbe il numero sopra.
     */
    public boolean showsActiveKcal() {
        return activeKcal != null && activity.calories() != null && activeKcal < activity.calories();
    }

    /**
     * Dove portano il nome e l'icona dei grafici della riga (dal 27/09; prima «Vedi dettagli attività»):
     * la pagina che lo storico apre per lo stesso allenamento.
     *
     * <p>Una seduta fatta qui ha la sua pagina, {@code /sessions/{id}}, con le serie, le note e
     * l'analisi del coach; la sua riga compagna in {@code activities} ha la durata e nient'altro.
     * La carta portava lì anche la palestra: <i>«mi fa vedere solo un badge "palestra" e modificare la
     * durata, mentre da storico mi fa correttamente vedere tutti gli esercizi fatti»</i> (Luca,
     * 25/09). Un allenamento importato va al dettaglio dell'attività, come nello storico
     * ({@link HistoryRow#href()}).
     */
    public String detailsHref() {
        return activity.inAppSessionId() != null
                ? "/sessions/" + activity.inAppSessionId()
                : "/activities/" + activity.id();
    }

    /**
     * L'icona di questo blocco: la sagoma della disciplina.
     *
     * <p><i>"Anche qui devi usare icone in base alla disciplina e devono essere colorate."</i> La
     * carta disegnava una linea di battito per tutto, come faceva lo storico prima: corsa,
     * camminata e nuotata si distinguevano solo leggendo la parola accanto.
     *
     * <p>La regola sta su {@link app.myono.model.SportType}, la stessa che legge lo storico: due
     * copie restano uguali solo finché nessuno tocca la prima.
     */
    public String iconName() {
        return app.myono.model.SportType.iconFor(activity.sportType());
    }

    /** La disciplina in minuscolo, che è anche il nome del colore con cui l'icona si accende. */
    public String sportSuffix() {
        return activity.sportType() == null ? ""
                : activity.sportType().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Una seduta di palestra, che ha la sua griglia fissa.
     *
     * <p><i>«Il box dell'ultimo allenamento di palestra deve mostrare SEMPRE durata in alto a
     * sinistra, calorie bruciate in alto a destra, tonnellaggio in basso a sinistra e qualità in
     * basso a destra.»</i> Sempre: una seduta a cui manca un valore mostra il riquadro con scritto
     * cosa manca, invece di far scorrere gli altri al suo posto — con la griglia che si ricompone
     * ogni volta, lo stesso angolo diceva una cosa diversa da una seduta all'altra.
     *
     * <p>Dalla disciplina e non dall'essere tracciata qui: una seduta di pesi registrata
     * dall'orologio è palestra anche lei, e prende la stessa griglia con il tonnellaggio che dice di
     * non essere stato registrato.
     */
    public boolean isGym() {
        return app.myono.model.SportType.normalize(activity.sportType())
                == app.myono.model.SportType.STRENGTH;
    }

    /** A workout whose muscles can be drawn when it was done here: the gym, and CrossFit by its blocks (13/12). */
    public boolean liftsMuscles() {
        app.myono.model.SportType sport = app.myono.model.SportType.normalize(activity.sportType());
        return sport == app.myono.model.SportType.STRENGTH || sport == app.myono.model.SportType.CROSSFIT;
    }

    /**
     * Se stampare le calorie: la stima dell'applicazione per una seduta fatta qui, quella
     * dell'orologio per una che arriva da li'. Zero non si stampa — nessuna seduta ne brucia zero, e
     * una stima a zero vuol dire che non si poteva fare.
     */
    public boolean hasCalories() {
        return activity.calories() != null && activity.calories() > 0;
    }

    /**
     * Il nome della riga quando l'ha scritto l'atleta: un «Altro» registrato a mano o dal vivo si chiama come l'ha chiamato
     * lui, letto o no (15/11, Luca: <i>«Il titolo della carta deve sempre dire lo sport inserito dall'utente o il nome
     * inserito dall'utente. Poi, se il coach riesce a capire che sport è, bene, se non riesce a capire deve comunque
     * rimanere il nome inserito dall'utente»</i>). La carta diceva «Altro» per un «Motocross». Null per ogni altro
     * allenamento, e la carta dice lo sport: il titolo di un'attività solo importata l'ha scritto il fornitore. Lo decide la
     * query dall'osservazione dell'atleta, non dalla fonte della riga ({@link ActivitySummary#ownName}): con un orologio
     * arrivato prima la fonte è sua, e il nome deve restare quello scritto.
     */
    public String ownName() {
        String name = activity.ownName();
        return name == null || name.isBlank() ? null : name.strip();
    }

    /**
     * Se un allenamento che non è palestra ha la casella delle calorie (15/11, Luca: <i>«Le attività inserite a mano devono
     * anche mostrare le calorie consumate»</i>): erano salvate e la carta non le diceva. Al posto della zona del battito,
     * quando il battito non c'è - un allenamento scritto a mano o registrato dal vivo non ne ha mai uno -, così la carta
     * di una corsa a mano ha le caselle di una corsa dell'orologio, e quella dell'orologio resta com'era. Senza calorie,
     * o con zero, la casella non c'è: senza peso nel profilo non ci sono.
     */
    public boolean showsCaloriesInsteadOfTheHeart() {
        return !isGym() && hasCalories() && activity.avgHeartRate() == null;
    }

    /**
     * Una seduta tracciata qui senza un chilo sollevato: corpo libero. Il tonnellaggio e' zero perche'
     * non si misura in chili, non perche' la seduta non ci sia stata, e il riquadro lo dice.
     */
    public boolean isBodyweight() {
        return volumeKg != null && volumeKg == 0;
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
     * Se la carta scrive la durata: sempre, quando ce n'e' una.
     *
     * <p>Fino al 13/10 era un'alternativa a distanza e passo («la durata di una corsa e' le due divise»), per tenere la
     * griglia a quattro caselle. Luca, con un trail scritto a mano che diceva solo 6,0 km e 5:38/km: «perché non mostra il
     * tempo totale?». Il tempo si legge, non si ricava: una corsa ha distanza, durata, passo e qualita'; con il battito
     * dell'orologio sono cinque, e la qualita' prende tutta la riga in fondo (app.css, .last-session-block).
     */
    public boolean showsDuration() {
        return activity.durationSeconds() != null && activity.durationSeconds() > 0;
    }

    /**
     * «33:50», o «1:12:05» oltre l'ora: a orologio, come la pagina dell'allenamento (Luca, 13/10: «Perché dice 33min se si
     * sa che il tempo è 33:49?»). Scriveva i soli minuti interi, «33min» e «1h 12min», e la stessa corsa aveva due tempi.
     *
     * <p>Mai zero: un allenamento di 40 secondi e' «0:40», non «0min», che sulla carta si leggeva come un guasto. La
     * casella c'e' solo con una durata ({@link #showsDuration}).
     */
    public String describeDuration() {
        int seconds = Math.max(activity.durationSeconds(), 1);
        int h = seconds / 3600;
        int m = seconds % 3600 / 60;
        int s = seconds % 60;
        return h > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, s)
                : String.format(java.util.Locale.ROOT, "%d:%02d", m, s);
    }
}
