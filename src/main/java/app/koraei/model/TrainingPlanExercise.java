package app.koraei.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * One line of a routine: "Panca piana — 4 × 8, 90s".
 *
 * <p>{@code reps} is text, not a number. Real schedules say "8-10", "max", "30s per side", and an
 * integer column would force the athlete to round their coach's instruction into something it did
 * not say. Nothing does arithmetic on it, so nothing is lost by keeping the words.
 */
@Entity
@Table(name = "training_plan_exercises")
public class TrainingPlanExercise {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "day_id", nullable = false, updatable = false)
    private TrainingPlanDay day;

    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "sets")
    private Short sets;

    @Column(name = "reps", length = 20)
    private String reps;

    @Column(name = "rest_seconds")
    private Short restSeconds;

    @Column(name = "notes", length = 300)
    private String notes;

    protected TrainingPlanExercise() {
        // for JPA
    }

    TrainingPlanExercise(UUID id, TrainingPlanDay day, short position, String name, Short sets,
            String reps, Short restSeconds, String notes) {
        this.id = id;
        this.day = day;
        this.position = position;
        this.name = name;
        this.sets = sets;
        this.reps = reps;
        this.restSeconds = restSeconds;
        this.notes = notes;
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

    public Short getSets() {
        return sets;
    }

    public String getReps() {
        return reps;
    }

    public Short getRestSeconds() {
        return restSeconds;
    }

    public String getNotes() {
        return notes;
    }
}
