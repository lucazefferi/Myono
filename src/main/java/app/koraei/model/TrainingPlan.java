package app.koraei.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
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

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    /**
     * Cascade and orphan removal, so deleting a day takes its exercises with it without a second
     * statement anyone could forget. Eager because a plan is never useful without its days and is
     * always rendered whole — a lazy list here would only produce a lazy-loading error the moment
     * the template touched it, {@code open-in-view} being off.
     */
    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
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

    /** The exercise with this id, or empty when it is not part of this plan — the tenant check. */
    public java.util.Optional<TrainingPlanExercise> exercise(UUID exerciseId) {
        return exercises.stream().filter(e -> e.getId().equals(exerciseId)).findFirst();
    }

    /**
     * Unticks every set.
     *
     * <p>The counterpart to ticking on a template: without it, last week's workout is still marked
     * done when the athlete opens the schedule for this week's.
     */
    public void clearTicks() {
        exercises.forEach(TrainingPlanExercise::clearTicks);
        touch();
    }

    /** How many sets are ticked, and how many there are, for the progress line on the card. */
    public long completedSets() {
        return exercises.stream().flatMap(e -> e.getSets().stream())
                .filter(TrainingPlanSet::isCompleted).count();
    }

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

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<TrainingPlanExercise> getExercises() {
        return exercises;
    }
}
