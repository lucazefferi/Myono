package app.hybrx.model;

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
 * <p><b>{@code @DynamicUpdate}</b> (05/10, lotto 5 del catalogo): la riga la scrivono quattro gesti - il foglio,
 * «Sostituisci», «Collega al catalogo» e la lettura del carico che corre in sottofondo ({@code ExerciseReader}) - e
 * una riga riscritta intera rimette quello che l'altro ha appena scritto: la lettura finita un attimo dopo un
 * collegamento lo cancellava. Ognuno scrive le colonne che cambia; {@code ALinkIsNotLostToTheLoadReadingIT}.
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
     * Il nome come l'atleta lo legge: scritto da lui, scelto dalla lista o scritto da Hybrx. Il collegamento al
     * catalogo ({@link #catalogId}) non lo riscrive mai: un nome scritto a mano resta il suo.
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

    /** Un esercizio più leggero per gli stessi muscoli, per il giorno prima di una corsa dura. */
    @Column(name = "lighter_alternative", length = 120)
    private String lighterAlternative;

    /** L'atleta ha corretto la lettura: una rilettura non la sovrascrive. */
    @Column(name = "load_set_by_athlete", nullable = false)
    private boolean loadSetByAthlete;

    /**
     * The increment the coach will suggest adding to this exercise's load the next time the schedule
     * is run, or null when no increase is due.
     *
     * <p>Written when a workout is finished, from the progression of past runs, so it is ready and
     * costs the next execution nothing (see {@link app.hybrx.service.LoadProgression}). A step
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
        TrainingPlanSet set = new TrainingPlanSet(id, this, nextPosition(), reps, weightKg, restSeconds);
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
        return !loadSetByAthlete && (muscleLoad == null || readName == null || !readName.equalsIgnoreCase(name));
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
        if (loadSetByAthlete || forName == null || !forName.equalsIgnoreCase(name) || load == null) {
            return false;
        }
        this.muscleLoad = load;
        this.readName = forName;
        this.lighterAlternative = alternative;
        return true;
    }

    /** L'atleta dice che non carica le gambe: vale finché non lo rinomina. */
    public void notHeavyLegs() {
        this.muscleLoad = ExerciseLoad.OTHER;
        this.readName = name;
        this.lighterAlternative = null;
        this.loadSetByAthlete = true;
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

    /**
     * L'atleta ha detto «nessuno di questi» (Scollega, 05/10, lotto 5): niente id, e il segno che il nome, anche se è
     * un sinonimo, non si ricolleghi da sé a ogni salvataggio. Vale finché non lo rinomina, come ogni collegamento.
     */
    public void unlinkedByTheAthlete() {
        this.catalogId = null;
        this.catalogLinkedBy = CatalogLinkedBy.ATHLETE;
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
        // Un nome nuovo è un esercizio nuovo: la correzione dell'atleta valeva per quello di prima. Le maiuscole no.
        if (name != null && !name.equalsIgnoreCase(this.name)) {
            this.loadSetByAthlete = false;
        }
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

    /** Same operation as the plan's exercise ordering, one level down. */
    public void reorderSets(List<UUID> orderedIds) {
        java.util.Map<UUID, Integer> order = new java.util.HashMap<>();
        for (int i = 0; i < orderedIds.size(); i++) {
            order.putIfAbsent(orderedIds.get(i), i);
        }
        sets.sort(java.util.Comparator.comparingInt(
                item -> order.getOrDefault(item.getId(), Integer.MAX_VALUE)));
        for (int i = 0; i < sets.size(); i++) {
            sets.get(i).moveTo((short) (i + 1));
        }
        plan.touch();
    }

    /** La scheda di cui fa parte, senza caricarla: l'id di un riferimento pigro è già noto. */
    public UUID getPlanId() {
        return plan.getId();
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

    public List<TrainingPlanSet> getSets() {
        return sets;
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
