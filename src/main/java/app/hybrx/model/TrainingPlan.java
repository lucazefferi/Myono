package app.hybrx.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;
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
 */
@Entity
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
     * Perché questa scheda, quando l'ha scritta Hybrx: due o tre frasi. Null su tutte le altre —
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
     */
    @Column(name = "position", nullable = false)
    private short position;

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

    protected TrainingPlan() {
        // for JPA
    }

    public TrainingPlan(UUID id, UUID userId, String name) {
        this.id = id;
        this.userId = userId;
        this.name = name;
    }

    /** Appends an exercise, numbering it so the order never depends on the database. */
    public TrainingPlanExercise addExercise(UUID id, String name, String notes) {
        TrainingPlanExercise exercise = new TrainingPlanExercise(id, this, nextPosition(), name, notes);
        exercises.add(exercise);
        touch();
        return exercise;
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

    /**
     * Moves one exercise one place up or down the schedule.
     *
     * <p>"La progressione nelle schede è importante": a schedule is a sequence, not a set — riscaldamento
     * first, the heavy compound while there is something left, the isolation at the end. A new
     * exercise is appended, which is right, and it then has to be possible to put it where it
     * belongs.
     *
     * <p>Swaps the two positions rather than renumbering the list. It is the smallest write that
     * says the truth, it cannot renumber anything it was not asked about, and the ownership check is
     * the same as everywhere else here: an id that is not in this plan's own list is simply not
     * found.
     *
     * <p>At the end of the list in the direction asked for, nothing happens — deliberately not an
     * error: pressing "up" on the first exercise is a normal thing to do with a thumb, and the page
     * coming back unchanged is the right answer to it.
     *
     * @return whether anything moved
     */
    public boolean moveExercise(UUID exerciseId, boolean up) {
        int here = -1;
        for (int i = 0; i < exercises.size(); i++) {
            if (exercises.get(i).getId().equals(exerciseId)) {
                here = i;
                break;
            }
        }
        int there = up ? here - 1 : here + 1;
        if (here < 0 || there < 0 || there >= exercises.size()) {
            return false;
        }
        TrainingPlanExercise moving = exercises.get(here);
        TrainingPlanExercise other = exercises.get(there);
        short position = moving.getPosition();
        moving.moveTo(other.getPosition());
        other.moveTo(position);
        // La lista in memoria segue le posizioni: senza, la pagina che risponde a questa richiesta
        // mostrerebbe ancora l'ordine di prima, e sembrerebbe che il bottone non abbia fatto niente.
        exercises.set(here, other);
        exercises.set(there, moving);
        touch();
        return true;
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
     * Unknown ids are ignored; rows not named stay after the named rows.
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

    public UUID getUserId() {
        return userId;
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

    public short getPosition() {
        return position;
    }

    public void setPosition(short position) {
        this.position = position;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<TrainingPlanExercise> getExercises() {
        return exercises;
    }
}
