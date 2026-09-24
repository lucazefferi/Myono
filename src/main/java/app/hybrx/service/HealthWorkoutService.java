package app.hybrx.service;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.Cadence;
import app.hybrx.dto.HealthWorkoutUpload;
import app.hybrx.dto.HealthWorkoutWindow;
import app.hybrx.dto.NewActivity;
import app.hybrx.event.ActivityChangedEvent;
import app.hybrx.repository.HealthConsentRepository;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.service.ActivityService.WriteDisposition;
import app.hybrx.model.SportType;
import java.time.Duration;
import java.util.HashSet;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Maps Apple/Google summaries onto the same provider-neutral contract used by FIT and Strava. */
@Service
public class HealthWorkoutService {

    /**
     * Most summaries one athlete may keep from one phone provider.
     *
     * <p>Five thousand is about seven years of training twice a day: no athlete reaches it and no
     * honest client can, because the read window is thirty days. It exists for the one that is not
     * the app - the request limits bound a burst and say nothing about a history, and rows here are
     * rows on the history page, in the dashboard's queries and in the coach's prompt.
     */
    static final long MAX_STORED_PER_PROVIDER = 5000;

    /** Refusal an athlete can act on, rather than a validation failure that says "invalid data". */
    public static class TooManyStored extends RuntimeException {
        TooManyStored() {
            super("Stored native workouts per provider exceeded");
        }
    }
    private final ActivityService activities;
    private final TrainingLoadCalculator trainingLoad;
    private final UserService users;
    private final ApplicationEventPublisher events;
    private final HealthConsentRepository consents;

    public HealthWorkoutService(ActivityService activities, TrainingLoadCalculator trainingLoad,
            UserService users, ApplicationEventPublisher events, HealthConsentRepository consents) {
        this.activities = activities;
        this.trainingLoad = trainingLoad;
        this.users = users;
        this.events = events;
        this.consents = consents;
    }

    @Transactional
    public int save(UUID userId, HealthWorkoutUpload upload, HealthWorkoutWindow window) {
        var seen = new HashSet<String>();
        for (var workout : upload.workouts()) {
            validate(workout, window, seen);
        }
        // See HealthStepsService: the consent is recorded with the data it was given for.
        consents.record(userId, HealthConsentRepository.WORKOUTS, java.time.Instant.now());
        activities.lockSource(userId, upload.provider());
        if (activities.countFromSource(userId, upload.provider()) + upload.workouts().size()
                > MAX_STORED_PER_PROVIDER) {
            throw new TooManyStored();
        }
        var known = activities.alreadyObserved(userId, upload.provider(), seen);
        AthleteProfile profile = users.getProfile(userId);
        for (var workout : upload.workouts()) {
            NewActivity normalized = normalize(upload.provider(), workout, profile);
            var before = known.get(workout.externalId());
            if (before != null) {
                // Gia' arrivato: il telefono rilegge sempre gli ultimi trenta giorni. Quello che porta
                // di nuovo - la potenza letta con un permesso dato dopo - riempie i buchi, e il resto
                // non si tocca (ActivityService.fillGaps).
                if (activities.fillGaps(userId, before, normalized)) {
                    events.publishEvent(new ActivityChangedEvent(userId, before.activityId()));
                }
                continue;
            }
            var written = activities.createKnownNewWithResult(userId, normalized, workout.title());
            if (written.disposition() == WriteDisposition.CREATED) {
                events.publishEvent(new ActivityImportedEvent(userId, written.activityId()));
            } else if (written.disposition() == WriteDisposition.MERGED) {
                events.publishEvent(new ActivityChangedEvent(userId, written.activityId()));
            }
        }
        return upload.workouts().size();
    }

    /**
     * Ogni osservazione arrivata da un telefono, di qualunque dei due provider.
     *
     * <p>Per provider non si poteva piu' chiedere: il comando e' uno solo, e il provider lo sa il
     * ponte nativo - cioe' proprio quello che da un browser non c'e'. Chi apriva la pagina dal sito
     * non aveva modo di cancellare niente, che e' il contrario di *"ritirare il consenso dev'essere
     * facile quanto darlo"*. Nominarli tutti e due e' anche la risposta giusta a chi cambia
     * telefono: le importazioni non sono la stessa cosa del telefono da cui sono venute.
     *
     * <p>Il consenso si ritira una volta: e' uno per ambito, non per provider.
     */
    @Transactional
    public long deleteAll(UUID userId) {
        consents.revoke(userId, HealthConsentRepository.WORKOUTS);
        return activities.deleteAllFromSource(userId, "HEALTHKIT")
                + activities.deleteAllFromSource(userId, "HEALTH_CONNECT");
    }

    private void validate(HealthWorkoutUpload.Workout workout, HealthWorkoutWindow window,
            HashSet<String> seen) {
        // Cominciato e finito dentro la finestra: *"devo prendere tutti gli allenamenti passati,
        // ovviamente finiti. Quelli in corso verranno presi dopo"*.
        //
        // Quindi la fine dev'essere passata, e non e' una restrizione da togliere: un allenamento
        // ancora in corso importato adesso entrerebbe con durata e distanza di meta' lavoro, e
        // quella meta' andrebbe poi corretta. Arriva alla sincronizzazione successiva, intero. Il
        // limite superiore sull'inizio e' esplicito perche' la regola si legga per intero qui,
        // invece di dipendere dal fatto che una fine passata implica un inizio passato.
        if (!seen.add(workout.externalId())
                || workout.startTime().isBefore(window.start())
                || workout.startTime().isAfter(window.end())
                || workout.endTime().isAfter(window.end())
                || !workout.endTime().isAfter(workout.startTime())) {
            throw new IllegalArgumentException("Invalid health workout window");
        }
        long elapsed = Duration.between(workout.startTime(), workout.endTime()).toSeconds();
        if (elapsed < 1 || elapsed > 604800
                || workout.movingTimeSeconds() != null && workout.movingTimeSeconds() > elapsed
                || workout.averageHeartRate() != null && workout.maxHeartRate() != null
                        && workout.averageHeartRate() > workout.maxHeartRate()
                || workout.averagePowerWatts() != null && workout.maxPowerWatts() != null
                        && workout.averagePowerWatts() > workout.maxPowerWatts()) {
            throw new IllegalArgumentException("Contradictory health workout metrics");
        }
    }

    private NewActivity normalize(String provider, HealthWorkoutUpload.Workout workout,
            AthleteProfile profile) {
        SportType sport = SportType.normalize(workout.sportType());
        int elapsed = Math.toIntExact(
                Duration.between(workout.startTime(), workout.endTime()).toSeconds());
        int durationForPace = workout.movingTimeSeconds() == null
                ? elapsed : workout.movingTimeSeconds();
        Double pace = workout.distanceMeters() == null ? null
                : durationForPace / (workout.distanceMeters() / 1000d);
        // Il telefono conta i passi di tutti e due i piedi; la colonna, come Strava e i file, per gamba.
        Double perLeg = Cadence.asStored(sport, workout.averageCadenceSpm());
        Integer cadence = perLeg == null ? null : (int) Math.round(perLeg);
        Integer maxHr = profile.effectiveMaxHr();
        if (maxHr == null || workout.maxHeartRate() != null && workout.maxHeartRate() > maxHr) {
            maxHr = workout.maxHeartRate();
        }
        int loadDuration = workout.movingTimeSeconds() == null
                ? elapsed : workout.movingTimeSeconds();
        Double load = trainingLoad.calculate(
                loadDuration, workout.averageHeartRate(), maxHr, null);
        return new NewActivity(workout.startTime(), sport.id(), elapsed,
                workout.movingTimeSeconds(), workout.distanceMeters(), workout.averageHeartRate(),
                workout.maxHeartRate(), pace, workout.averagePowerWatts(), workout.maxPowerWatts(),
                cadence, workout.elevationGainMeters(), totalKcal(workout, elapsed, profile), load,
                workout.externalId(), provider);
    }

    /**
     * Le calorie del telefono come le salva questa applicazione: totali.
     *
     * <p>Tutti e due i telefoni mandano calorie ATTIVE - Health Connect le legge da
     * {@code ActiveCaloriesBurnedRecord}, HealthKit dal {@code totalEnergyBurned} dell'allenamento,
     * che per Apple e' energia attiva. La colonna vuol dire totale, attive piu' il riposo dei minuti,
     * come la scrive un orologio e come la scrive una seduta fatta qui (RestingMetabolism); salvate
     * come arrivavano, il monitor ne toglieva il riposo una seconda volta. Scan S-070.
     */
    private static Integer totalKcal(HealthWorkoutUpload.Workout workout, int elapsedSeconds,
            AthleteProfile profile) {
        return RestingMetabolism.totalKcal(workout.calories(), elapsedSeconds, profile);
    }
}
