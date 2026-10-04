package app.hybrx.dto;

/**
 * Time spent in one heart-rate intensity band (RF-08).
 *
 * <p>Zones are what turn a heart-rate average into something actionable: two runs can share an
 * average of 150 bpm while one was steady and the other alternated walking with sprints, and only
 * the distribution shows the difference.
 *
 * <p>Only what the page prints: the band's name, where it starts ("95+ bpm") and its share. The
 * upper bound and the seconds were carried too and read by nothing but a test (scan S-139); the
 * seconds are counted by {@code TelemetryQueryRepository.secondsPerHeartRateZone}, and that is
 * where the top band has no ceiling.
 *
 * @param number      1 (recovery) to 5 (maximal)
 * @param lowerBpm    inclusive lower bound
 * @param percentage  share of the session's recorded time, 0-100
 */
public record HeartRateZone(int number, int lowerBpm, double percentage) {

    /**
     * Which zone an average heart rate sits in, 1 to 5, or null when it cannot be said.
     *
     * <p>Here and not in one of its readers: a workout's average and a race's declared average are
     * the same question (04/10, the races on the home's recent activity), and a count written twice
     * is a count that one day disagrees with itself.
     *
     * @param bpm the average, or null
     * @param zoneBounds the lower bpm bound of each zone, ascending, from
     *                   {@code HeartRateZoneCalculator.zoneBounds} for the athlete's own maximum
     */
    public static Integer numberOf(Integer bpm, int[] zoneBounds) {
        if (bpm == null || zoneBounds == null || zoneBounds.length == 0) {
            return null;
        }
        // Count the floors at or below the average. The first entry is the floor of zone 1, not
        // of zone 2 - starting the count at 1 and incrementing on it reported one zone too high,
        // which is a plausible-looking number and so the kind of wrong nobody notices by reading.
        int zone = 0;
        for (int bound : zoneBounds) {
            if (bpm >= bound) {
                zone++;
            }
        }
        // Below the floor of zone 1 is still recovery, so it reads as zone 1 rather than zero.
        return Math.max(1, Math.min(zone, zoneBounds.length));
    }

    /**
     * The CSS class that gives this zone's bar its width, e.g. {@code bar-40}.
     *
     * <p>Set as a class rather than {@code style="width:40%"} because our Content-Security-Policy
     * ({@code style-src 'self'}, no {@code 'unsafe-inline'}) blocks style attributes — an inline
     * width is simply dropped and every bar renders empty. Rounded to 5% steps so the stylesheet
     * needs 21 classes instead of 101.
     */
    public String widthClass() {
        int clamped = (int) Math.max(0, Math.min(100, Math.round(percentage)));
        return "bar-" + (Math.round(clamped / 5.0) * 5);
    }
}
