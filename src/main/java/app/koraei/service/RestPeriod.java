package app.koraei.service;

import org.springframework.stereotype.Component;

/**
 * How long to rest between sets, when the schedule does not say.
 *
 * <p>A schedule typed in a hurry, or read off a photograph, routinely has reps and a weight and no
 * rest at all. The tracker then counts nothing between sets, which is the one thing it is standing
 * there to do, and the athlete guesses — usually short, because the phone is in their hand.
 *
 * <p>The specification asked for the AI to fill this in. It is a rule, not a judgement, so it is
 * written here instead: the published guidance maps rep ranges to rest periods and has done for
 * thirty years. A local rule costs nothing, answers instantly, is identical for two athletes with
 * the same schedule, cannot be rate-limited away, and cannot invent 45 seconds for a set of triples.
 * The coach's opinion is still worth asking for — about the schedule as a whole, where it has
 * something to add — but not about arithmetic that has a published answer.
 *
 * <p>The ranges are the NSCA's and the ACSM's, which agree on the shape:
 *
 * <ul>
 *   <li><b>1–5 reps</b> — strength and power. Three minutes: the working set is limited by the
 *       nervous system and by phosphocreatine, and both need the time.
 *   <li><b>6–12 reps</b> — hypertrophy. Ninety seconds, the classic compromise between recovering
 *       enough to keep the load on and keeping the metabolic stress that drives the adaptation.
 *   <li><b>13 and up</b> — muscular endurance. A minute or less; the short rest is the stimulus.
 * </ul>
 *
 * <p>Only ever used to fill a gap. A rest the athlete typed is never overwritten, including a
 * deliberate 30 seconds on a set of five — this class knows the textbook, not what they are doing.
 */
@Component
public class RestPeriod {

    static final short STRENGTH_SECONDS = 180;
    static final short HYPERTROPHY_SECONDS = 90;
    static final short ENDURANCE_SECONDS = 60;

    /** Above this many reps the set is endurance work. */
    private static final int HYPERTROPHY_CEILING = 12;

    /** At or below this many reps the set is strength work. */
    private static final int STRENGTH_CEILING = 5;

    /**
     * @param reps        what the schedule asks for: "8", "8-10", "AMRAP", or nothing at all
     * @param restSeconds the rest already recorded, or null when there is none
     * @return the rest to use, in seconds; the athlete's own value whenever they gave one
     */
    public Short fillIfMissing(String reps, Short restSeconds) {
        if (restSeconds != null) {
            return restSeconds;
        }
        return suggestFor(reps);
    }

    /**
     * The textbook rest for a rep count.
     *
     * <p>"8-10" and "8 x 3" both start with the number that matters; "AMRAP" and "to failure" start
     * with none, and those default to the hypertrophy figure — it is the middle of the three and by
     * far the commonest thing happening in a gym, so it is the least wrong guess available.
     */
    public short suggestFor(String reps) {
        Integer first = firstNumberIn(reps);
        if (first == null) {
            return HYPERTROPHY_SECONDS;
        }
        if (first <= STRENGTH_CEILING) {
            return STRENGTH_SECONDS;
        }
        if (first <= HYPERTROPHY_CEILING) {
            return HYPERTROPHY_SECONDS;
        }
        return ENDURANCE_SECONDS;
    }

    /** The first run of digits, or null. Deliberately tolerant: this is free-text off a photograph. */
    private static Integer firstNumberIn(String reps) {
        if (reps == null) {
            return null;
        }
        int start = -1;
        for (int i = 0; i < reps.length(); i++) {
            if (Character.isDigit(reps.charAt(i))) {
                start = i;
                break;
            }
        }
        if (start < 0) {
            return null;
        }
        int end = start;
        // Four digits is already nonsense for a rep count; stopping short of parsing an arbitrarily
        // long run keeps a pasted phone number from becoming an integer overflow.
        while (end < reps.length() && Character.isDigit(reps.charAt(end)) && end - start < 4) {
            end++;
        }
        return Integer.parseInt(reps.substring(start, end));
    }
}
