package app.koraei.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * The dashboard sections the coach can be asked to comment on.
 *
 * <p>A closed set, because the id arrives in a URL and decides which figures are assembled into a
 * prompt. An open one would be a way to name a section that does not exist, and — worse — a way to
 * make the application pay for a completion about nothing.
 *
 * <p>The notes card is deliberately absent, and stays absent: it is a link to /memory holding one
 * line, and a coach's comment on the coach's own notes is a comment about itself.
 */
public enum DashboardBox {

    /** The readiness ring and the four load tiles: how hard the last week was against the usual. */
    LOAD("load"),

    /** The weekly volume bars: the shape of the last two months. */
    VOLUME("volume"),

    /**
     * The last workout.
     *
     * <p>This card also carries the observation the nightly job writes, and the two are not the
     * same thing: that one is a reading of what happened, written once for everybody in the same
     * voice, and this is advice about what to do next, in the tone the athlete chose.
     */
    LAST_SESSION("last_session"),

    /** Today's eating against the day's targets. */
    NUTRITION("nutrition"),

    /** The gym schedules and what has been done with them. */
    PLANS("plans");

    private final String id;

    DashboardBox(String id) {
        this.id = id;
    }

    /** The value in the URL, in the column, and the suffix of its message key. */
    public String id() {
        return id;
    }

    public String messageSuffix() {
        return id;
    }

    /**
     * How long this box waits before asking for its advice, as an HTMX trigger delay.
     *
     * <p>Five boxes with a plain {@code load} trigger fire five requests in the same instant, and
     * five completions arriving at a provider together is the shape of request that gets rate
     * limited — which the athlete then reads as "the coach could not answer", on several boxes at
     * once, having done nothing wrong. Spreading them by a second and a bit each turns a burst into
     * a queue, costs the last box six seconds it spends off screen anyway, and asks nothing of the
     * provider it has not already agreed to.
     *
     * <p>Derived from the position in this enum rather than stored per box: the order does not
     * matter, only that no two are the same.
     */
    public String loadDelay() {
        return (ordinal() * 1400) + "ms";
    }

    /**
     * The box for an id, or empty.
     *
     * <p>Empty rather than a default: unlike a colour or a tone, there is no harmless box to fall
     * back to. An unrecognised id means the request is wrong, and the right answer is to do nothing
     * rather than to comment on whichever section happens to be first.
     */
    public static Optional<DashboardBox> fromId(String value) {
        if (value == null) {
            return Optional.empty();
        }
        return Arrays.stream(values()).filter(box -> box.id.equals(value)).findFirst();
    }
}
