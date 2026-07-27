package app.koraei.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * One set: "8 reps at 10 kg, 90 seconds rest", and whether it has been done.
 *
 * <p>Its own row rather than a count on the exercise, because real schedules climb — 8 at 10 kg,
 * then 6 at 17, then 4 at 22, with the rest lengthening as the weight does. A single "3 × 6, 90s"
 * cannot say that, and averaging it away removes the part the athlete is following.
 *
 * <p>{@code reps} is text and {@code weightKg} is a number, on purpose. A weight is arithmetic:
 * compared, progressed, and 17.5 is ordinary. Reps are not — "8-10", "max" and "30s per side" all
 * appear in real plans, and nothing here ever adds them up.
 *
 * <p>{@code completed} is a tick made during the workout. It sits on the template, so it is still
 * there next week; the plan has an action to clear them all. Keeping a real log of every session is
 * a different feature, and one worth doing properly rather than early.
 */
@Entity
@Table(name = "training_plan_sets")
public class TrainingPlanSet {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exercise_id", nullable = false, updatable = false)
    private TrainingPlanExercise exercise;

    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "reps", length = 20)
    private String reps;

    @Column(name = "weight_kg", precision = 6, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "rest_seconds")
    private Short restSeconds;

    @Column(name = "completed", nullable = false)
    private boolean completed;

    protected TrainingPlanSet() {
        // for JPA
    }

    TrainingPlanSet(UUID id, TrainingPlanExercise exercise, short position, String reps,
            BigDecimal weightKg, Short restSeconds) {
        this.id = id;
        this.exercise = exercise;
        this.position = position;
        this.reps = reps;
        this.weightKg = weightKg;
        this.restSeconds = restSeconds;
    }

    /** Flips the tick. One action for both directions, because a mis-tap must be undoable. */
    public void toggle() {
        this.completed = !this.completed;
    }

    void clear() {
        this.completed = false;
    }

    public UUID getId() {
        return id;
    }

    public short getPosition() {
        return position;
    }

    public String getReps() {
        return reps;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public Short getRestSeconds() {
        return restSeconds;
    }

    public boolean isCompleted() {
        return completed;
    }
}
