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
