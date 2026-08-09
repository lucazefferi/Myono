package app.koraei.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    /**
     * A ceiling on stored workouts per athlete.
     *
     * <p>Five hundred is roughly two years for someone in the gym four or five times a week, so it
     * is not a limit anybody trains into. Like {@code MAX_PLANS_PER_USER} it is not a product
     * opinion — it is the only thing standing between a stuck form-resubmit, or a script pressing
     * "Esegui" in a loop, and a table nobody is watching.
     */
    static final int MAX_SESSIONS_PER_USER = 500;

    private static final Logger log = LoggerFactory.getLogger(WorkoutSessionService.class);

    private final WorkoutSessionRepository sessions;
    private final TrainingPlanRepository plans;
    private final IdGenerator ids;
    private final GymCoachService coach;
    private final InAppWorkoutHistory history;
    private final AthleteClock clock;

    public WorkoutSessionService(
            WorkoutSessionRepository sessions,
            TrainingPlanRepository plans,
            IdGenerator ids,
            GymCoachService coach,
            InAppWorkoutHistory history,
            AthleteClock clock) {
        this.sessions = sessions;
        this.plans = plans;
        this.ids = ids;
        this.coach = coach;
        this.history = history;
        this.clock = clock;
    }

    /**
     * How far back a session may be moved.
     *
     * <p>Correcting yesterday's date is the case this exists for; a session moved two years back is
     * either a typo or an attempt to rewrite a history the figures are built on. A year is generous
     * for the first and refuses the second, and the number is here rather than in the controller
     * because it is a rule about training, not about a form.
     */
    private static final java.time.Period FURTHEST_BACK = java.time.Period.ofYears(1);

    /** Whether a corrected moment is one this application will store. */
    private static boolean isPlausible(java.time.LocalDateTime when, java.time.ZoneId zone) {
        java.time.ZonedDateTime moment = when.atZone(zone);
        java.time.ZonedDateTime now = java.time.ZonedDateTime.now(zone);
        return !moment.isAfter(now) && !moment.isBefore(now.minus(FURTHEST_BACK));
    }

    /**
     * Corrects when a session happened.
     *
     * <p>The gap that made this necessary: the start was stamped when the athlete pressed the
     * button, which is right for training tracked live and wrong for training written up
     * afterwards. A Friday gym session logged on the Sunday landed in Sunday's week, Sunday's
     * volume, Sunday's readiness figure and every sentence the coach built on them.
     *
     * <p>Interpreted in the athlete's own zone: they type "venerdì alle 18:30", which is a wall
     * clock, and the same wall clock is a different instant in Rome and in Denver.
     *
     * <p>Refused rather than clamped when the moment is in the future or further back than
     * {@link #FURTHEST_BACK}. Clamping would silently store a date nobody chose, and this is the
     * field everything else is computed from.
     *
     * @return true when the session moved; false when it is not this athlete's, or the moment is
     *     one this refuses
     */
    @Transactional
    public boolean moveTo(UUID userId, UUID sessionId, java.time.LocalDateTime when) {
        if (when == null) {
            return false;
        }
        java.time.ZoneId zone = clock.zoneOf(userId);
        if (!isPlausible(when, zone)) {
            return false;
        }
        java.time.Instant moment = when.atZone(zone).toInstant();
        return sessions.findByIdAndUserId(sessionId, userId).map(session -> {
            session.moveTo(moment);
            // The activity built from this session has to move with it, or the same training shows
            // two different dates on two screens - which reads as two workouts.
            history.moveTo(userId, session);
            log.info("Moved workout session {} for user {}", sessionId, userId);
            return true;
        }).orElse(false);
    }

    /**
     * "Esegui Scheda": snapshots the template into a fresh log the athlete can track against.
     *
     * @return the new session's id, or empty when the schedule does not belong to this athlete
     */
    @Transactional
    public Optional<UUID> start(UUID userId, UUID planId) {
        return plans.findByIdAndUserId(planId, userId).map(plan -> {
            makeRoom(userId);
            WorkoutSession session = new WorkoutSession(ids.newId(), userId, plan.getId(), plan.getName());
            copyInto(session, plan);
            sessions.save(session);
            return session.getId();
        });
    }

    /**
     * Drops the oldest workouts so the new one fits under {@link #MAX_SESSIONS_PER_USER}.
     *
     * <p>A rolling register: past five hundred, starting the 501st retires the first. The
     * alternative — refusing to start — would block today's training because of a workout from two
     * years ago, which is the wrong way round for a limit that exists to bound a table rather than
     * to ration anything.
     *
     * <p>Oldest by {@code startedAt}, whether finished or not. Pruning only finished ones sounds
     * kinder and defeats the purpose: the case this cap is for is a loop pressing "Esegui", and
     * every session it creates is unfinished, so there would be nothing eligible to retire and the
     * table would grow anyway. An unfinished workout old enough to be the oldest of five hundred
     * was abandoned, not in progress — the one being tracked right now is always the newest.
     */
    private void makeRoom(UUID userId) {
        long stored = sessions.countByUserId(userId);
        if (stored < MAX_SESSIONS_PER_USER) {
            return;
        }
        int excess = (int) (stored - MAX_SESSIONS_PER_USER + 1);
        List<WorkoutSession> oldest =
                sessions.findByUserIdOrderByStartedAtAsc(userId, PageRequest.of(0, excess));
        sessions.deleteAll(oldest);
        // Their rows in the activity history go too, for the same reason a hand deletion takes
        // one: a history entry whose workout has been retired links to nothing.
        oldest.forEach(session -> history.forget(userId, session.getId()));
        log.info("User {} is at the workout ceiling ({}); retired the {} oldest",
                userId, MAX_SESSIONS_PER_USER, oldest.size());
    }

    private void copyInto(WorkoutSession session, TrainingPlan plan) {
        plan.getExercises().forEach(exercise -> {
            WorkoutExerciseLog exerciseLog =
                    session.addExercise(ids.newId(), exercise.getId(), exercise.getName());
            exercise.getSets().forEach(set ->
                    exerciseLog.addSet(ids.newId(), set.getReps(), set.getWeightKg(), set.getRestSeconds()));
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

    /**
     * Deletes one logged workout, and everything logged under it.
     *
     * <p>A session started by mistake, or a schedule pressed twice, is noise in a history the coach
     * reads — and an athlete who cannot remove it learns to distrust the whole list.
     *
     * <p>The cascade is not written here and that is deliberate: {@code WorkoutSession} owns its
     * exercises with {@code cascade = ALL, orphanRemoval = true}, each exercise owns its sets the
     * same way, and both foreign keys are {@code ON DELETE CASCADE} in the schema. Deleting the root
     * is therefore complete by construction, at both levels — a hand-written "delete the sets, then
     * the exercises, then the session" would be a third place to keep in step with the other two.
     *
     * <p>Found by {@code (id, userId)}, so somebody else's id simply is not there. Nothing is
     * thrown for an unknown one either: a page left open whose Delete refers to a workout already
     * gone should do nothing, not show a stack trace.
     *
     * @return whether anything was deleted
     */
    @Transactional
    public boolean delete(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).map(session -> {
            sessions.delete(session);
            // And its row in the activity history, which would otherwise be a link to a workout
            // that no longer exists.
            history.forget(userId, sessionId);
            log.info("Workout session {} deleted for user {}", sessionId, userId);
            return true;
        }).orElse(false);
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
            // Into the one history, before the coach is asked anything. The workout must reach the
            // dashboard whether or not the provider answers - a workout that only appears when the
            // AI is available is a workout the athlete cannot rely on having recorded.
            history.record(userId, session);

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
