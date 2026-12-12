package app.myono.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.CascadeType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.DynamicUpdate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Un blocco di una scheda che non e' di palestra: «riscaldamento 2 km», «lavoro: 1000 m a 4:30, 1000 m a 4:25, 2000 m a
 * 4:40», «Sled push 50 m» (V149, DA-FARE §37 L1, 08/10; le serie da V157, 09/10).
 *
 * <p>Un livello di blocchi, di proposito (decisione 3 dell'08/10): un blocco non contiene blocchi. Contiene le sue
 * <b>serie</b> ({@link TrainingPlanBlockSet}), come un esercizio della palestra: ognuna con la sua misura, il suo passo e
 * il suo recupero (Luca, 09/10: <i>«ogni blocco deve essere suddiviso in serie come succede per palestra»</i>). Prima di
 * V157 erano le ripetizioni e una misura sola per tutte.
 *
 * <p>La misura la sceglie il blocco ({@link Measure}, le pastiglie «Distanza | Tempo»), e tutte le sue serie la usano: la
 * colonna dei metri o quella del tempo. Il passo e' testo libero e corto («4:38/km», «Z2», «facile»). La stazione e' solo
 * di Hyrox; il servizio la toglie alle altre. Dalla V251 un blocco di CrossFit nomina un esercizio del catalogo
 * ({@link #NAMES_AN_EXERCISE}): il movimento di un WOD; e dal 25/11 anche uno di Hyrox, quando non è una stazione.
 *
 * <p>Porta l'atleta della sua scheda, scritto alla nascita e mai cambiato: la chiave esterna composta
 * {@code (user_id, plan_id)} fa rifiutare al database un blocco con un atleta diverso da quello della scheda.
 * Si raggiunge solo dalla scheda ({@link TrainingPlan#getBlocks}), come gli esercizi: niente repository suo.
 *
 * <p><b>{@code @DynamicUpdate}</b> come gli esercizi della scheda: due gesti della stessa pagina sono due transazioni
 * sulla stessa riga. Le colonne di prima di V157 ({@code repeats}, {@code distance_m}, ...) restano nella tabella fino
 * alla migrazione che le toglie, e qui non si leggono ne' si scrivono.
 */
@Entity
@DynamicUpdate
@Table(name = "training_plan_blocks")
public class TrainingPlanBlock {

    /**
     * Cosa fa il blocco nella seduta: decide il nome che la pagina gli da', non i numeri. {@link #RECOVERY} non si sceglie
     * piu' dal 26/10 (Luca: «Forse è meglio eliminare totalmente il blocco recupero e lasciare l'importazione del recupero
     * nel blocco dei lavori»): il recupero e' la riga «REC» sotto ogni serie (V179). Resta nell'elenco per i blocchi
     * Recupero che una scheda aveva e la V178 non ha potuto riportare nel blocco prima (uno a distanza, o il primo della
     * scheda).
     */
    public enum Kind {
        WARMUP, WORK, RECOVERY, COOLDOWN;

        /** I tipi che la pagina offre: tutti tranne il Recupero. */
        public static final java.util.List<Kind> CHOSEN = java.util.List.of(WARMUP, WORK, COOLDOWN);
    }

    /**
     * Gli sport in cui un blocco nomina un esercizio del catalogo (V251): il CrossFit, dove un WOD è fatto di movimenti, e
     * dal 25/11 l'Hyrox, accanto alle sue stazioni ({@link HyroxStation}) - un affondo con i manubri al posto della slitta
     * di chi non ce l'ha (Luca: «L'Hyrox con esercizi che non sono stazioni adesso»). Un blocco ha comunque un nome solo:
     * la stazione o l'esercizio. Dal 03/12 anche l'OCR (Luca: «Ovviamente tutto anche per CrossFit e ocr»): un ostacolo
     * che è un esercizio del catalogo - i burpee, il carry, la corda - si nomina, con la sua immagine e i suoi numeri. La corsa
     * e il nuoto non nominano niente.
     */
    public static final java.util.Set<SportType> NAMES_AN_EXERCISE = java.util.EnumSet.of(SportType.CROSSFIT,
            SportType.HYROX, SportType.OCR);

    /**
     * The sports whose blocks are told in words (V285, 12/12): a title and how it is done. A sport the app does not have
     * («MMA», «Calcio») has no stations, exercises or paces to name its blocks by; what a block is lives in its words.
     */
    public static final java.util.Set<SportType> TOLD_IN_WORDS = java.util.EnumSet.of(SportType.OTHER);

    /**
     * Se le serie di un blocco si contano a ripetizioni e si caricano a chili (V272, 03/12): un blocco che nomina un esercizio
     * del catalogo, o una stazione che non è un ergometro ({@link HyroxStation#takesLoad}). La corsa, lo SkiErg e il vogatore
     * no: metri o tempo, e il passo. Una regola sola per il salvataggio, la pagina e la seduta.
     */
    public static boolean takesLoad(HyroxStation station, String catalogId) {
        return station != null ? station.takesLoad() : catalogId != null;
    }

    /** Lo stesso, per il blocco salvato. */
    public boolean takesLoad() {
        return takesLoad(station, catalogId);
    }

    /**
     * Gli sport in cui un blocco non ha recupero (03/12, Luca: «Recupero non c'è nell'Hyrox e OCR»): si va da una stazione
     * o da un ostacolo alla corsa dopo senza fermarsi, e il cambio conta nel blocco dopo. La riga «REC» e le pastiglie del
     * recupero non ci sono, e il salvataggio butta un recupero mandato lo stesso.
     */
    public static final java.util.Set<SportType> WITHOUT_RECOVERY = java.util.EnumSet.of(SportType.HYROX, SportType.OCR);

    /**
     * Gli sport in cui il recupero è sempre a tempo (03/12, Luca: «va sempre a tempo in CrossFit»): niente pastiglie «Il
     * recupero si misura a», e il salvataggio lo legge in secondi qualunque misura arrivi.
     */
    public static final java.util.Set<SportType> RECOVERS_BY_TIME = java.util.EnumSet.of(SportType.CROSSFIT);

    /** Al piu' tante serie per blocco ({@code chk_training_plan_block_sets_position}), come le ripetute della seduta. */
    public static final int MOST_SETS = 50;

    /**
     * Come si usa il tempo di un blocco a tempo (V273, 04/12, DA-FARE §40 lotto 4). {@code AMRAP}: la finestra di un «più giri
     * possibile», un blocco senza stazione né esercizio, e i blocchi che lo seguono sono il giro; {@code EMOM}: un minuto (o la
     * finestra scritta) con un esercizio dentro, finito il quale si riposa fino allo scadere. Un segno scritto e non una regola
     * sulla forma: nell'Hyrox un blocco a tempo senza stazione è una corsa, e il vogatore del riscaldamento sembra un EMOM.
     */
    public enum Timing {
        AMRAP, EMOM;

        /** Se il segno vale su un blocco così: a tempo, e senza nome per l'AMRAP, con un nome per l'EMOM. */
        public boolean fits(Measure measure, boolean named) {
            return measure == Measure.TIME && (this == AMRAP ? !named : named);
        }
    }

    /** Gli sport in cui un blocco porta il suo {@link Timing}: quelli dei WOD e dei circuiti. */
    public static final java.util.Set<SportType> TIMED = java.util.EnumSet.of(SportType.CROSSFIT, SportType.HYROX,
            SportType.OCR);

    /** Le due pastiglie del blocco: le serie si misurano in metri o a tempo. */
    public enum Measure {
        DISTANCE, TIME
    }

    /**
     * Come si fa un recupero (V165, Luca 12/10: «Nei riposi deve dire se sono camminati, fermi o jogging»): camminata,
     * corsa lenta, da fermo. Null quando la scheda non lo dice. Dal 26/10 su corsa, trail, Hyrox e CrossFit (Luca: «Il
     * recupero si deve sempre poter selezionare se camminata jogging o fermo per le attività di corsa/hyrox/crossfit»), e
     * dalla V179 di ogni serie, nella sua riga di recupero (DA-FARE §46: era uno per blocco). L'ordine e' quello della
     * tendina, e i nomi i suoi (26/10: «Camminata, corsa lenta, da fermo»); si salva il nome, non la posizione.
     */
    public enum Recovery {
        WALKING, JOGGING, STANDING;

        /**
         * Gli sport in cui la scheda dice come si recupera: lo scrive solo una di loro (TrainingPlanService). L'Hyrox è
         * uscito il 03/12, con il recupero ({@link TrainingPlanBlock#WITHOUT_RECOVERY}).
         */
        public static final java.util.Set<SportType> SAID_IN = java.util.EnumSet.of(SportType.RUNNING, SportType.TRAIL,
                SportType.CROSSFIT);
    }

    /**
     * Una serie come piano: i metri o i secondi (uno solo, secondo la misura del blocco), il passo, e il recupero dopo -
     * i secondi o i metri, uno solo secondo la misura del recupero del blocco (V179, DA-FARE §46: Luca, 26/10, «così si
     * può scegliere se a secondi o a distanza come per le attività»), e come si fa. La seduta la copia a «Esegui» su una
     * ripetuta; il servizio la legge dal modulo ({@code TrainingPlanService}).
     */
    public record SetPlan(Integer distanceM, Integer durationS, String target, Integer recoveryS, Integer recoveryM,
            Recovery recoveryMode, Integer reps, java.math.BigDecimal weightKg) {

        /** Una serie con il recupero a tempo e senza il modo: le letture e le prove di prima della V179. */
        public SetPlan(Integer distanceM, Integer durationS, String target, Integer recoveryS) {
            this(distanceM, durationS, target, recoveryS, null, null);
        }

        /** Una serie senza ripetizioni né chili: corsa, nuoto, gli ergometri, e le letture di prima della V272. */
        public SetPlan(Integer distanceM, Integer durationS, String target, Integer recoveryS, Integer recoveryM,
                Recovery recoveryMode) {
            this(distanceM, durationS, target, recoveryS, recoveryM, recoveryMode, null, null);
        }

        /**
         * Una serie senza niente scritto: una riga svuotata, che il servizio non tiene. Il modo da solo non la tiene: senza
         * un recupero non dice niente.
         */
        public boolean isEmpty() {
            return distanceM == null && durationS == null && target == null && recoveryS == null && recoveryM == null
                    && reps == null && weightKg == null;
        }

        /** La stessa serie senza ripetizioni né chili: per un blocco che non li prende ({@link #takesLoad}). */
        public SetPlan withoutLoad() {
            return new SetPlan(distanceM, durationS, target, recoveryS, recoveryM, recoveryMode);
        }

        /**
         * La stessa serie con solo i numeri che il blocco prende: una stazione di Hyrox ha le sue caselle (i wall ball le
         * ripetizioni e la palla, la slitta i metri e i chili, i burpee i metri, gli ergometri metri e passo; 03/12). Un
         * numero in una casella nascosta non resta scritto. Il passo resta: su una stazione senza passo porta solo le parole
         * del catalogo («peso gara», «per mano»), che l'esecuzione dal vivo dice.
         */
        public SetPlan keeping(boolean amount, boolean keepsReps, boolean keepsKilos) {
            return new SetPlan(amount ? distanceM : null, amount ? durationS : null, target, recoveryS, recoveryM,
                    recoveryMode, keepsReps ? reps : null, keepsKilos ? weightKg : null);
        }

        /** La stessa serie senza recupero: gli sport senza ({@link TrainingPlanBlock#WITHOUT_RECOVERY}). */
        public SetPlan withoutRecovery() {
            return new SetPlan(distanceM, durationS, target, null, null, null, reps, weightKg);
        }

        /** Se dopo la serie c'e' un recupero, a tempo o a distanza. */
        public boolean recovers() {
            return recoveryS != null || recoveryM != null;
        }
    }

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false, updatable = false)
    private TrainingPlan plan;

    @Column(name = "position", nullable = false)
    private short position;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 8)
    private Kind kind;

    @Enumerated(EnumType.STRING)
    @Column(name = "measure", nullable = false, length = 8)
    private Measure measure = Measure.DISTANCE;

    @Enumerated(EnumType.STRING)
    @Column(name = "station", length = 17)
    private HyroxStation station;

    /**
     * L'esercizio del catalogo che il blocco nomina (V251, DA-FARE §108 lotto 2), o null: «Thruster», «Trazioni alla
     * sbarra». È l'id del catalogo, quello degli esercizi della palestra; il nome lo dà il catalogo, nella lingua di chi
     * legge. Solo negli sport di {@link #NAMES_AN_EXERCISE}, e mai insieme a una stazione: una stazione è già un nome.
     */
    @Column(name = "catalog_id", length = 80)
    private String catalogId;

    /** The block's name, on a card of {@link #TOLD_IN_WORDS} only (V285). */
    @Column(name = "title", length = 60)
    private String title;

    /** How the block is done, in words, on a card of {@link #TOLD_IN_WORDS} only (V285). */
    @Column(name = "how", length = 400)
    private String how;

    /** Come si usa il suo tempo (V273): AMRAP, EMOM, o null per ogni altro blocco. */
    @Enumerated(EnumType.STRING)
    @Column(name = "timing", length = 5)
    private Timing timing;

    /**
     * La misura dei recuperi delle serie (V179): le due pastiglie «Il recupero si misura a». Il modo, che fino alla V178
     * era qui ({@code recovery_mode}), e' di ogni serie: la colonna resta nella tabella fino alla migrazione che la toglie,
     * e qui non si legge ne' si scrive.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "recovery_measure", nullable = false, length = 8)
    private Measure recoveryMeasure = Measure.TIME;

    @OneToMany(mappedBy = "block", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<TrainingPlanBlockSet> sets = new ArrayList<>();

    protected TrainingPlanBlock() {
        // for JPA
    }

    TrainingPlanBlock(UUID id, UUID userId, TrainingPlan plan, short position, Kind kind) {
        this.id = id;
        this.plan = plan;
        this.userId = userId;
        this.position = position;
        this.kind = kind;
    }

    /**
     * Scrive il blocco e le sue serie, tutto insieme: il modulo li manda tutti, e il servizio li ha gia' letti e
     * controllati ({@code TrainingPlanService}). Le serie si scrivono per posizione - la prima riga sulla prima serie - e
     * quelle in piu' se ne vanno: il blocco e' la pagina che le ha scritte.
     *
     * @param ids gli id delle serie nuove
     */
    public void update(Kind kind, Measure measure, HyroxStation station, List<SetPlan> plans,
            Supplier<UUID> ids) {
        this.kind = kind;
        this.measure = measure;
        this.station = station;
        if (station != null) {
            this.catalogId = null;
        }
        writeSets(plans, ids);
    }

    /**
     * L'esercizio del catalogo che il blocco nomina, o null per nessuno. Con una stazione non si scrive: il blocco ha un
     * nome solo ({@code chk_training_plan_blocks_one_name}).
     */
    public void name(String catalogId) {
        this.catalogId = station == null ? catalogId : null;
    }

    /** Le serie, dalla prima: si riscrivono quelle che ci sono, si aggiungono quelle nuove, si tolgono quelle in piu'. */
    private void writeSets(List<SetPlan> plans, Supplier<UUID> ids) {
        for (int i = 0; i < plans.size(); i++) {
            if (i == sets.size()) {
                sets.add(new TrainingPlanBlockSet(ids.get(), userId, this, (short) (i + 1)));
            }
            sets.get(i).update(plans.get(i));
        }
        while (sets.size() > plans.size()) {
            sets.remove(sets.size() - 1);
        }
    }

    /**
     * «+ Aggiungi serie»: una copia dell'ultima, in fondo, come la serie nuova di un esercizio della palestra.
     *
     * @return falso quando il blocco ha gia' {@link #MOST_SETS} serie
     */
    public boolean addSet(Supplier<UUID> ids) {
        if (sets.size() >= MOST_SETS) {
            return false;
        }
        SetPlan last = sets.isEmpty() ? new SetPlan(null, null, null, null) : sets.get(sets.size() - 1).plan();
        TrainingPlanBlockSet set = new TrainingPlanBlockSet(ids.get(), userId, this, (short) (sets.size() + 1));
        set.update(last);
        sets.add(set);
        return true;
    }

    /** La scheda non e' piu' di Hyrox: la stazione non vuol dire piu' niente. */
    void forgetStation() {
        this.station = null;
    }

    /** L'esercizio che il blocco nomina è questa stazione (25/11): il blocco la nomina, e l'esercizio se ne va. */
    public void becomeStation(HyroxStation station) {
        this.station = station;
        this.catalogId = null;
    }

    /** La scheda passa a uno sport che non nomina esercizi: il nome se ne va, come la stazione lasciando l'Hyrox. */
    void forgetExercise() {
        this.catalogId = null;
    }

    void moveTo(short position) {
        this.position = position;
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
    }

    public Kind getKind() {
        return kind;
    }

    public Measure getMeasure() {
        return measure;
    }

    /** In cosa si misurano i recuperi delle serie: lo scrive il salvataggio del blocco, con i suoi campi. */
    public void measureRecoveryIn(Measure measure) {
        this.recoveryMeasure = measure == null ? Measure.TIME : measure;
    }

    public Measure getRecoveryMeasure() {
        return recoveryMeasure;
    }

    public HyroxStation getStation() {
        return station;
    }

    public String getCatalogId() {
        return catalogId;
    }

    public String getTitle() {
        return title;
    }

    public String getHow() {
        return how;
    }

    /** The block's words (V285): blank is none. The service keeps them only on a card of {@link #TOLD_IN_WORDS}. */
    public void tell(String title, String how) {
        this.title = title == null || title.isBlank() ? null : title.strip();
        this.how = how == null || how.isBlank() ? null : how.strip();
    }

    public Timing getTiming() {
        return timing;
    }

    /**
     * Il segno del tempo (V273), dopo la stazione e l'esercizio: un segno che il blocco non può portare - un AMRAP con un
     * nome, un EMOM a metri - non si scrive.
     */
    public void time(Timing timing) {
        this.timing = timing != null && timing.fits(measure, station != null || catalogId != null) ? timing : null;
    }

    /**
     * Le serie, in sola lettura: la lista è mappata con {@code orphanRemoval}, e una riga tolta da fuori sarebbe una riga
     * cancellata al commit. La cambiano solo i metodi di questa classe ({@code AChildListIsReadOnlyOutsideItsEntityTest}).
     */
    public List<TrainingPlanBlockSet> getSets() {
        return java.util.Collections.unmodifiableList(sets);
    }
}
