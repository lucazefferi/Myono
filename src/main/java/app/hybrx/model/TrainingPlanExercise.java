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
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One exercise of a schedule — "Panca piana" — and the sets it is made of. */
@Entity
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

    /** Free text. No catalogue to pick from: an athlete's own wording is the wording they read. */
    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "notes", length = 300)
    private String notes;

    /**
     * The increment the coach will suggest adding to this exercise's load the next time the schedule
     * is run, or null when no increase is due.
     *
     * <p>Written when a workout is finished, from the progression of past runs, so it is ready and
     * costs the next execution nothing (see {@link LoadProgression}). A step rather than an absolute
     * target, so it stays right even if the athlete edits the load by hand in between.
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

    /** Renames the exercise and rewrites its note. Both may be blank; neither may be dropped. */
    public void update(String name, String notes) {
        this.name = name;
        this.notes = notes;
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

    /** Where this exercise sits in the schedule. Only {@link TrainingPlan#moveExercise} writes it. */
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
