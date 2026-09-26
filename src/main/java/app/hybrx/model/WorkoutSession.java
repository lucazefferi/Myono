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
import java.util.Optional;
import java.util.UUID;

/**
 * One workout as it was actually trained, from "Esegui Scheda" to "Termina Allenamento".
 *
 * <p>Where a {@link TrainingPlan} is what the athlete intends to do, this is what happened: it has
 * a start time, may have an end time, and is never edited into a different shape after the fact —
 * only its logged sets, notes and tick marks change while it stays open.
 *
 * <p>One aggregate, same reasoning as {@code TrainingPlan}: exercises and sets have no repository
 * of their own and are reached only through the session, loaded by {@code (id, userId)}, so the
 * tenant is checked once at the root and everything below it is necessarily the caller's.
 *
 * <p>{@code planId} and {@code planName} point at the template this session was started from, but
 * {@code planId} is {@code ON DELETE SET NULL}: removing or renaming the plan afterwards must not
 * rewrite what this session says was followed that day.
 */
@Entity
@Table(name = "workout_sessions")
public class WorkoutSession {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "plan_id", updatable = false)
    private UUID planId;

    @Column(name = "plan_name", nullable = false, length = 120, updatable = false)
    private String planName;

    /**
     * When the training actually happened.
     *
     * <p>Defaulted to now, because most sessions are tracked while they are being done, and no
     * longer {@code updatable = false}. Reported: a Friday gym session logged on the Sunday was
     * recorded as Sunday's, because the only thing this could ever mean was "when the athlete
     * pressed start". There was no way to say otherwise, so the week, the volume, the readiness
     * figure and every sentence the coach wrote about them were all wrong together.
     *
     * <p>See {@link #moveTo(Instant)} for why moving it moves the finish with it.
     */
    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "finished_at")
    private Instant finishedAt;

    /**
     * How long the athlete says it lasted, in minutes, for a workout written up afterwards; null
     * when the clock is right (Davide, 25/09, S-080: «l'atleta scrive la durata totale, e la stima
     * parte da quella»). Written only while the session is open, read when it closes.
     */
    @Column(name = "stated_minutes")
    private Short statedMinutes;

    @Column(name = "notes", length = 2000)
    private String notes;

    @Column(name = "ai_summary")
    private String aiSummary;

    /**
     * Whether the athlete has answered "keep these exercises in the schedule?".
     *
     * <p>Stored rather than inferred, because "no, none of them" has to be recordable. Without it the
     * only way to tell an answered prompt from an unanswered one would be that the added exercises
     * are gone — which is true after keeping all of them and false after declining, so a workout
     * where the athlete said no would ask again on every visit, for ever.
     */
    @Column(name = "adoption_answered", nullable = false)
    private boolean adoptionAnswered;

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
    @OneToMany(mappedBy = "session", cascade = CascadeType.ALL, orphanRemoval = true,
            fetch = FetchType.EAGER)
    @OrderBy("position ASC")
    @BatchSize(size = 50)
    private List<WorkoutExerciseLog> exercises = new ArrayList<>();

    protected WorkoutSession() {
        // for JPA
    }

    public WorkoutSession(UUID id, UUID userId, UUID planId, String planName) {
        this.id = id;
        this.userId = userId;
        this.planId = planId;
        this.planName = planName;
    }

    /** Appends one exercise being tracked in this session, copied from a template exercise. */
    public WorkoutExerciseLog addExercise(UUID id, UUID planExerciseId, String exerciseName) {
        WorkoutExerciseLog exercise = new WorkoutExerciseLog(id, this, planExerciseId, nextPosition(), exerciseName);
        exercises.add(exercise);
        return exercise;
    }

    /** The exercise logged at this id, or empty when it belongs to a different session. */
    public Optional<WorkoutExerciseLog> exercise(UUID exerciseLogId) {
        return exercises.stream().filter(e -> e.getId().equals(exerciseLogId)).findFirst();
    }

    /**
     * Removes an exercise added during this workout.
     *
     * <p>Only an added one. A planned exercise stays even when it is skipped, because "planned and
     * not done" is information the coach reads and removing it would make a half-finished workout
     * look complete.
     */
    public boolean removeAddedExercise(UUID exerciseLogId) {
        return exercises.removeIf(exercise ->
                exercise.getId().equals(exerciseLogId) && exercise.isAddedDuringSession());
    }

    /** The exercises this workout gained that the schedule does not have, in order. */
    public List<WorkoutExerciseLog> addedExercises() {
        return exercises.stream().filter(WorkoutExerciseLog::isAddedDuringSession).toList();
    }

    /**
     * Whether to ask which added exercises to keep in the schedule.
     *
     * <p>Four conditions, and all four are needed. The workout has to be over, because the question
     * is about what it turned out to contain. There has to be something to offer. The athlete must
     * not have answered already — including by keeping every one of them, which empties the list above
     * and would otherwise be indistinguishable from having had none. And the schedule has to still be
     * there: deleted while the workout was open ({@code ON DELETE SET NULL}), the question was asked
     * anyway, and «Tieni quelli spuntati» kept nothing without saying so (26/09).
     */
    public boolean awaitingAdoption() {
        return isFinished() && planId != null && !adoptionAnswered && !addedExercises().isEmpty();
    }

    /** Records that the athlete has answered the "keep these?" prompt, either way. */
    public void adoptionAnswered() {
        this.adoptionAnswered = true;
    }

    /** Saves the athlete's own note on the session as a whole. */
    public void updateNotes(String notes) {
        this.notes = notes;
    }

    /** Stores the coach's cached analysis of the whole session. */
    public void recordSummary(String summary) {
        this.aiSummary = summary;
    }

    /** Closes the workout now. Idempotent: pressing "Termina" twice does not move the clock forward. */
    public void finish() {
        Instant now = Instant.now();
        finishAt(now, now);
    }

    /**
     * Closes the workout at {@code end}, or after the duration the athlete stated.
     *
     * <p>With a stated duration the session lasts exactly that from its start. When that would end
     * after {@code now} - written up right after training, without moving the start - the start
     * moves back instead, so it ends now: a workout finished in the future is one the rest of the
     * application would count as still going.
     *
     * @param end when it ended by the clock: now for "Termina", the last ticked set for one closed
     *            by itself
     */
    public void finishAt(Instant end, Instant now) {
        if (finishedAt != null) {
            return;
        }
        if (statedMinutes == null) {
            finishedAt = end;
            return;
        }
        java.time.Duration lasted = java.time.Duration.ofMinutes(statedMinutes);
        if (startedAt.plus(lasted).isAfter(now)) {
            startedAt = now.minus(lasted);
        }
        finishedAt = startedAt.plus(lasted);
    }

    /** The duration the athlete wrote; null clears it. Ignored once the workout is closed. */
    public void setStatedMinutes(Integer minutes) {
        if (finishedAt == null) {
            statedMinutes = minutes == null ? null : minutes.shortValue();
        }
    }

    public Integer getStatedMinutes() {
        return statedMinutes == null ? null : statedMinutes.intValue();
    }

    /** When the last set was ticked, or null when none carries a time. */
    public Instant lastTicked() {
        return exercises.stream().flatMap(e -> e.getSets().stream())
                .filter(WorkoutSetLog::isCompleted)
                .map(WorkoutSetLog::getCompletedAt)
                .filter(java.util.Objects::nonNull)
                .max(Instant::compareTo)
                .orElse(null);
    }

    public boolean isFinished() {
        return finishedAt != null;
    }

    /**
     * Moves this session to when it really happened, keeping how long it lasted.
     *
     * <p>The finish moves by the same amount as the start, and that is the whole design decision.
     * An athlete correcting the date is saying "this training happened on Friday", not "this
     * training lasted two days" - and duration is derived from the two timestamps, so moving only
     * the start would turn a ninety-minute session into a forty-eight-hour one, in the activity
     * history, in the calories, and in every figure built on them.
     *
     * <p>An unfinished session has no finish to move, which is correct: it is still running, and
     * it will be stamped when it ends.
     */
    public void moveTo(Instant newStart) {
        if (newStart == null) {
            return;
        }
        if (finishedAt != null) {
            finishedAt = finishedAt.plus(java.time.Duration.between(startedAt, newStart));
        }
        startedAt = newStart;
    }

    public long completedSets() {
        return exercises.stream().flatMap(e -> e.getSets().stream())
                .filter(WorkoutSetLog::isCompleted).count();
    }

    public long totalSets() {
        return exercises.stream().mapToLong(e -> e.getSets().size()).sum();
    }

    /** How many exercises had at least one set logged differently from the plan. */
    public long deviatedExerciseCount() {
        return exercises.stream().filter(WorkoutExerciseLog::hasDeviation).count();
    }

    private short nextPosition() {
        return (short) (exercises.stream()
                .mapToInt(WorkoutExerciseLog::getPosition)
                .max().orElse(0) + 1);
    }

    public UUID getId() {
        return id;
    }

    public UUID getPlanId() {
        return planId;
    }

    public String getPlanName() {
        return planName;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public String getNotes() {
        return notes;
    }

    public String getAiSummary() {
        return aiSummary;
    }

    public List<WorkoutExerciseLog> getExercises() {
        return exercises;
    }
}
