package app.myono.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.DynamicUpdate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * One exercise of a schedule — "Panca piana" — and the sets it is made of.
 *
 * <p><b>{@code @DynamicUpdate}</b> (05/10, lotto 5 del catalogo): la riga la scrivono più gesti - la carta della
 * scheda, «Sostituisci» e la lettura del carico che corre in sottofondo ({@code ExerciseReader}) - e una riga
 * riscritta intera rimette quello che l'altro ha appena scritto: la lettura finita un attimo dopo un collegamento lo
 * cancellava. Ognuno scrive le colonne che cambia; {@code ALinkIsNotLostToTheLoadReadingIT}.
 */
@Entity
@DynamicUpdate
@Table(name = "training_plan_exercises")
public class TrainingPlanExercise {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false, updatable = false)
    private TrainingPlan plan;

    @Column(name = "position", nullable = false)
    private short position;

    /**
     * Il nome come l'atleta lo legge: scritto da lui, scelto dalla lista o scritto da Myono. Un nome che il catalogo
     * riconosce si salva con quello standard ({@code CatalogLink.standardName}, dal 05/10); uno che non riconosce resta
     * com'è scritto, un esercizio a sé.
     */
    @Column(name = "name", nullable = false, length = 120)
    private String name;

    /**
     * L'esercizio del catalogo che questo è, o null per un nome libero (V139, 04/10). Lo scrive
     * {@code CatalogLink}, una regola sola per tutte le strade, e segue il nome: un nome nuovo è un collegamento
     * nuovo.
     */
    @Column(name = "catalog_id", length = 80)
    private String catalogId;

    /** Chi ha scritto {@link #catalogId}: null insieme a lui. */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "catalog_linked_by", length = 10)
    private CatalogLinkedBy catalogLinkedBy;

    @Column(name = "notes", length = 300)
    private String notes;

    /** The athlete's note kept with «Memorizza appunto» (V280, 10/12): copied into every workout of this schedule. */
    @Column(name = "kept_note", length = 500)
    private String keptNote;

    /** The muscle group the athlete chose for this hand-written exercise (V281, 10/12): the next workouts start with it. */
    @Column(name = "muscle", length = 20)
    private String muscle;

    /** Done one arm or one leg at a time (V282, 11/12): every workout of the schedule starts with the box ticked. */
    @Column(name = "single_limb", nullable = false)
    private boolean singleLimb;

    /** The variant the last workout did it in (V302, 23/12), or null: the next one starts from it. */
    @Column(name = "variant", length = ExerciseVariant.MAX)
    private String variant;

    public String getVariant() {
        return variant;
    }

    /** Sets the variant as {@link ExerciseVariant#clean} stores it; empty is no variant. */
    public void variant(String typed) {
        this.variant = ExerciseVariant.clean(typed);
    }

    /** Which exercise it is for the history: the key of the records. */
    public app.myono.dto.ExerciseKey key() {
        return app.myono.dto.ExerciseKey.ofLine(catalogId, name, variant);
    }

    /** How hard it is pushed (V298, 21/12): null no target, 0 to failure («CED»), 1 to 5 repetitions in reserve («RIR»). */
    @Column(name = "effort")
    private Short effort;

    /**
     * Che cosa carica, letto dal nome una volta sola ({@code ExerciseReader}). Null finché non è
     * stato letto: chi lo legge lo tratta come sconosciuto, non come leggero.
     */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "muscle_load", length = 16)
    private ExerciseLoad muscleLoad;

    /**
     * Il nome per cui {@link #muscleLoad} è stato letto.
     *
     * <p>È ciò che fa rileggere <b>solo l'esercizio cambiato</b>: <i>«se cambia un esercizio si deve
     * rileggere e reinterpretare e salvare solo quell'esercizio, non tutta la scheda»</i>. Un nome
     * diverso da questo è un esercizio nuovo; uno uguale è già letto, qualunque cosa sia cambiata
     * nelle serie.
     */
    @Column(name = "read_name", length = 120)
    private String readName;

    /**
     * Le zone del corpo che carica, lette per {@link #readName} (V200, 04/11): i nomi di {@link BodyArea} separati da
     * virgole. Null finché non sono lette - per un esercizio collegato al catalogo non servono, le dice il catalogo -;
     * vuoto quando la lettura c'è stata e il modello non le ha sapute dire, così il nome non si richiede a ogni pagina.
     *
     * <p>Nate da Luca, 03/11: con un dolore il coach rispondeva «Forza, giovedì 05/11: non so cosa carica» su una sua
     * scheda di dieci esercizi scritti a mano - <i>«dovrebbe leggere la scheda e capire cosa tocca, analizza»</i>. La
     * lettura grossa ({@link #muscleLoad}) dice «busto» o «gambe leggere», che non distinguono una panca da un curl.
     */
    @Column(name = "loaded_zones", length = 200)
    private String loadedZones;

    /** Un esercizio più leggero per gli stessi muscoli, per il giorno prima di una corsa dura. */
    @Column(name = "lighter_alternative", length = 120)
    private String lighterAlternative;

    // La colonna load_set_by_athlete (V107) non è più mappata (20/11, Davide: «non serve correggere la lettura, deve proporla
    // sempre e nel tempo le condizioni cambiano»): la correzione «non carica le gambe» non c'è più, e V241 ha rimesso da leggere
    // quelle già date. La colonna si toglie nel rilascio dopo questo (DA-FARE), non in questo: la versione di prima la legge ancora.

    /**
     * The increment the coach will suggest adding to this exercise's load the next time the schedule
     * is run, or null when no increase is due.
     *
     * <p>Written when a workout is finished, from the progression of past runs, so it is ready and
     * costs the next execution nothing (see {@link app.myono.service.LoadProgression}). A step
     * rather than an absolute target, so it stays right even if the athlete edits the load by hand
     * in between.
     */
    @Column(name = "coach_raise_step_kg", precision = 4, scale = 1)
    private java.math.BigDecimal coachRaiseStepKg;

    /**
     * Loaded in batches, which is the difference between a page that opens and one that crawls.
     *
     * <p>An eager collection with no batching is fetched with its own query per parent: the workout
     * history, showing twelve sessions of six exercises, issued 88 queries - one for the sessions,
     * twelve for their exercise lists, and seventy-two for the sets. On a laptop with the database
     * on localhost that is 0.2 s and invisible; on a platform where the application and the database
     * are separate services, every one of those is a network round trip, and the page takes the best
     * part of a second doing nothing but waiting.
     *
     * <p>@BatchSize collapses them into an IN clause per level, so the same page costs three queries
     * instead of 88, and it keeps working as the athlete's history grows. Chosen over a join fetch
     * because it needs no query rewritten and applies to every path that loads this object - the
     * dashboard card as much as the list page.
     */
    @OneToMany(mappedBy = "exercise", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<TrainingPlanSet> sets = new ArrayList<>();

    protected TrainingPlanExercise() {
        // for JPA
    }

    TrainingPlanExercise(UUID id, TrainingPlan plan, short position, String name, String notes) {
        this.id = id;
        this.plan = plan;
        this.position = position;
        this.name = name;
        this.notes = notes;
    }

    /** Appends a set. Every field is optional: a plan half written down is still a plan. */
    public TrainingPlanSet addSet(UUID id, String reps, BigDecimal weightKg, Short restSeconds) {
        return addSet(id, reps, weightKg, restSeconds, null);
    }

    /** Appends a set whose rest can be a range, «90/120»: {@code restUpToSeconds} is the longer end, or null. */
    public TrainingPlanSet addSet(UUID id, String reps, BigDecimal weightKg, Short restSeconds, Short restUpToSeconds) {
        TrainingPlanSet set = new TrainingPlanSet(id, this, nextPosition(), reps, weightKg, restSeconds,
                restUpToSeconds);
        sets.add(set);
        plan.touch();
        return set;
    }

    /**
     * Removes a set of this exercise.
     *
     * <p>Matching the id against this exercise's own list is the ownership check: an id from
     * somebody else's schedule is not in here, so nothing happens.
     */
    public boolean removeSet(UUID setId) {
        boolean removed = sets.removeIf(set -> set.getId().equals(setId));
        if (removed) {
            plan.touch();
        }
        return removed;
    }

    /**
     * One of this exercise's sets, by id.
     *
     * <p>Looking it up inside this list is the ownership check, the same one {@link #removeSet}
     * relies on: an id belonging to another athlete's schedule is not in here.
     */
    public java.util.Optional<TrainingPlanSet> set(UUID setId) {
        return sets.stream().filter(set -> set.getId().equals(setId)).findFirst();
    }

    /**
     * Se va letto: mai letto, o il nome è cambiato da quando lo è stato. Le maiuscole non contano (Luca, 05/10: <i>«i
     * nomi devono essere case insensitive»</i>): «panca personal» riscritto «Panca personal» è lo stesso esercizio, e
     * rileggerlo poteva costare una chiamata al modello. La stessa regola nella query di {@code toRead}.
     */
    public boolean needsReading() {
        return muscleLoad == null || readName == null || !readName.equalsIgnoreCase(name);
    }

    /**
     * Scrive la lettura, per il nome che è stato letto.
     *
     * <p>Il nome arriva con la lettura e si confronta con quello di adesso: una lettura partita prima
     * che l'atleta rinominasse l'esercizio descrive l'esercizio di prima, e scriverla qui metterebbe
     * «gambe pesanti» su una panca.
     *
     * @return false quando il nome nel frattempo è cambiato, e non si è scritto niente
     */
    public boolean read(String forName, ExerciseLoad load, String alternative) {
        return read(forName, load, alternative, null);
    }

    /**
     * Scrive la lettura con le zone che carica (04/11), per il nome che è stato letto: come {@link #read(String,
     * ExerciseLoad, String)}, e le zone si scrivono sempre insieme al carico, perché valgono per lo stesso nome.
     *
     * @param zones le zone lette; null quando non sono state lette (si chiederanno di nuovo), vuoto quando la lettura
     *              non le ha sapute dire
     * @return false quando il nome nel frattempo è cambiato, e non si è scritto niente
     */
    public boolean read(String forName, ExerciseLoad load, String alternative, java.util.Set<BodyArea> zones) {
        if (forName == null || !forName.equalsIgnoreCase(name) || load == null) {
            return false;
        }
        this.muscleLoad = load;
        this.readName = forName;
        this.lighterAlternative = alternative;
        this.loadedZones = zones == null ? null
                : zones.stream().sorted().map(BodyArea::name).collect(java.util.stream.Collectors.joining(","));
        return true;
    }

    /**
     * Se le zone sono ancora da leggere (04/11): un nome libero, senza la correzione dell'atleta, le cui zone non sono
     * state lette per il nome di adesso. Un esercizio del catalogo le ha dal catalogo. La stessa regola nella query di
     * {@code toRead}.
     */
    public boolean needsZones() {
        return catalogId == null && (loadedZones == null || needsReading());
    }

    /**
     * Le zone lette per il nome di adesso (04/11), o vuoto: mai lette, rinominato da allora, o una lettura che non le ha
     * sapute dire. Una voce che non è più di {@link BodyArea} si scarta.
     */
    public java.util.Optional<java.util.Set<BodyArea>> getLoadedZones() {
        if (loadedZones == null || loadedZones.isBlank() || readName == null || !readName.equalsIgnoreCase(name)) {
            return java.util.Optional.empty();
        }
        java.util.Set<BodyArea> zones = java.util.EnumSet.noneOf(BodyArea.class);
        for (String zone : loadedZones.split(",")) {
            BodyArea.from(zone).ifPresent(zones::add);
        }
        return zones.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(zones);
    }

    public ExerciseLoad getMuscleLoad() {
        return muscleLoad;
    }

    /**
     * Collega l'esercizio al catalogo, o lo scollega con due null. Chi decide è {@code CatalogLink}: qui si
     * tengono solo insieme le due colonne, come il {@code CHECK} di V139.
     */
    public void linkToCatalog(String catalogId, CatalogLinkedBy by) {
        boolean linked = catalogId != null && by != null;
        this.catalogId = linked ? catalogId : null;
        this.catalogLinkedBy = linked ? by : null;
    }

    public String getCatalogId() {
        return catalogId;
    }

    public CatalogLinkedBy getCatalogLinkedBy() {
        return catalogLinkedBy;
    }

    public String getLighterAlternative() {
        return lighterAlternative;
    }

    /** Renames the exercise and rewrites its note. Both may be blank; neither may be dropped. */
    public void update(String name, String notes) {
        this.name = name;
        this.notes = notes;
        plan.touch();
    }

    /**
     * Il nome standard del catalogo al posto di quello scritto, che il catalogo ha riconosciuto ({@code CatalogLink}):
     * è lo stesso esercizio, quindi la lettura dei muscoli fatta per il nome scritto vale anche per lui, e la
     * correzione dell'atleta resta. Un nome uguale non cambia niente.
     */
    public void standardize(String standard) {
        if (standard == null || standard.equals(name)) {
            return;
        }
        if (readName != null && readName.equalsIgnoreCase(name)) {
            this.readName = standard;
        }
        this.name = standard;
        plan.touch();
    }

    /**
     * Marks the schedule as changed on behalf of one of this exercise's sets.
     *
     * <p>A set has no route to the plan of its own, and the list page orders by the time a schedule
     * was last touched — so without this, correcting a weight would leave the schedule looking
     * untouched since last month.
     */
    void touchPlan() {
        plan.touch();
    }

    /**
     * Where this exercise sits in the schedule. Only {@link TrainingPlan#reorderExercises} writes
     * it.
     */
    void moveTo(short position) {
        this.position = position;
    }

    private short nextPosition() {
        // Parenthesised: the cast binds tighter than the addition.
        return (short) (sets.stream().mapToInt(TrainingPlanSet::getPosition).max().orElse(0) + 1);
    }

    /** La scheda di cui fa parte, senza caricarla: l'id di un riferimento pigro è già noto. */
    public UUID getPlanId() {
        return plan.getId();
    }

    /**
     * Fa parte della scheda del test di forza (V211): quella non si adatta (02/12, DA-FARE §118 B, Luca: «test devono essere
     * standard per avere metro di paragone»). Carica la scheda, una volta per scheda nella sessione.
     */
    public boolean isOfTheStrengthTest() {
        return plan.isStrengthTest();
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
    }

    public String getName() {
        return name;
    }

    public String getNotes() {
        return notes;
    }

    public String getMuscle() {
        return muscle;
    }

    public Short getEffort() {
        return effort;
    }

    /** The target of the card's coach or of the athlete; anything outside 0 to 5 is no target. */
    public void effort(Short effort) {
        this.effort = Effort.valid(effort);
    }

    public boolean isSingleLimb() {
        return singleLimb;
    }

    public void singleLimb(boolean singleLimb) {
        this.singleLimb = singleLimb;
    }

    /** The chosen group; a different one asks the load and the zones again ({@code ExerciseReader} reads them from it). */
    public void muscle(String muscle) {
        if (!java.util.Objects.equals(this.muscle, muscle)) {
            this.readName = null;
        }
        this.muscle = muscle;
    }

    public String getKeptNote() {
        return keptNote;
    }

    /** Keeps the athlete's note for the next workouts, or forgets it with null («Memorizza appunto» unticked). */
    public void keepNote(String note) {
        this.keptNote = note;
    }

    /**
     * Le serie, in sola lettura: la lista è mappata con {@code orphanRemoval}, e una riga tolta da fuori sarebbe una riga
     * cancellata al commit. La cambiano solo i metodi di questa classe ({@code AChildListIsReadOnlyOutsideItsEntityTest}).
     */
    public List<TrainingPlanSet> getSets() {
        return java.util.Collections.unmodifiableList(sets);
    }

    /** The increment the coach will suggest next run, or null when no increase is due. */
    public java.math.BigDecimal getCoachRaiseStepKg() {
        return coachRaiseStepKg;
    }

    /**
     * Records the progression verdict for this exercise: a step to suggest next run, or null to
     * clear a suggestion that no longer holds. Written on finishing a workout, read on starting one.
     */
    public void setCoachRaiseStep(java.math.BigDecimal stepKg) {
        this.coachRaiseStepKg = stepKg;
    }
}
