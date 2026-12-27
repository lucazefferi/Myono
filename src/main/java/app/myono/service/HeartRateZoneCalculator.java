package app.myono.service;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import app.myono.dto.AthleteProfile;
import app.myono.dto.HeartRateZone;

/**
 * Splits heart rate into the five training zones coaches actually talk about (RF-08).
 *
 * <p>An average heart rate hides how a session was run: 150 bpm can be an even tempo or an
 * alternation of sprints and walking, and only the distribution tells them apart.
 *
 * <p>Boundaries are the conventional percentages of maximum heart rate — 50/60/70/80/90% — which
 * is the simplest model in common use. More precise schemes exist (heart-rate reserve, lactate
 * threshold), but they need data the MVP does not collect, and a model the athlete can reason
 * about beats one they cannot check.
 */
@Service
public class HeartRateZoneCalculator {

    /** Lower bound of each zone, as a fraction of maximum heart rate. */
    private static final double[] ZONE_FLOORS = {0.50, 0.60, 0.70, 0.80, 0.90};

    /** Fallback maximum heart rate when the athlete's age is unknown, as 220 - 30. */
    private static final int DEFAULT_MAX_HR = 190;

    /**
     * Estimates maximum heart rate the classic way: 220 minus age.
     *
     * <p>Crude — real maxima vary by 10-20 bpm at the same age — which is exactly why the profile
     * lets an athlete declare their measured value, and why that one always wins.
     *
     * @param birthDate date of birth, or null when not provided
     * @return the estimate, or a neutral default when age is unknown
     */
    public int estimateMaxHeartRate(LocalDate birthDate) {
        if (birthDate == null) {
            return DEFAULT_MAX_HR;
        }
        int age = Period.between(birthDate, LocalDate.now()).getYears();
        if (age <= 0 || age > 120) {
            return DEFAULT_MAX_HR;
        }
        return 220 - age;
    }

    /** The maximum of the profile, declared or from the age, or the neutral one: before looking at a workout's own peak. */
    public int profileMaxHeartRate(AthleteProfile profile) {
        Integer maxHr = profile.effectiveMaxHr();
        return maxHr != null ? maxHr : estimateMaxHeartRate(profile.birthDate());
    }

    /** @return the lower bpm bound of each zone, ascending */
    public int[] zoneBounds(int maxHeartRate) {
        int[] bounds = new int[ZONE_FLOORS.length];
        for (int i = 0; i < ZONE_FLOORS.length; i++) {
            bounds[i] = (int) Math.round(maxHeartRate * ZONE_FLOORS[i]);
        }
        return bounds;
    }

    /**
     * Turns per-zone second counts into the values the page displays.
     *
     * @param secondsPerZone time in each zone, as counted by the database
     * @param maxHeartRate   the athlete's maximum, declared or estimated
     * @return one entry per zone; an empty list when nothing was recorded, so the view can show an
     *     honest "no heart-rate data" instead of five zeroes
     */
    public List<HeartRateZone> toZones(int[] secondsPerZone, int maxHeartRate) {
        int total = 0;
        for (int seconds : secondsPerZone) {
            total += seconds;
        }
        if (total == 0) {
            return List.of();
        }

        int[] bounds = zoneBounds(maxHeartRate);
        List<HeartRateZone> zones = new ArrayList<>(bounds.length);
        for (int i = 0; i < bounds.length; i++) {
            zones.add(new HeartRateZone(i + 1, bounds[i], secondsPerZone[i] * 100.0 / total));
        }
        return zones;
    }
}
