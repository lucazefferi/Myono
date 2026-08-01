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
    private final AthleteClock clock;

    public DailyEnergyService(ActivityQueryRepository activities, NutritionTargets targets,
            AthleteClock clock) {
        this.activities = activities;
        this.targets = targets;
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
        int trainedKcal = activities.caloriesSince(userId, midnight);
        boolean measured = activities.hasMeasuredCaloriesSince(userId, midnight);

        return new DailyEnergy(restingKcal, trainedKcal, measured, deviceConnected,
                clock.zoneOf(profile).getId());
    }
}
