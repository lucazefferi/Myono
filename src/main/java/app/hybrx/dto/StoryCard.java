package app.hybrx.dto;

import java.util.List;

/**
 * One workout as the share card will print it: words and numbers, already formatted.
 *
 * <p><b>Nothing here is computed by the browser.</b> The card is drawn on a canvas, which means
 * the last thing that touches these figures is a script — and a script that divides, rounds or
 * converts is a second place where a pace can come out different from the one on the workout's own
 * page. So the server hands over the strings and the script only paints them. It is the same rule
 * the coach's prompt follows for the same reason.
 *
 * <p>Between two and three statistics, never a fixed three: a walk with no measured pace, or a gym
 * session logged before the calorie estimate existed, has a column fewer, and a column reading "—"
 * on a picture somebody is about to post is worse than a column that is not there.
 *
 * @param stats        the big figures, in the order they are drawn, left to right
 * @param heartRate    the line under them, or null when the workout has no heart rate — a gym
 *                     session never shows one even if the companion row happens to carry it
 * @param personalBest whether this workout is the athlete's fastest at a classic distance, which
 *                     puts the badge under the figures
 */
public record StoryCard(List<Stat> stats, String heartRate, boolean personalBest) {

    /** One column: the small word above, the big figure below. */
    public record Stat(String label, String value) {
    }
}
