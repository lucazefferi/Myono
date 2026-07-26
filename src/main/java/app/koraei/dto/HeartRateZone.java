package app.koraei.dto;

/**
 * Time spent in one heart-rate intensity band (RF-08).
 *
 * <p>Zones are what turn a heart-rate average into something actionable: two runs can share an
 * average of 150 bpm while one was steady and the other alternated walking with sprints, and only
 * the distribution shows the difference.
 *
 * @param number      1 (recovery) to 5 (maximal)
 * @param lowerBpm    inclusive lower bound
 * @param upperBpm    exclusive upper bound, except zone 5 which has no ceiling
 * @param seconds     time recorded inside this band
 * @param percentage  share of the session's recorded time, 0-100
 */
public record HeartRateZone(int number, int lowerBpm, int upperBpm, int seconds, double percentage) {
}
