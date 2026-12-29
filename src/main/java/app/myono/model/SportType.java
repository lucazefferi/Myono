package app.myono.model;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The one vocabulary of sports the application stores and translates.
 *
 * <p>Several importers feed the same column with names from different worlds. The Garmin SDK
 * spells them {@code RUNNING}, {@code E_BIKING}, {@code FITNESS_EQUIPMENT} and about ninety more;
 * other apps spell them {@code Run}, {@code TrailRun}, {@code WeightTraining}, {@code VirtualRide}.
 * Both used to be written to the database verbatim, and the templates build a message key from
 * whatever is there — so anything outside the seven translated keys rendered literally as
 * {@code ??sport.weighttraining_it??} on the athlete's screen.
 *
 * <p>An import made that visible, but the flaw was older: a rowing session from a Garmin watch would
 * have done the same. Normalising at both boundaries fixes the cause rather than the symptom, and
 * it matters beyond labels — the activity filter is built from the distinct values actually stored,
 * so two vocabularies would offer "Run" and "Running" as separate choices for the same thing.
 *
 * <p>An enum, not a string, so {@code SportTypeTest} can walk every value and fail the build if one
 * ever lacks a translation. That guarantee is worth more than a fallback that would quietly print
 * "Other" and let the gap live on unnoticed.
 */
public enum SportType {

    RUNNING,
    CYCLING,
    SWIMMING,
    WALKING,
    HIKING,
    /**
     * Il trail running, disciplina a sé dal 03/10 (Luca, con due foto di corsa in montagna: <i>«SOLO per trail
     * running»</i>). Prima stava dentro {@link #HIKING}, «Trail e trekking»: una corsa in montagna e una camminata
     * con lo zaino erano la stessa disciplina, con le stesse foto.
     */
    TRAIL,
    /** Weights, and the gym work that goes with them. */
    STRENGTH,
    /**
     * Hyrox, le gare a ostacoli e il CrossFit: discipline vere dal 03/10 (Luca: <i>«rendile tutte discipline»</i>).
     * Prima erano solo obiettivi, perché quasi nessun orologio registra un Hyrox: l'import le produce solo per nome
     * esatto ({@link #normalize}: «Crossfit»), le scrive l'atleta - dichiarate, pianificate, segnate a mano, una
     * gara, una scheda eseguita - e un dispositivo le chiama con i nomi di {@link #recordedAs}.
     */
    HYROX,
    OCR,
    CROSSFIT,
    /** Structured training that is none of the above: classes, machines, generic workouts. */
    TRAINING,
    OTHER;

    /**
     * Le discipline che hanno una sagoma disegnata in {@code icons.html}.
     *
     * <p>Un elenco a mano e non una lettura del foglio: il foglio è un template, e interrogarlo da
     * un enum vorrebbe dire farne una dipendenza. {@code SportIconsExistTest} rende innocua la
     * copia — chi disegna una sagoma e non la nomina qui lascia una parola dove poteva esserci un
     * disegno, chi la nomina e non la disegna rimette il buco, e nessuna delle due cose si vede
     * senza aprire la pagina con quella disciplina dichiarata.
     *
     * <p><b>Sta qui e non in una delle due schermate che la leggono</b>: avere una sagoma è un
     * fatto della disciplina, e due elenchi della stessa cosa — uno sulla legenda del volume, uno
     * sullo storico — restano uguali solo finché nessuno tocca il primo.
     */
    private static final java.util.Set<String> CON_SAGOMA = java.util.Set.of(
            "running", "cycling", "swimming", "walking", "hiking", "trail", "strength", "hyrox", "ocr", "crossfit",
            "other");

    /**
     * Se questa disciplina ha una sagoma sua, dato il suffisso già in minuscolo.
     *
     * <p>Un insieme e non una lista: {@code List.of(...).contains(null)} lancia invece di
     * rispondere «no», ed è una trappola già scritta in {@code CLAUDE.md}.
     */
    public static boolean hasSilhouette(String sportSuffix) {
        return sportSuffix != null && CON_SAGOMA.contains(sportSuffix);
    }

    /**
     * Il nome dell'icona per una disciplina, o il segno generico dove una sagoma non c'è.
     *
     * <p>Sta qui perché lo leggono tre schermate — lo storico, la carta dell'ultima sessione e il
     * riepilogo di giornata — e tre copie della stessa riga restano uguali solo finché nessuno
     * tocca la prima.
     */
    public static String iconFor(String sportSuffix) {
        String suffix = sportSuffix == null ? null : sportSuffix.toLowerCase(Locale.ROOT);
        return hasSilhouette(suffix) ? "sport-" + suffix : "session";
    }

    /**
     * The icon of a session, with the initial of a sport the athlete wrote (12/12, Luca: «icona della disciplina nel piano
     * prende l'iniziale della disciplina»): {@code letter-C} for «Calcio», drawn as the letter in a circle by the icon set.
     */
    public static String iconFor(String sportSuffix, String writtenName) {
        if ("other".equalsIgnoreCase(sportSuffix) && writtenName != null && !writtenName.isBlank()) {
            String first = new String(Character.toChars(writtenName.strip().codePointAt(0)));
            return "letter-" + first.toUpperCase(Locale.ROOT);
        }
        return iconFor(sportSuffix);
    }

    /** The value written to {@code activities.sport_type}, and the suffix of its message key. */
    public String id() {
        return name();
    }

    /**
     * The sports an athlete can say they train.
     *
     * <p>{@link #OTHER} is missing on purpose: it is where unrecognised imports land, not something
     * anybody sets out to do on a Tuesday. It still names activities perfectly well — it is only
     * unfit as a *choice*.
     */
    public static List<SportType> selectable() {
        return Arrays.stream(values()).filter(sport -> sport != OTHER).toList();
    }

    /**
     * The sports an athlete can say they train, on the goals page.
     *
     * <p>Running, the gym, walking, trail, swimming, and since 03/10 Hyrox, OCR and CrossFit (they were goals
     * before, see {@link #HYROX}). It was four for a while: cycling, swimming
     * and "other training" were cut because nothing downstream could do anything useful with them —
     * asked for in those words, <i>"metti solo (corsa palestra camminata trekking…)"</i>.
     *
     * <p><b>Il nuoto e' tornato, e su richiesta:</b> <i>"questa per il nuoto (aggiungilo alla
     * selezione discipline e obiettivi)"</i>, con l'icona. La ragione per cui era uscito non era che
     * nessuno lo nuota: era che l'applicazione non sapeva farci niente. Resta vero per meta' — non
     * c'e' una scheda da scrivere per una vasca — ma la meta' che conta e' cambiata: le sedute a
     * settimana si contano per qualsiasi disciplina, quindi un nuotatore che dichiara due vasche a
     * settimana adesso le vede nella percentuale e nella striscia come chiunque altro. La bicicletta
     * resta fuori: nessuno l'ha chiesta, e un elenco cresce meglio una riga alla volta.
     *
     * <p>{@link #selectable()} is still the wider list and still means what it says: it is what an
     * activity can BE once imported, and a ride from a watch is a ride whether or not anybody
     * declared cycling. Only the declaring is narrowed.
     *
     * <p><b>Dal 12/12 il nuoto è di nuovo fuori, e la bici resta fuori</b> (Luca: <i>«Nuoto bici escono dall'app, d'ora in poi
     * solo palestra corsa camminata trekking trail running CrossFit Hyrox calisthenics OCR»</i>). Uscono dalle scelte - le
     * discipline, le sedute, le schede - non dallo storico: una nuotata o un giro in bici importati restano quello che sono
     * ({@link #selectable()}), e una seduta o una scheda di nuoto già salvata si legge, si sposta e si cancella.
     *
     * <p>Fino al 03/10 il trail era {@link #HIKING}; ora è {@link #TRAIL}, e HIKING è il trekking. Prima: trail was stored as
     * HIKING, which is what a watch calls it — the label on the page
     * says "trail running (trekking)" because that is what an athlete calls it.
     */
    public static List<SportType> declarable() {
        return List.of(RUNNING, TRAIL, STRENGTH, WALKING, HIKING, HYROX, OCR, CROSSFIT);
    }

    /**
     * The order two disciplines are read in when they land on the same day.
     *
     * <p>The week strip drew them in whatever order the sessions happened to be written: Monday came
     * out gym then walk, Wednesday walk then gym, and the same two icons swapped places from one
     * column to the next. Reported with the columns circled - <i>"crea coerenza visiva, metti sempre
     * in alto logo attrezzo e sotto logo camminata, non invertirle"</i> - and it is the right
     * complaint: a strip is read across, and a symbol that moves between columns has to be found
     * again in each one.
     *
     * <p>{@link #declarable()} is the order, rather than a second one invented here. It is already
     * the order the goals page lists the disciplines in, and it already puts the gym above the walk;
     * a separate ordering for the strip would be a second answer to the same question, free to
     * disagree with the first.
     *
     * <p>Takes the lowercase name - the form the strip carries, since its rows are message suffixes
     * rather than enum constants - and sends anything outside the declarable four to the end,
     * where a stable sort leaves them in the order they arrived.
     */
    public static int readingOrder(String suffix) {
        List<SportType> order = declarable();
        for (int at = 0; at < order.size(); at++) {
            if (order.get(at).name().toLowerCase(Locale.ROOT).equals(suffix)) {
                return at;
            }
        }
        return order.size();
    }

    /**
     * Whether a weekly distance is worth asking for alongside the sessions.
     *
     * <p>Running and trail, and nothing else: "km totale settimanale nel caso di corsa o trail
     * running". Not the same question as {@link #isDistanceBased()}, which asks whether a distance
     * MEANS anything for this sport — it does for a walk, and the dashboard is right to compare one.
     * This asks whether somebody sets themselves a weekly total, and nobody plans their week around
     * how far they will walk.
     */
    public boolean declaresWeeklyKm() {
        return this == RUNNING || this == HIKING || this == TRAIL;
    }

    /**
     * A run, on the road or on the trail: the same legs. A plan has one long run and one round of hard ones between the two, and
     * the rules on fresh legs, on the kilometres of a week and on a run skipped are about both (29/12).
     */
    public boolean isRun() {
        return this == RUNNING || this == TRAIL;
    }

    /**
     * Whether a device stores this sport's cadence per leg: 88 for a runner at 176 steps a minute.
     *
     * <p>A Garmin FIT file does, for anything on foot; a bike's cadence is the crank's
     * and a swim's is the strokes, already what they appear to be. The phone reads steps for both
     * feet and is halved on the way in, so every stored cadence means the same thing. One list, read
     * by the import and by everything that shows the number ({@code Cadence}).
     */
    public boolean cadencePerLeg() {
        return this == RUNNING || this == WALKING || this == HIKING || this == TRAIL;
    }

    /**
     * The sports a session can be written down as: the same as what an athlete can say they train.
     *
     * <p>Dal 03/10 tutte le dichiarabili (Luca: <i>«rendile tutte discipline»</i>, dopo un controllo che
     * mostrava tre elenchi diversi fra obiettivi, agenda e allenamento a mano). Prima erano tre - corsa,
     * camminata, palestra, <i>«permettere di inserire solo allenamento di corsa camminata e palestra»</i> -
     * con la ragione che una seduta di nuoto pianificata era una riga che niente chiudeva. Oggi la chiude
     * una nuotata importata o segnata a mano, e Hyrox, OCR e CrossFit li chiude anche la palestra
     * ({@link #closes()}).
     *
     * <p>It bounds the form and the value it accepts, not what is already stored: a session planned
     * as a ride before this list existed still renders, still moves and still deletes. Nor does it
     * bound the coach, whose proposals are held to the athlete's declared disciplines instead —
     * a different question with a different right answer.
     */
    public static List<SportType> plannable() {
        return declarable();
    }

    /**
     * The planned disciplines a workout of this one closes, the exact one first.
     *
     * <p>The same discipline, and one more: a <b>strength workout also closes a TRAINING session</b>,
     * which is what a programme's METCON is written as. Scan S-073: the in-app tracker always records
     * STRENGTH, and so does a watch set to «Strength» or «CrossFit»; the METCON waited for a TRAINING
     * workout that those never send, and every week it read as skipped. A watch set to «HIIT» or
     * «Cross training» sends TRAINING and closed it already - so writing the METCON as STRENGTH would
     * have traded one broken case for the other.
     *
     * <p>One direction only. A generic workout does not close a planned strength session: an hour of
     * HIIT is not the squat day, and a plan the athlete lifts from should not read as done.
     *
     * <p><b>Palestra, Hyrox, OCR e CrossFit si chiudono a vicenda</b> (03/10), e chiudono tutte il METCON. Il
     * tracker dell'app registra STRENGTH: senza, una seduta di Hyrox fatta col tracker resterebbe saltata ogni
     * settimana. E un orologio impostato su «CrossFit» ora registra CROSSFIT ({@link #normalize}), che deve
     * continuare a chiudere la palestra e il METCON come faceva quando arrivava come STRENGTH. Proposta approvata da
     * Luca il 03/10.
     *
     * <p><b>Corsa e trail si chiudono a vicenda, camminata e trekking anche</b> (13/10, Luca: <i>«io oggi ho in programma
     * la corsa, ma faccio trail running e deve comunque considerarla come eseguita nel programma. Stesso discorso per
     * trekking e camminata normale»</i>). Solo per il programma: restano due sport per tutto il resto - i record, le
     * gare, come li chiama un dispositivo ({@link #recordedAs}, decisione del 09/10).
     */
    public List<SportType> closes() {
        if (twin() != null) {
            return List.of(this, twin());
        }
        if (!GYM_FAMILY.contains(this)) {
            return List.of(this);
        }
        List<SportType> closes = new java.util.ArrayList<>(List.of(this));
        for (SportType other : List.of(STRENGTH, TRAINING, HYROX, OCR, CROSSFIT)) {
            if (other != this) {
                closes.add(other);
            }
        }
        return List.copyOf(closes);
    }

    /**
     * Lo sport che vale questo, per il programma (13/10, Luca: «un allenamento di trail running sia
     * equiparato a un allenamento di corsa [...] stesso discorso per trekking e camminata normale»): la corsa e il trail,
     * la camminata e il trekking. Null per gli altri. Lo legge {@link #closes()}, e fino al 02/12 il paragone della
     * qualità, che non c'è più; i record, le gare e i dispositivi li tengono due ({@link #recordedAs}).
     */
    public SportType twin() {
        return switch (this) {
            case RUNNING -> TRAIL;
            case TRAIL -> RUNNING;
            case WALKING -> HIKING;
            case HIKING -> WALKING;
            default -> null;
        };
    }

    /** La palestra e le tre discipline a stazioni, che si chiudono a vicenda ({@link #closes()}). */
    private static final java.util.Set<SportType> GYM_FAMILY = java.util.EnumSet.of(STRENGTH, HYROX, OCR, CROSSFIT);

    /**
     * I nomi con cui un dispositivo registra la palestra e le discipline a stazioni: le quattro, e i due generici. Lo stesso
     * HIIT arriva come palestra dal telefono, come allenamento da altre app e come «altro» dal {@code .FIT} Garmin; nessun
     * telefono conosce Hyrox, OCR o CrossFit.
     */
    private static final java.util.Set<SportType> GYM_NAMES =
            java.util.EnumSet.of(STRENGTH, HYROX, OCR, CROSSFIT, TRAINING, OTHER);

    /**
     * Se un dispositivo puo' chiamare {@code device} un allenamento di questa disciplina.
     *
     * <p>Un fatto della disciplina, letto da due posti: la gara e la sua corsa ({@code RaceRuns}), e una seduta fatta con
     * «Esegui» e l'orologio che l'ha registrata ({@code DuplicateWorkoutMerge}, 10/10). Luca, sul CrossFit: <i>«abbiamo gia'
     * crossfit quindi deve collegarsi con quello»</i> - e il telefono lo manda come palestra. Le fonti, nella decisione del
     * 10/10: un Hyrox amatoriale sono 86 minuti di cui 51 di corsa, e chi lo registra lo registra spesso come corsa; un OCR
     * e' un trail con gli ostacoli; una lezione di CrossFit e' forza, abilita' e un WOD.
     *
     * <p>Senza {@code default}: una disciplina nuova non compila finche' non dice come la chiama un dispositivo. Le altre
     * hanno un nome solo: la corsa e il trail restano due discipline (decisione del 09/10). <b>Tranne il trail per un
     * telefono</b> (26/10): Apple Salute e Health Connect non hanno un trail, e un trail registrato dal telefono o
     * dall'orologio arriva come corsa. Luca, con il trail dal vivo e la «Corsa» di Salute tutti e due sulla Home: <i>«Non
     * li unisce, forse perché salute lo importa come corsa anziché come trail running?»</i>.
     */
    public boolean recordedAs(SportType device) {
        if (device == this) {
            return true;
        }
        return switch (this) {
            case STRENGTH, CROSSFIT -> GYM_NAMES.contains(device);
            case HYROX -> GYM_NAMES.contains(device) || device == RUNNING;
            case OCR -> GYM_NAMES.contains(device) || device == RUNNING || device == TRAIL;
            case TRAIL -> device == RUNNING;
            case RUNNING, CYCLING, SWIMMING, WALKING, HIKING, TRAINING, OTHER -> false;
        };
    }

    /**
     * Se i metri e il passo che un dispositivo ha registrato come {@code device} sono quelli di una seduta di questa
     * disciplina: lo stesso sport, e l'OCR con una corsa o un trail (10/10, Luca: «metri dall'orologio per l'OCR»), che si
     * corre all'aperto e il GPS segue. Un Hyrox registrato come corsa no: al chiuso il GPS non sa dove sei, e i metri
     * giusti sono quelli delle ripetute spuntate. E il trail con una corsa (26/10): e' il nome che il telefono gli da'.
     * Lo legge {@code DuplicateWorkoutMerge.schedaDecides}.
     */
    public boolean takesTheDistanceOf(SportType device) {
        return device == this || (this == OCR && (device == RUNNING || device == TRAIL))
                || (this == TRAIL && device == RUNNING);
    }

    /** Se un dispositivo registra questa disciplina anche con altri nomi: la palestra e le tre a stazioni. */
    public boolean recordedUnderOtherNames() {
        return GYM_FAMILY.contains(this);
    }

    /** Whether a workout of this discipline closes a session planned as {@code planned}. */
    public boolean closes(SportType planned) {
        return closes().contains(planned);
    }

    /**
     * Whether a weekly target for this sport is a distance or a count of sessions.
     *
     * <p>There is no honest single number covering both: "3" means three kilometres to a runner and
     * three evenings to someone lifting. This is what decides which of the two fields the profile
     * offers, and which column {@code user_disciplines} fills.
     */
    public boolean isDistanceBased() {
        return this == RUNNING || this == CYCLING || this == SWIMMING
                || this == WALKING || this == HIKING || this == TRAIL;
    }

    /**
     * <b>Cosa chiede una seduta di questa disciplina</b> (Luca, 05/10, sul foglio «Nuova seduta» che chiedeva a tutte
     * chilometri, minuti e scheda: <i>«Per certe discipline non ha senso chiedere la distanza e i minuti tipo CrossFit (al
     * massimo la durata) palestra o OCR. Ogni disciplina deve chiedere le informazioni corrette (corsa camminata trail
     * trekking e nuoto distanza, palestra la scheda da fare, Hyrox numero di stazioni ecc)»</i>).
     *
     * <p>La durata la chiedono tutte. I chilometri le discipline a distanza; la scheda tutte, del loro sport (dal 09/10:
     * fino ad allora la palestra sola); le stazioni Hyrox.
     * Una regola sola per il foglio, la piega «Modifica» e il server, che butta quello che la disciplina non chiede
     * ({@code PlannedSessionService.parse}); il modulo la legge da qui ({@link #askedBy}).
     */
    public boolean asksDistance() {
        return isDistanceBased();
    }

    /**
     * La scheda da seguire: ogni disciplina programmabile dal 09/10 (V149, DA-FARE §37 L1), con una scheda del suo sport
     * - una corsa una scheda di corsa, la palestra una di palestra. Fino all'08/10 la palestra sola. Vedi
     * {@link #asksDistance}.
     */
    public boolean asksSchedule() {
        return plannable().contains(this);
    }

    /**
     * Gli sport di una scheda, nell'ordine in cui la libreria li filtra e «Nuova scheda» li offre (DA-FARE §37, 08/10):
     * la palestra, poi corsa, trail e Hyrox (fino al 12/12 il nuoto al posto del trail, uscito dall'app), poi il resto delle
     * programmabili. Lo stesso
     * insieme di {@link #plannable()}, che e' anche il {@code CHECK} di {@code training_plans.sport} (V149).
     */
    public static List<SportType> forSchedules() {
        List<SportType> first = List.of(STRENGTH, RUNNING, TRAIL, HYROX);
        List<SportType> order = new java.util.ArrayList<>(first);
        plannable().stream().filter(sport -> !first.contains(sport)).forEach(order::add);
        return List.copyOf(order);
    }

    /**
     * Una scheda di questo sport e' fatta di blocchi (V149): ogni sport tranne la palestra, che ha esercizi e serie. Lo
     * leggono la pagina della scheda, «Esegui» (il tracker e' della palestra) e chi scrive la palestra nel prompt.
     */
    public boolean usesBlocks() {
        return this != STRENGTH;
    }

    /**
     * Se un blocco di una scheda di questo sport nomina un esercizio del catalogo: Hyrox, CrossFit e OCR
     * ({@link TrainingPlanBlock#NAMES_AN_EXERCISE}). Per le pagine, che lo chiedono allo sport e non a un elenco di nomi.
     */
    public boolean namesAnExercise() {
        return TrainingPlanBlock.NAMES_AN_EXERCISE.contains(this);
    }

    /**
     * Come si chiama un allenamento salvato di questo sport (Luca, 12/10: «rinominare in attività non scheda, scheda solo
     * per palestra, wod per CrossFit e circuito per Hyrox e ocr»): la scheda e' della palestra, il WOD del CrossFit, il
     * circuito di Hyrox e OCR, l'attivita' di tutto il resto. Prima ogni allenamento era una «scheda», e una seduta di
     * ripetute si chiamava come un foglio di palestra. E' l'ultima parola delle chiavi {@code plan.noun.*}: il genere
     * cambia l'articolo («Nuova scheda», «Nuovo WOD»), quindi una frase per nome, non un nome dentro una frase. La
     * libreria che li tiene tutti si chiama «I tuoi allenamenti».
     */
    public String planNoun() {
        return switch (this) {
            case STRENGTH -> "scheda";
            case CROSSFIT -> "wod";
            case HYROX, OCR -> "circuito";
            default -> "attivita";
        };
    }

    /** Le stazioni: Hyrox, e nessun'altra. Vedi {@link #asksDistance}. */
    public boolean asksStations() {
        return this == HYROX;
    }

    /**
     * Le discipline programmabili che chiedono un campo, separate da uno spazio: quello che il modulo scrive su
     * {@code data-asked-by} perche' lo script mostri il campo solo a loro. Dal server, non scritto nel template: un
     * elenco nel markup e' un secondo posto dove la regola puo' restare indietro.
     *
     * @param field {@code distance} o {@code stations}. La scheda non passa da qui dal 09/10: la chiede ogni
     *              disciplina, e il modulo la mostra per gli sport delle schede dell'atleta, che sa il template
     */
    public static String askedBy(String field) {
        return plannable().stream()
                .filter(sport -> switch (field) {
                    case "distance" -> sport.asksDistance();
                    case "stations" -> sport.asksStations();
                    default -> true;
                })
                .map(SportType::name)
                .collect(java.util.stream.Collectors.joining(" "));
    }

    /**
     * Maps whatever a provider called it onto our vocabulary.
     *
     * <p>Matching is on a stripped, upper-cased form, so {@code E_BIKING}, {@code EBikeRide} and
     * {@code e-bike ride} all land in the same place. Unknown values return {@link #OTHER} rather
     * than throwing: a new sport in someone's watch firmware must never fail an import.
     *
     * <p><b>Order matters.</b> {@code WeightTraining} contains "TRAINING", so the strength rules
     * have to be tested before the generic training one, or every gym session becomes "Training".
     */
    public static SportType normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return OTHER;
        }
        String token = raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        // Le tre discipline che nessun orologio conosce per nome si riconoscono per nome esatto: è come le scrive
        // l'app stessa. «Crossfit» dal 03/10 resta CrossFit invece di diventare palestra.
        if (token.equals("HYROX") || token.equals("OCR") || token.equals("CROSSFIT")) {
            return valueOf(token);
        }

        // Uno sport a motore non e' nessuno dei nostri, e va detto prima della bici (15/11): «MOTORCYCLING» contiene «CYCL»
        // e «MotorBike» contiene «BIKE», e una moto letta come una bici portava i suoi chilometri nel volume della settimana.
        if (token.contains("MOTOR")) {
            return OTHER;
        }
        if (token.contains("WEIGHT") || token.contains("STRENGTH")) {
            return STRENGTH;
        }
        // «TrailRun»: il trail running, prima della corsa (03/10). Il .FIT di Garmin lo dice con il sottotipo di una
        // corsa, e lo legge GarminFitParser.mapSport.
        if (token.contains("TRAIL")) {
            return TRAIL;
        }
        if (token.contains("RUN")) {
            return RUNNING;
        }
        if (token.contains("RIDE") || token.contains("BIKING") || token.contains("BIKE")
                || token.contains("CYCL")) {
            return CYCLING;
        }
        if (token.contains("SWIM")) {
            return SWIMMING;
        }
        if (token.contains("WALK")) {
            return WALKING;
        }
        // "HIK" rather than "HIKING": some apps send "Hike".
        if (token.contains("HIK")) {
            return HIKING;
        }
        // «HIIT» e' uno sport suo nel .FIT di Garmin, e un allenamento come lo chiamano altre app (10/10): era «altro».
        if (token.contains("TRAINING") || token.contains("WORKOUT") || token.contains("FITNESS") || token.equals("HIIT")) {
            return TRAINING;
        }
        return OTHER;
    }
}
