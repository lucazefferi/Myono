package app.koraei.model;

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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One day of a routine — "Push", "Day 1", "Gambe" — and the exercises in it. */
@Entity
@Table(name = "training_plan_days")
public class TrainingPlanDay {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false, updatable = false)
    private TrainingPlan plan;

    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @OneToMany(mappedBy = "day", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    private List<TrainingPlanExercise> exercises = new ArrayList<>();

    protected TrainingPlanDay() {
        // for JPA
    }

    TrainingPlanDay(UUID id, TrainingPlan plan, short position, String name) {
        this.id = id;
        this.plan = plan;
        this.position = position;
        this.name = name;
    }

    /** Appends an exercise at the end of this day. */
    public TrainingPlanExercise addExercise(UUID id, String name, Short sets, String reps,
            Short restSeconds, String notes) {
        TrainingPlanExercise exercise =
                new TrainingPlanExercise(id, this, nextPosition(), name, sets, reps, restSeconds, notes);
        exercises.add(exercise);
        plan.touch();
        return exercise;
    }

    /**
     * Removes an exercise of this day.
     *
     * <p>As with days on the plan, matching the id against this day's own list is what makes the
     * ownership check impossible to skip: an id from another athlete's routine is not in here.
     *
     * @return whether anything was removed
     */
    public boolean removeExercise(UUID exerciseId) {
        boolean removed = exercises.removeIf(exercise -> exercise.getId().equals(exerciseId));
        if (removed) {
            plan.touch();
        }
        return removed;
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

    public short getPosition() {
        return position;
    }

    public String getName() {
        return name;
    }

    public List<TrainingPlanExercise> getExercises() {
        return exercises;
    }
}
