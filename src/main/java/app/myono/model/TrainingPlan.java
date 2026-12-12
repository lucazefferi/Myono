package app.myono.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.DynamicUpdate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * An athlete's gym routine: the plan, its days, and the exercises in each.
 *
 * <p>One schedule the athlete names and follows — "Push Day" — holding its exercises, each holding
 * its sets. An athlete has as many as they like; the dashboard shows the three most recently
 * touched.
 *
 * <p>Modelled as one aggregate rather than three tables with three repositories. Exercises and sets
 * have no meaning apart from the plan they belong to, and treating them as one thing has a security
 * consequence worth more than the tidiness: <b>the tenant is checked once, at the root</b>. Load the
 * plan by {@code (id, userId)} and everything reached from it is necessarily the caller's. Separate
 * repositories would have meant a {@code findById} per level, each one an opportunity to forget the
 * check and hand back somebody else's schedule.
 *
 * <p>Not an {@code Activity}: that table is for sessions that happened and were measured. A routine
 * is what the athlete intends to do — no date, no heart rate, no place in the training load.
 *
 * <p><b>{@code @DynamicUpdate}</b> (05/10, la scheda modificabile sul posto): il titolo e ogni carta si
 * salvano da soli, ognuno con la sua richiesta, e ogni salvataggio tocca {@code updated_at}. Con la
 * riga intera riscritta, una carta che aveva letto il nome di prima lo rimetteva sopra al titolo appena
 * cambiato - la spunta persa, un livello più su ({@code ATitleIsNotLostToACardIT}).
 */
@Entity
@DynamicUpdate
@Table(name = "training_plans")
public class TrainingPlan {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Tenant key, checked once here and inherited by everything below (spec §7.6). */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    /**
     * Perché questa scheda, quando l'ha scritta Myono: due o tre frasi. Null su tutte le altre —
     * una scheda scritta a mano o fotografata non ha una spiegazione, e inventargliela sarebbe
     * peggio che non averla. V85.
     */
    @Column(name = "summary", length = 500)
    private String summary;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    /**
     * Where this schedule sits in its owner's library, lowest first.
     *
     * <p>V68. The list used to be ordered by {@link #updatedAt} descending, which is the order things
     * were last touched rather than an order anybody chose: A-Forza, B-Metabolico and C-Ipertrofia
     * came out C, A, B. The letters are in those names because the sequence means something.
     *
     * <p>Zero for a schedule that has never been placed, which sorts it above the numbered ones and
     * leaves {@code updatedAt} to break the tie — so a brand new schedule still arrives at the top,
     * where it was before, and stays there until somebody moves something.
     *
     * <p>Since 24/10 nobody moves anything: the library and its grip are gone (Luca: «Toglierla, senza riordino»). The
     * order an athlete set before stays, and decides the order «Scegli la scheda» starts from; a new schedule is zero.
     */
    @Column(name = "position", nullable = false)
    private short position;

    /**
     * Lo sport della scheda (V149, 08/10: <i>«vorrei estendere il concetto di scheda a tutti gli sport»</i>). La
     * palestra ha esercizi e serie ({@link #exercises}); ogni altro sport ha blocchi ({@link #blocks}). Le schede che
     * c'erano sono tutte palestra, ed e' quello che erano.
     */
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "sport", nullable = false, length = 10)
    private SportType sport = SportType.STRENGTH;

    /** The sport's name as the athlete wrote it, on an {@link SportType#OTHER} card only (V285): «MMA», «Calcio». */
    @Column(name = "sport_name", length = 40)
    private String sportName;

    /**
     * La scheda del test di forza dell'atleta (06/11, V211): una per atleta, scritta da {@code StrengthTestCard}. La
     * riconosce questo segno, non il nome.
     */
    @Column(name = "strength_test", nullable = false)
    private boolean strengthTest;

    /**
     * L'allenamento del catalogo e la versione da cui il piano ha scritto la scheda (V252), o null per ogni altra scheda.
     * È il segno con cui il piano la riconosce, non il nome, che l'atleta può cambiare.
     */
    @Column(name = "from_workout", length = 80)
    private String fromWorkout;

    /**
     * Se l'ha scritta Myono (08/11, V220): «Scegli la scheda» mette le schede dell'atleta e quelle di Myono in due gruppi
     * (Luca: <i>«metti una separazione tra le schede create dall'utente e le schede create da Myono»</i>). Vero per ogni scheda
     * nata da una bozza di Myono ({@code TrainingPlanService.createBuilderPlans}: la creazione guidata, la chat, un piano);
     * falso per quelle scritte a mano, fotografate o copiate.
     */
    // La colonna e' myono_wrote dal 14/11 (V229; V230 ha tolto quella di prima e il trigger che le teneva in pari,
    // DECISIONI 2026-11-14 (2)).
    @Column(name = "myono_wrote", nullable = false)
    private boolean myonoWrote;

    /**
     * Se è nata da una foto letta (06/12, V275): «Scegli la scheda» la mette fra le importate, sotto quelle dell'atleta e quelle
     * di Myono (Luca: <i>«suddivisione "creata da te" "creata da myono" "importata"»</i>). Falsa per le schede di prima del
     * 06/12, di cui nessuno sapeva da dove venissero.
     */
    @Column(name = "imported", nullable = false)
    private boolean imported;

    /**
     * Cascade and orphan removal, so deleting a plan takes its exercises with it without a second
     * statement anyone could forget. Eager because a plan is never useful without its exercises and
     * is always rendered whole — a lazy list here would only produce a lazy-loading error the
     * moment the template touched it, {@code open-in-view} being off.
     *
     * <p>Loaded in batches, which is the difference between a page that opens and one that crawls.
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
    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<TrainingPlanExercise> exercises = new ArrayList<>();

    /**
     * I blocchi di una scheda che non e' di palestra, in ordine (V149).
     *
     * <p><b>Pigri, al contrario degli esercizi</b>: la home e l'elenco delle sedute leggono le schede per il nome e per
     * il conto degli esercizi, e la home sta a una query dal suo tetto ({@code TheHomeCountsItsQueriesIT}). Li legge
     * solo chi apre una scheda a blocchi, in una transazione, a gruppi come gli esercizi.
     */
    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<TrainingPlanBlock> blocks = new ArrayList<>();

    /** Al piu' venti blocchi in una scheda (decisione 3 dell'08/10, e il {@code CHECK} di V149). */
    public static final int MOST_BLOCKS = 20;

    protected TrainingPlan() {
        // for JPA
    }

    /** Segna questa scheda come quella del test di forza dell'atleta (06/11). */
    public void markAsStrengthTest() {
        this.strengthTest = true;
    }

    /** Se è la scheda del test di forza dell'atleta. */
    public boolean isStrengthTest() {
        return strengthTest;
    }

    /**
     * La scheda viene da questo allenamento del catalogo, in questa versione («hyrox_run_wall_balls:INTERMEDIATE»), ed è
     * di Myono (V252, DA-FARE §108 lotto 4): il piano la ritrova da qui quando la stessa seduta torna, invece di scriverne
     * un'altra uguale.
     */
    public void writtenFrom(String workoutAndLevel) {
        this.fromWorkout = workoutAndLevel;
        this.myonoWrote = true;
    }

    public String getFromWorkout() {
        return fromWorkout;
    }

    /** Segna la scheda come scritta da Myono (V220). */
    public void markWrittenByMyono() {
        this.myonoWrote = true;
    }

    /** Se l'ha scritta Myono. */
    public boolean isMyonoWrote() {
        return myonoWrote;
    }

    /** Nata da una foto letta (V275). */
    public void markImported() {
        this.imported = true;
    }

    /** Se è nata da una foto letta. */
    public boolean isImported() {
        return imported;
    }

    /** Quando è nata: il giorno e l'ora che «Scegli la scheda» dice sotto il nome (06/12). */
    public Instant getCreatedAt() {
        return createdAt;
    }

    public TrainingPlan(UUID id, UUID userId, String name) {
        this(id, userId, name, SportType.STRENGTH);
    }

    /** Una scheda di uno sport: chi la crea ha gia' controllato che sia programmabile ({@link SportType#plannable()}). */
    public TrainingPlan(UUID id, UUID userId, String name, SportType sport) {
        this.id = id;
        this.userId = userId;
        this.name = name;
        this.sport = sport;
    }

    /** Appends an exercise, numbering it so the order never depends on the database. */
    public TrainingPlanExercise addExercise(UUID id, String name, String notes) {
        TrainingPlanExercise exercise = new TrainingPlanExercise(id, this, nextPosition(), name, notes);
        exercises.add(exercise);
        touch();
        return exercise;
    }

    /**
     * Aggiunge un blocco in fondo, con l'atleta della scheda: la chiave esterna composta lo pretende uguale.
     *
     * @throws IllegalStateException oltre {@link #MOST_BLOCKS}: il servizio rifiuta prima, con la frase
     */
    public TrainingPlanBlock addBlock(UUID id, TrainingPlanBlock.Kind kind) {
        if (blocks.size() >= MOST_BLOCKS) {
            throw new IllegalStateException("a schedule holds at most " + MOST_BLOCKS + " blocks");
        }
        short next = (short) (blocks.stream().mapToInt(TrainingPlanBlock::getPosition).max().orElse(0) + 1);
        TrainingPlanBlock block = new TrainingPlanBlock(id, userId, this, next, kind);
        blocks.add(block);
        touch();
        return block;
    }

    /**
     * Un altro sport a blocchi (una corsa che diventa un nuoto): fra gli sport a blocchi soltanto, perche' la palestra ha
     * esercizi e non blocchi. Lasciando Hyrox le stazioni si tolgono, che sono solo sue, e così l'esercizio che un blocco nomina
     * (V251) passando a uno sport che non ne nomina.
     *
     * @throws IllegalArgumentException fra la palestra e un altro sport: il servizio lo impedisce prima
     */
    public void changeSport(SportType next) {
        if (next == sport) {
            return;
        }
        if (!sport.usesBlocks() || !next.usesBlocks()) {
            throw new IllegalArgumentException("a schedule changes sport only among the block sports");
        }
        if (sport == SportType.HYROX) {
            blocks.forEach(TrainingPlanBlock::forgetStation);
        }
        if (!TrainingPlanBlock.NAMES_AN_EXERCISE.contains(next)) {
            blocks.forEach(TrainingPlanBlock::forgetExercise);
        }
        if (next != SportType.OTHER) {
            sportName = null;
            blocks.forEach(block -> block.tell(null, null));
        }
        sport = next;
        touch();
    }

    /** Il blocco con questo id, o vuoto quando non e' di questa scheda: il controllo dell'atleta, come per gli esercizi. */
    public java.util.Optional<TrainingPlanBlock> block(UUID blockId) {
        return blocks.stream().filter(block -> block.getId().equals(blockId)).findFirst();
    }

    /**
     * «Duplica» (26/10, Luca: «seleziono i primi blocchi lavoro+recupero e duplico 3 volte»): una copia di ogni blocco
     * scelto - il tipo, la misura, la stazione o l'esercizio, la misura del recupero e le serie con i loro recuperi - in fondo e nello stesso ordine della scheda, non
     * in quello in cui sono stati spuntati. Un id che la scheda non ha non si copia.
     *
     * @return quanti blocchi sono stati copiati
     * @throws IllegalStateException oltre {@link #MOST_BLOCKS}: il servizio rifiuta prima, con la frase
     */
    public int duplicate(java.util.Collection<UUID> picked, java.util.function.Supplier<UUID> ids) {
        List<TrainingPlanBlock> chosen = blocks.stream().filter(block -> picked.contains(block.getId())).toList();
        for (TrainingPlanBlock source : chosen) {
            TrainingPlanBlock copy = addBlock(ids.get(), source.getKind());
            copy.update(source.getKind(), source.getMeasure(), source.getStation(),
                    source.getSets().stream().map(TrainingPlanBlockSet::plan).toList(), ids);
            copy.name(source.getCatalogId());
            copy.tell(source.getTitle(), source.getHow());
            copy.time(source.getTiming());
            copy.measureRecoveryIn(source.getRecoveryMeasure());
        }
        return chosen.size();
    }

    /** Quanti dei blocchi spuntati sono di questa scheda: quanti «Duplica» ne aggiungerebbe. */
    public long countOf(java.util.Collection<UUID> picked) {
        return blocks.stream().filter(block -> picked.contains(block.getId())).count();
    }

    /** Toglie un blocco e rinumera gli altri, cosi' le posizioni restano da 1 a N (il {@code CHECK} arriva a 20). */
    public boolean removeBlock(UUID blockId) {
        boolean removed = blocks.removeIf(block -> block.getId().equals(blockId));
        if (removed) {
            renumberBlocks();
            touch();
        }
        return removed;
    }

    /** Sposta un blocco di un posto, su o giu'; al bordo non succede niente: le frecce di «Riordina» senza script. */
    public void moveBlock(UUID blockId, boolean up) {
        int here = -1;
        for (int at = 0; at < blocks.size(); at++) {
            if (blocks.get(at).getId().equals(blockId)) {
                here = at;
            }
        }
        int there = up ? here - 1 : here + 1;
        if (here < 0 || there < 0 || there >= blocks.size()) {
            return;
        }
        java.util.Collections.swap(blocks, here, there);
        renumberBlocks();
        touch();
    }

    /**
     * L'ordine di tutti i blocchi, come l'atleta l'ha lasciato trascinando la presa in «Riordina» (Luca, 09/10: «come gli
     * esercizi palestra»): la regola di {@link #reorderExercises}. Un id che non e' di questa scheda non conta, e i
     * blocchi che l'elenco non nomina restano dopo, nel loro ordine.
     */
    public void reorderBlocks(List<UUID> orderedIds) {
        java.util.Map<UUID, Integer> order = new java.util.HashMap<>();
        for (int i = 0; i < orderedIds.size(); i++) {
            order.putIfAbsent(orderedIds.get(i), i);
        }
        blocks.sort(java.util.Comparator.comparingInt(block -> order.getOrDefault(block.getId(), Integer.MAX_VALUE)));
        renumberBlocks();
        touch();
    }

    private void renumberBlocks() {
        for (int at = 0; at < blocks.size(); at++) {
            blocks.get(at).moveTo((short) (at + 1));
        }
    }

    /**
     * Removes an exercise of this plan, and its sets with it.
     *
     * <p>Takes the id rather than the object because that is what arrives from a form, and matching
     * it against this plan's own list is the ownership check: an id belonging to someone else's
     * schedule is simply not found here.
     *
     * @return whether anything was removed
     */
    public boolean removeExercise(UUID exerciseId) {
        boolean removed = exercises.removeIf(exercise -> exercise.getId().equals(exerciseId));
        if (removed) {
            touch();
        }
        return removed;
    }

    /** The exercise with this id, or empty when it is not part of this plan — the tenant check. */
    public java.util.Optional<TrainingPlanExercise> exercise(UUID exerciseId) {
        return exercises.stream().filter(e -> e.getId().equals(exerciseId)).findFirst();
    }

    /** How many sets this template holds in total, across every exercise — for the library card. */
    public long totalSets() {
        return exercises.stream().mapToLong(e -> e.getSets().size()).sum();
    }

    public void rename(String name) {
        this.name = name;
        touch();
    }

    /** Records that something below changed, so the aggregate has one honest modification time. */
    public void touch() {
        this.updatedAt = Instant.now();
    }

    private short nextPosition() {
        // Parenthesised: the cast binds tighter than the addition, so without them the result is
        // an int again and the compiler rejects it.
        return (short) (exercises.stream()
                .mapToInt(TrainingPlanExercise::getPosition)
                .max().orElse(0) + 1);
    }

    /**
     * Rewrites positions from one complete, ownership-checked order.
     *
     * <p>"La progressione nelle schede è importante": a schedule is a sequence, not a set -
     * riscaldamento first, the heavy compound while there is something left, the isolation at the
     * end. A new exercise is appended, which is right, and the page lets it be dragged to where it
     * belongs; the order arrives here whole, with the rest of the schedule, when it is saved.
     *
     * <p>Unknown ids are ignored; rows not named stay after the named rows.
     */
    public void reorderExercises(List<UUID> orderedIds) {
        java.util.Map<UUID, Integer> order = new java.util.HashMap<>();
        for (int i = 0; i < orderedIds.size(); i++) {
            order.putIfAbsent(orderedIds.get(i), i);
        }
        exercises.sort(java.util.Comparator.comparingInt(
                item -> order.getOrDefault(item.getId(), Integer.MAX_VALUE)));
        for (int i = 0; i < exercises.size(); i++) {
            exercises.get(i).moveTo((short) (i + 1));
        }
        touch();
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    /**
     * Letto solo da {@code TrainingPlanTest}, che guarda una modifica a un esercizio arrivare fino
     * alla scheda. L'uso vero è nel database: {@code updatedAt} decide l'ordine dell'elenco a parità
     * di posizione ({@link app.myono.repository.TrainingPlanRepository}), e lì Java non lo rilegge.
     */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * Gli esercizi, in sola lettura: la lista è mappata con {@code orphanRemoval}, e una riga tolta da fuori sarebbe una riga
     * cancellata al commit. La cambiano solo i metodi di questa classe ({@code AChildListIsReadOnlyOutsideItsEntityTest}).
     */
    public List<TrainingPlanExercise> getExercises() {
        return java.util.Collections.unmodifiableList(exercises);
    }

    public SportType getSport() {
        return sport;
    }

    public String getSportName() {
        return sportName;
    }

    /** Names the sport of an {@link SportType#OTHER} card; on any other card the name is dropped (V285 refuses it). */
    public void nameTheSport(String name) {
        String clean = name == null ? null : name.strip();
        sportName = sport == SportType.OTHER && clean != null && !clean.isEmpty()
                ? clean.substring(0, Math.min(clean.length(), app.myono.dto.TextLimits.OTHER_SPORT_NAME)) : null;
        touch();
    }

    /**
     * I blocchi, in sola lettura: la lista è mappata con {@code orphanRemoval}, e una riga tolta da fuori sarebbe una riga
     * cancellata al commit. La cambiano solo i metodi di questa classe ({@code AChildListIsReadOnlyOutsideItsEntityTest}).
     */
    public List<TrainingPlanBlock> getBlocks() {
        return java.util.Collections.unmodifiableList(blocks);
    }
}
