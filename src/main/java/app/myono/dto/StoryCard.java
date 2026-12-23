package app.myono.dto;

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
 * @param personalBest whether this workout is the athlete's fastest at a classic distance, which
 *                     puts the small cup under the workout's name
 * @param racing       the figures of the Racing card (22/12): the big one first - the distance, or the volume of a gym workout,
 *                     or the time - and at most three in the row under it
 *
 * <p>No heart rate since 01/10 (Luca: «togli fc media per la corsa, altre discipline info sono sempre quelle»): the line
 * under the figures is now the name the athlete writes in the sheet.
 */
public record StoryCard(List<Stat> stats, boolean personalBest, List<Stat> racing) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public StoryCard {
        stats = stats == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(stats));
        racing = racing == null ? List.of() : List.copyOf(racing);
    }

    /** Without the figures of the Racing card. */
    public StoryCard(List<Stat> stats, boolean personalBest) {
        this(stats, personalBest, List.of());
    }

    /** One column: the small word above, the big figure below. */
    public record Stat(String label, String value) {
    }
}
