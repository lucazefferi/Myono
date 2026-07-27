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
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * One exercise as it was trained in one session — "Panca piana", today — and the sets logged
 * under it.
 *
 * <p>Holds the athlete's free-text note for this exercise and the coach's cached feedback on its
 * deviations, and is the parent of its {@link WorkoutSetLog}s: a session's sets are always read
 * grouped by exercise, and grouping them through a foreign key nobody joins on would be the same
 * tree with an extra table.
 *
 * <p>{@code planExerciseId} and {@code exerciseName} are kept even though the template it came from
 * may later be renamed or removed (the column is {@code ON DELETE SET NULL}): the name is a
 * snapshot, taken once, precisely so this session keeps saying what was actually trained that day.
 */
@Entity
@Table(name = "workout_exercise_notes")
public class WorkoutExerciseLog {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false, updatable = false)
    private WorkoutSession session;

    @Column(name = "plan_exercise_id", updatable = false)
    private UUID planExerciseId;

    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "exercise_name", nullable = false, length = 120)
    private String exerciseName;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "ai_feedback")
    private String aiFeedback;

    @OneToMany(mappedBy = "exerciseLog", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    private List<WorkoutSetLog> sets = new ArrayList<>();

    protected WorkoutExerciseLog() {
        // for JPA
    }

    WorkoutExerciseLog(UUID id, WorkoutSession session, UUID planExerciseId, short position,
            String exerciseName) {
        this.id = id;
        this.session = session;
        this.planExerciseId = planExerciseId;
        this.position = position;
        this.exerciseName = exerciseName;
    }

    /** Appends one logged set, copied from the matching template set. */
    public WorkoutSetLog addSet(UUID id, String reps, BigDecimal weightKg, Short restSeconds) {
        WorkoutSetLog set = new WorkoutSetLog(id, this, nextPosition(), reps, weightKg, restSeconds);
        sets.add(set);
        return set;
    }

    private short nextPosition() {
        return (short) (sets.stream().mapToInt(WorkoutSetLog::getPosition).max().orElse(0) + 1);
    }

    /** The set logged at this id, or empty when it belongs to a different exercise. */
    public Optional<WorkoutSetLog> set(UUID setLogId) {
        return sets.stream().filter(s -> s.getId().equals(setLogId)).findFirst();
    }

    /** Whether any set of this exercise was actually done differently from what was planned. */
    public boolean hasDeviation() {
        return sets.stream().anyMatch(WorkoutSetLog::isDeviated);
    }

    public void updateNote(String note) {
        this.note = note;
    }

    /** Stores the coach's cached comment on this exercise's deviations. */
    public void recordFeedback(String feedback) {
        this.aiFeedback = feedback;
    }

    public UUID getId() {
        return id;
    }

    public UUID getPlanExerciseId() {
        return planExerciseId;
    }

    public short getPosition() {
        return position;
    }

    public String getExerciseName() {
        return exerciseName;
    }

    public String getNote() {
        return note;
    }

    public String getAiFeedback() {
        return aiFeedback;
    }

    public List<WorkoutSetLog> getSets() {
        return sets;
    }
}
