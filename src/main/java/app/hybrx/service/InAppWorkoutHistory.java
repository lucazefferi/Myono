package app.hybrx.service;

import java.time.Duration;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.model.Activity;
import app.hybrx.model.SportType;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.util.IdGenerator;

/**
 * Puts a workout performed in the application into the same history as one that arrived from a
 * watch.
 *
 * <p>The companion activity remains a direct writer during the provider-contract transition. Its
 * move and delete operations already go through {@link ActivityService}, however, because a
 * session can share one canonical activity with a watch observation and must not erase it.
 */
@Service
public class InAppWorkoutHistory {

    private static final Logger log = LoggerFactory.getLogger(InAppWorkoutHistory.class);

    private final ActivityRepository activities;
    private final ActivityService activityService;
    private final UserService users;
    private final WorkoutEnergyEstimate energy;
    private final IdGenerator ids;
    private final ApplicationEventPublisher events;

    public InAppWorkoutHistory(ActivityRepository activities, ActivityService activityService,
            UserService users, WorkoutEnergyEstimate energy, IdGenerator ids,
            ApplicationEventPublisher events) {
        this.activities = activities;
        this.activityService = activityService;
        this.users = users;
        this.energy = energy;
        this.ids = ids;
        this.events = events;
    }

    /** Records a finished session in the activity history. */
    @Transactional
    public void record(UUID userId, WorkoutSession session) {
        if (session.getFinishedAt() == null) {
            return;
        }
        String externalId = session.getId().toString();
        if (activities.existsByUserIdAndSourceAndExternalId(
                userId, Activity.SOURCE_IN_APP, externalId)) {
            return;
        }

        Activity activity = new Activity(
                ids.newId(), userId, session.getStartedAt(), SportType.STRENGTH.id());
        activity.setSource(Activity.SOURCE_IN_APP);
        activity.setExternalId(externalId);
        activity.setTitle(session.getPlanName());

        int durationSeconds = (int) Duration.between(
                session.getStartedAt(), session.getFinishedAt()).toSeconds();
        if (durationSeconds > 0) {
            activity.setDurationSeconds(durationSeconds);
            // Dal lavoro fatto e non dai minuti d'orologio: serie spuntate, carichi, e il battito
            // stimato, perche' una seduta fatta qui non ne ha uno misurato. La stima e' in calorie
            // attive; si salva TOTALE, attive piu' il riposo dei suoi minuti, come le salva un
            // orologio - una colonna sola con un significato solo (RestingMetabolism). Se poi arriva
            // lo stesso allenamento da un orologio con le sue calorie, quelle prendono il posto di
            // queste (DuplicateWorkoutMerge): misurato batte stimato.
            AthleteProfile profile = profileOf(userId);
            Integer active = energy.estimateGymKcal(session, durationSeconds, null,
                    athleteOf(profile, session));
            activity.setCalories(RestingMetabolism.totalKcal(active, durationSeconds, profile));
        }

        activities.save(activity);
        events.publishEvent(new ActivityImportedEvent(userId, activity.getId()));
        log.info("Recorded in-app workout {} in the activity history for user {}",
                session.getId(), userId);
    }

    /**
     * Moves the in-app observation. The canonical timestamp changes only when this source currently
     * owns the displayed activity identity; a watch-owned timestamp is left intact.
     */
    @Transactional
    public void moveTo(UUID userId, WorkoutSession session) {
        if (activityService.moveFromSource(userId, Activity.SOURCE_IN_APP,
                session.getId().toString(), session.getStartedAt())) {
            log.info("Moved the activity source for in-app workout {} to {}",
                    session.getId(), session.getStartedAt());
        }
    }

    /**
     * Removes only the in-app observation. The canonical activity survives when a watch provider
     * also recorded the same workout; the service publishes the correct changed/removed event.
     */
    @Transactional
    public void forget(UUID userId, UUID sessionId) {
        if (activityService.deleteFromSource(
                userId, Activity.SOURCE_IN_APP, sessionId.toString())) {
            log.info("Removed the in-app source for workout {} of user {}", sessionId, userId);
        }
    }

    /** Peso, eta', sesso e massimo: quello che la stima usa, e nient'altro del profilo. */
    private static WorkoutEnergyEstimate.Athlete athleteOf(AthleteProfile profile,
            WorkoutSession session) {
        if (profile == null) {
            return null;
        }
        Integer age = profile.birthDate() == null ? null
                : java.time.Period.between(profile.birthDate(),
                        session.getStartedAt().atZone(java.time.ZoneOffset.UTC).toLocalDate())
                        .getYears();
        return new WorkoutEnergyEstimate.Athlete(profile.weightKg(), age, profile.sex(),
                profile.effectiveMaxHr());
    }

    private AthleteProfile profileOf(UUID userId) {
        try {
            return users.getProfile(userId);
        } catch (RuntimeException e) {
            // A missing profile is not a reason to lose the workout. Without a weight there is no
            // calorie estimate, which is the honest outcome anyway.
            return null;
        }
    }
}
