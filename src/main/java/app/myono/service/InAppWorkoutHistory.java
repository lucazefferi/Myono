package app.myono.service;

import java.time.Duration;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteProfile;
import app.myono.dto.NewActivity;
import app.myono.event.ActivityChangedEvent;
import app.myono.event.ActivityImportedEvent;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.model.WorkoutSession;
import app.myono.repository.ActivityRepository;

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
    private final ApplicationEventPublisher events;
    private final ManualEffort effort;
    private final NamedSports namedSports;

    public InAppWorkoutHistory(ActivityRepository activities, ActivityService activityService,
            UserService users, WorkoutEnergyEstimate energy,
            ApplicationEventPublisher events, ManualEffort effort, NamedSports namedSports) {
        this.namedSports = namedSports;
        this.effort = effort;
        this.activities = activities;
        this.activityService = activityService;
        this.users = users;
        this.energy = energy;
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

        int durationSeconds = (int) Duration.between(
                session.getStartedAt(), session.getFinishedAt()).toSeconds();
        if (session.isRecordedLive()) {
            recordLive(userId, session, externalId, durationSeconds);
            return;
        }
        if (session.usesBlocks()) {
            recordBlocks(userId, session, externalId, durationSeconds);
            return;
        }
        Integer calories = null;
        if (durationSeconds > 0) {
            // Dal lavoro fatto e non dai minuti d'orologio: serie spuntate, carichi, e il battito
            // stimato, perche' una seduta fatta qui non ne ha uno misurato. La stima e' in calorie
            // attive; si salva TOTALE, attive piu' il riposo dei suoi minuti, come le salva un
            // orologio - una colonna sola con un significato solo (RestingMetabolism). Se poi arriva
            // lo stesso allenamento da un orologio con le sue calorie, quelle prendono il posto di
            // queste (DuplicateWorkoutMerge): misurato batte stimato.
            AthleteProfile profile = profileOf(userId);
            Integer active = energy.estimateGymKcal(session, durationSeconds, null,
                    athleteOf(profile, session));
            calories = RestingMetabolism.totalKcal(active, durationSeconds, profile);
        }
        NewActivity workout = new NewActivity(session.getStartedAt(), SportType.STRENGTH.id(),
                durationSeconds > 0 ? durationSeconds : null, null, null, null, null, null, null, null,
                null, null, calories, null, externalId, Activity.SOURCE_IN_APP);

        // Dalla stessa porta di ogni altra sorgente, e quindi dalla fusione dei doppioni: salvata a
        // parte, una seduta chiusa qui dopo che l'orologio l'aveva gia' sincronizzata diventava un
        // secondo allenamento - doppio storico, doppie calorie, doppia fatica nella prontezza (S-072).
        write(userId, session, workout);
    }

    /**
     * Una seduta a blocchi (V154, 09/10): con il suo sport, e non STRENGTH - e' lo sport che chiude la seduta programmata
     * di quel giorno, conta nella settimana e disegna lo storico - con i metri delle ripetute spuntate, e il costo
     * calcolato come per un allenamento scritto a mano ({@link ManualEffort}: il passo, le calorie, il carico), perche'
     * anche qui il battito non c'e'.
     */
    private void recordBlocks(UUID userId, WorkoutSession session, String externalId, int durationSeconds) {
        int meters = session.coveredMeters();
        Integer duration = durationSeconds > 0 ? durationSeconds : null;
        ManualEffort.Effort cost = effort.of(session.getSport(), meters > 0 ? java.math.BigDecimal.valueOf(meters) : null,
                duration, profileOf(userId), null);
        NewActivity workout = new NewActivity(session.getStartedAt(), session.getSport().id(), duration, duration,
                meters > 0 ? (double) meters : null, null, null,
                cost.paceSecondsPerKm() == null ? null : cost.paceSecondsPerKm().doubleValue(), null, null, null, null,
                cost.kcal(), cost.trainingLoad(), externalId, Activity.SOURCE_IN_APP);
        write(userId, session, workout);
    }

    /**
     * Una seduta registrata dal vivo (V158, 10/10): i metri del GPS e il tempo in movimento misurati sul telefono, e da
     * quelli il passo, le calorie e il carico, come per un allenamento scritto a mano ({@link ManualEffort}) - sul tempo
     * in movimento e non sulla durata, perche' le pause non sono corsa. Senza GPS solo il tempo, e un passo non c'e'.
     *
     * <p>Senza titolo la corsa libera: il nome della seduta e' lo sport, e un orologio che si unisce tiene il suo; lo storico
     * ripiega sullo sport. Le ripetute dal vivo (lotto 2) hanno il nome della loro scheda, e «Altro sport» il nome scritto
     * dall'atleta («Motocross», 15/11). L'orologio vince sui numeri (la regola delle sedute a blocchi in
     * {@code DuplicateWorkoutMerge}), Myono sullo sport.
     */
    private void recordLive(UUID userId, WorkoutSession session, String externalId, int durationSeconds) {
        Integer meters = session.getDistanceM();
        int moving = session.getMovingS();
        // «Altro sport» dal vivo si chiama come lo sport scritto: il suo MET è quello del nome, se è stato letto (14/11).
        java.math.BigDecimal namedMet = session.getSport() == app.myono.model.SportType.OTHER
                ? namedSports.metOf(userId, session.getPlanName()).orElse(null) : null;
        ManualEffort.Effort cost = effort.of(session.getSport(),
                meters == null ? null : java.math.BigDecimal.valueOf(meters), moving, profileOf(userId), namedMet);
        NewActivity workout = new NewActivity(session.getStartedAt(), session.getSport().id(),
                durationSeconds > 0 ? durationSeconds : moving, moving, meters == null ? null : meters.doubleValue(),
                // Pace.storable: cinquanta metri in un'ora sono un passo che la colonna non tiene, e l'allenamento non si
                // salvava affatto (S-065, lo stesso caso del telefono).
                // E niente passo per «Altro sport» in distanza (15/11): un motocross a 50 km/h avrebbe «1:12 al km» nello
                // storico e davanti al coach, come una corsa da record. Di questi sport si tengono i km e il tempo.
                null, null, cost.paceSecondsPerKm() == null || session.getSport() == app.myono.model.SportType.OTHER ? null
                        : app.myono.dto.Pace.storable(cost.paceSecondsPerKm().doubleValue()), null, null,
                null, null, cost.kcal(), cost.trainingLoad(), externalId, Activity.SOURCE_IN_APP);
        // Le ripetute dal vivo (lotto 2) portano il nome della scheda, come una seduta a blocchi; la corsa libera nessuno. E
        // «Altro sport» porta il suo nome scritto (15/11): senza, lo storico diceva «Altro» invece di «Motocross», e con due
        // «Altro» lo stesso giorno l'allenamento chiudeva la prima seduta invece della sua (openSessionClosedBy legge il titolo).
        boolean named = session.getPlanId() != null || session.getSport() == app.myono.model.SportType.OTHER;
        write(userId, workout, named ? session.getPlanName() : null, session.getId());
    }

    private void write(UUID userId, WorkoutSession session, NewActivity workout) {
        write(userId, workout, session.getPlanName(), session.getId());
    }

    private void write(UUID userId, NewActivity workout, String title, UUID sessionId) {
        var written = activityService.createWithResult(userId, workout, title);
        switch (written.disposition()) {
            case CREATED -> events.publishEvent(new ActivityImportedEvent(userId, written.activityId()));
            case MERGED -> events.publishEvent(new ActivityChangedEvent(userId, written.activityId()));
            default -> {
                return;
            }
        }
        log.info("Recorded in-app workout {} in the activity history for user {}", sessionId, userId);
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
