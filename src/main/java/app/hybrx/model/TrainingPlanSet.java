package app.hybrx.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;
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
 * <p>Carries no record of whether it was done. That used to live here (V11), as a tick made during
 * the workout; V12 moved it to {@code workout_set_logs}, a snapshot made when the athlete presses
 * "Esegui", because a real per-session log is what deviation and history need and a boolean here
 * cannot give either: only one workout's tick fits in one row, and it says nothing about what was
 * actually lifted when the numbers differ from the plan.
 *
 * <p><b>{@code @DynamicUpdate}</b> (05/10): la serie la scrivono la carta della scheda, che si salva a ogni
 * campo lasciato, e la fine di un allenamento, che vi riporta i carichi; ognuno scrive le colonne che cambia.
 */
@Entity
@DynamicUpdate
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

    /** The longer end of a rest written as a range, «90/120» (V191, 01/11); null for one rest. */
    @Column(name = "rest_up_to_seconds")
    private Short restUpToSeconds;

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

    TrainingPlanSet(UUID id, TrainingPlanExercise exercise, short position, String reps,
            BigDecimal weightKg, Short restSeconds, Short restUpToSeconds) {
        this(id, exercise, position, reps, weightKg, restSeconds);
        this.restUpToSeconds = upToOf(restSeconds, restUpToSeconds);
    }

    /**
     * Changes what this set asks for.
     *
     * <p>Its absence is the reason "the changes I make to a schedule are not saved" was a real
     * complaint rather than a misunderstanding: the only way to correct a weight was to delete the
     * set and add another, which sends it to the bottom of the exercise and loses its place in the
     * order the athlete works through.
     *
     * <p>Every field is optional, here as in the constructor — a schedule half written down is
     * still a schedule, and clearing a weight has to be possible for someone who has decided to go
     * by feel.
     */
    public void update(String reps, BigDecimal weightKg, Short restSeconds) {
        // Chi non scrive un intervallo (i carichi che una seduta riporta, la scala di un carico) non lo cancella: lo tiene
        // finché il recupero resta quello da cui parte. Un recupero nuovo, scritto da solo, è un recupero solo.
        update(reps, weightKg, restSeconds,
                java.util.Objects.equals(restSeconds, this.restSeconds) ? restUpToSeconds : null);
    }

    /** Changes what this set asks for, with a rest that can be a range: «90/120» is 90 up to 120. */
    public void update(String reps, BigDecimal weightKg, Short restSeconds, Short restUpToSeconds) {
        this.reps = reps;
        this.weightKg = weightKg;
        this.restSeconds = restSeconds;
        this.restUpToSeconds = upToOf(restSeconds, restUpToSeconds);
        exercise.touchPlan();
    }

    /** The column's {@code CHECK}: a longer end only above a rest, and longer than it. */
    private static Short upToOf(Short from, Short upTo) {
        return from == null || upTo == null || upTo <= from ? null : upTo;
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

    public Short getRestUpToSeconds() {
        return restUpToSeconds;
    }
}
