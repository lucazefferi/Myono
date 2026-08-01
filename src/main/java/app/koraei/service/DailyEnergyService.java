package app.koraei.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.AthleteProfile;
import app.koraei.dto.DailyEnergy;
import app.koraei.repository.ActivityQueryRepository;

/**
 * What today has cost: resting metabolism plus what was trained, since the athlete's own midnight.
 *
 * <p>This replaces a calculation done inline on the dashboard that had three faults, all of which
 * showed up as the same complaint — a number that would not move.
 *
 * <ol>
 *   <li><b>The day started in UTC.</b> In Rome that is one or two in the morning, so for the first
 *       hours of a new day the tile still showed yesterday's training and had not reset.
 *   <li><b>Today's training was summed from the recent-activities list</b>, which is capped at five
 *       rows because that is all the card below it draws. A fourth or fifth workout in a day was not
 *       counted, and the numbers came from whatever happened to be in a list built for something
 *       else. It is now a query with a {@code WHERE}.
 *   <li><b>Nothing said the figure was an estimate.</b> The resting half always is, and without a
 *       device connected the training half is too. An athlete eating against that number is
 *       entitled to know which of the two they are reading.
 * </ol>
 *
 * <p>Not cached, deliberately, unlike the dashboard summary beside it. A figure whose whole purpose
 * is to reset at midnight and to move when a workout lands is the wrong thing to serve from a
 * fifteen-minute cache; it is two indexed queries.
 */
@Service
public class DailyEnergyService {

    private final ActivityQueryRepository activities;
    private final NutritionTargets targets;
    private final WorkoutEnergyEstimate estimate;
    private final AthleteClock clock;

    public DailyEnergyService(ActivityQueryRepository activities, NutritionTargets targets,
            WorkoutEnergyEstimate estimate, AthleteClock clock) {
        this.activities = activities;
        this.targets = targets;
        this.estimate = estimate;
        this.clock = clock;
    }

    /**
     * @param profile         the athlete's profile, already read for this request
     * @param deviceConnected whether any wearable or provider account is currently syncing
     */
    @Transactional(readOnly = true)
    public DailyEnergy today(UUID userId, AthleteProfile profile, boolean deviceConnected) {
        Instant midnight = clock.startOfToday(profile);

        // Resting metabolism, not the energy target: the target already has an activity factor
        // folded into it, so adding training to it would count the training twice.
        Integer restingKcal = profile == null ? null : targets.restingKcal(profile);

        // Each of today's workouts, priced by the provider where the provider said, and by us where
        // it did not. That second half is the fix for a tile that would not move: Strava's bulk
        // endpoint returns summary objects with no calories field at all, so an athlete who synced
        // a watch had a full week of training stored as costing nothing, and the tile showed their
        // resting metabolism every single day. A run that happened did not cost zero calories, and
        // a zero here is not caution — it is a wrong number presented as a measured one.
        int trainedKcal = 0;
        boolean anyMeasured = false;
        boolean anyGuessedByUs = false;
        for (var workout : activities.energySince(userId, midnight)) {
            if (workout.isMeasured()) {
                trainedKcal += workout.providerKcal();
                anyMeasured = true;
                continue;
            }
            Integer ours = estimate.estimateKcal(
                    workout.sport(), workout.durationSeconds(),
                    profile == null ? null : profile.weightKg());
            if (ours != null) {
                trainedKcal += ours;
                anyGuessedByUs = true;
            }
        }

        // "Measured" has to mean all of it. A day with one synced ride and one gym session we
        // priced ourselves is a day whose total is part guess, and the tile says so — telling the
        // athlete a half-estimated figure was measured is worse than telling them nothing was.
        boolean measured = anyMeasured && !anyGuessedByUs;

        return new DailyEnergy(restingKcal, trainedKcal, measured, deviceConnected);
    }
}
