package app.koraei.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.GymCoachReply;
import app.koraei.dto.WorkoutExerciseLogView;
import app.koraei.dto.WorkoutSessionSummary;
import app.koraei.dto.WorkoutSessionView;
import app.koraei.dto.WorkoutSetLogView;
import app.koraei.model.TrainingPlan;
import app.koraei.model.WorkoutExerciseLog;
import app.koraei.model.WorkoutSession;
import app.koraei.model.WorkoutSetLog;
import app.koraei.repository.TrainingPlanRepository;
import app.koraei.repository.WorkoutSessionRepository;
import app.koraei.util.IdGenerator;

/**
 * A workout from "Esegui Scheda" to "Termina Allenamento": start it, log against it, close it.
 *
 * <p>Every method starts from a session belonging to the caller, found by {@code (id, userId)}.
 * Exercise logs and set logs are then reached inside that object, so an id from somebody else's
 * workout simply is not there and the operation does nothing (spec §7.6) — the same isolation
 * {@code TrainingPlanService} gets from being one aggregate.
 *
 * <p>Once a session is finished it is read-only here: every write method below is a no-op against
 * a finished session, because the tracker's job — logging a set in real time — is over, and the
 * finished recap must keep saying what actually happened during the workout, not what someone
 * changed on the page afterwards.
 */
@Service
public class WorkoutSessionService {

    /** How many workouts one page of the history holds. */
    public static final int PAGE_SIZE = 30;

    /** How many the dashboard shows before sending the athlete to the full history. */
    public static final int RECENT_ON_DASHBOARD = 3;

    private final WorkoutSessionRepository sessions;
    private final TrainingPlanRepository plans;
    private final IdGenerator ids;
    private final GymCoachService coach;

    public WorkoutSessionService(
            WorkoutSessionRepository sessions,
            TrainingPlanRepository plans,
            IdGenerator ids,
            GymCoachService coach) {
        this.sessions = sessions;
        this.plans = plans;
        this.ids = ids;
        this.coach = coach;
    }

    /**
     * "Esegui Scheda": snapshots the template into a fresh log the athlete can track against.
     *
     * @return the new session's id, or empty when the schedule does not belong to this athlete
     */
    @Transactional
    public Optional<UUID> start(UUID userId, UUID planId) {
        return plans.findByIdAndUserId(planId, userId).map(plan -> {
            WorkoutSession session = new WorkoutSession(ids.newId(), userId, plan.getId(), plan.getName());
            copyInto(session, plan);
            sessions.save(session);
            return session.getId();
        });
    }

    private void copyInto(WorkoutSession session, TrainingPlan plan) {
        plan.getExercises().forEach(exercise -> {
            WorkoutExerciseLog log = session.addExercise(ids.newId(), exercise.getId(), exercise.getName());
            exercise.getSets().forEach(set ->
                    log.addSet(ids.newId(), set.getReps(), set.getWeightKg(), set.getRestSeconds()));
        });
    }

    @Transactional(readOnly = true)
    public Optional<WorkoutSessionView> find(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).map(WorkoutSessionService::toView);
    }

    /**
     * The athlete's logged workouts, newest first — the history page.
     *
     * <p>Paged rather than unbounded. Someone training four times a week has two hundred of these
     * after a year, and a list page has no business loading a year of set logs to draw thirty rows.
     */
    @Transactional(readOnly = true)
    public List<WorkoutSessionSummary> history(UUID userId, int page) {
        return sessions.findByUserIdOrderByStartedAtDesc(
                        userId, PageRequest.of(Math.max(page, 0), PAGE_SIZE))
                .stream().map(WorkoutSessionService::toSummary).toList();
    }

    /** The most recent few, for the dashboard card. */
    @Transactional(readOnly = true)
    public List<WorkoutSessionSummary> recent(UUID userId) {
        return sessions.findByUserIdOrderByStartedAtDesc(userId, PageRequest.of(0, RECENT_ON_DASHBOARD))
                .stream().map(WorkoutSessionService::toSummary).toList();
    }

    /** How many there are in total, so the history knows whether there is another page. */
    @Transactional(readOnly = true)
    public long count(UUID userId) {
        return sessions.countByUserId(userId);
    }

    /** Updates what the athlete actually did for one set. No-op once the workout is finished. */
    @Transactional
    public void updateSet(UUID userId, UUID sessionId, UUID exerciseLogId, UUID setLogId,
            String reps, BigDecimal weightKg, Short restSeconds) {
        withOpenExercise(userId, sessionId, exerciseLogId,
                exercise -> exercise.set(setLogId).ifPresent(set -> set.update(reps, weightKg, restSeconds)));
    }

    /** Ticks or unticks one logged set. No-op once the workout is finished. */
    @Transactional
    public void toggleSet(UUID userId, UUID sessionId, UUID exerciseLogId, UUID setLogId) {
        withOpenExercise(userId, sessionId, exerciseLogId,
                exercise -> exercise.set(setLogId).ifPresent(set -> set.toggle()));
    }

    /** Saves the athlete's free-text note for one exercise. No-op once the workout is finished. */
    @Transactional
    public void updateExerciseNote(UUID userId, UUID sessionId, UUID exerciseLogId, String note) {
        withOpenExercise(userId, sessionId, exerciseLogId, exercise -> exercise.updateNote(clean(note, 500)));
    }

    /** Saves the athlete's free-text note for the session as a whole. */
    @Transactional
    public void updateSessionNote(UUID userId, UUID sessionId, String notes) {
        sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .ifPresent(session -> session.updateNotes(clean(notes, 2000)));
    }

    /**
     * Asks the coach to comment on one exercise's deviations, and caches the answer.
     *
     * @return the comment, or empty when the exercise does not belong to this session
     */
    @Transactional
    public Optional<GymCoachReply> requestExerciseFeedback(UUID userId, UUID sessionId, UUID exerciseLogId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .flatMap(session -> session.exercise(exerciseLogId))
                .map(exercise -> {
                    GymCoachReply reply = coach.exerciseFeedback(userId, exercise);
                    if (reply.isAnswered()) {
                        exercise.recordFeedback(reply.safeHtml());
                    }
                    return reply;
                });
    }

    /**
     * "Termina Allenamento": closes the session and asks the coach for one closing analysis.
     *
     * <p>The session is marked finished regardless of whether the coach can answer — a provider
     * outage must not trap the athlete on a workout they are done with (spec §9.10).
     *
     * @return empty when the session does not belong to this athlete
     */
    @Transactional
    public Optional<GymCoachReply> finish(UUID userId, UUID sessionId, String notes) {
        return sessions.findByIdAndUserId(sessionId, userId).map(session -> {
            if (session.isFinished()) {
                return GymCoachReply.answered(session.getAiSummary());
            }
            session.updateNotes(clean(notes, 2000));
            session.finish();

            GymCoachReply reply = coach.sessionSummary(userId, session);
            if (reply.isAnswered()) {
                session.recordSummary(reply.safeHtml());
            }
            return reply;
        });
    }

    private void withOpenExercise(UUID userId, UUID sessionId, UUID exerciseLogId,
            Consumer<WorkoutExerciseLog> action) {
        sessions.findByIdAndUserId(sessionId, userId)
                .filter(session -> !session.isFinished())
                .flatMap(session -> session.exercise(exerciseLogId))
                .ifPresent(action);
    }

    private static String clean(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }

    private static WorkoutSessionSummary toSummary(WorkoutSession session) {
        return new WorkoutSessionSummary(session.getId(), session.getPlanName(),
                session.getStartedAt(), session.getFinishedAt(),
                session.completedSets(), session.totalSets(), session.deviatedExerciseCount(),
                session.getNotes() != null && !session.getNotes().isBlank());
    }

    private static WorkoutSessionView toView(WorkoutSession session) {
        return new WorkoutSessionView(session.getId(), session.getPlanId(), session.getPlanName(),
                session.getStartedAt(), session.getFinishedAt(), session.getNotes(), session.getAiSummary(),
                session.getExercises().stream().map(WorkoutSessionService::toView).toList());
    }

    private static WorkoutExerciseLogView toView(WorkoutExerciseLog exercise) {
        return new WorkoutExerciseLogView(exercise.getId(), exercise.getExerciseName(),
                exercise.getNote(), exercise.getAiFeedback(),
                exercise.getSets().stream().map(WorkoutSessionService::toView).toList());
    }

    private static WorkoutSetLogView toView(WorkoutSetLog set) {
        return new WorkoutSetLogView(set.getId(), set.getPosition(),
                set.getPlannedReps(), set.getPlannedWeightKg(), set.getPlannedRestSeconds(),
                set.getReps(), set.getWeightKg(), set.getRestSeconds(), set.isCompleted());
    }
}
