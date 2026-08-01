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
 * <p>The last-session card is deliberately absent. It already carries the observation the nightly
 * job writes, so a second comment there would be two AI opinions about one workout, one of them
 * paid for twice.
 */
public enum DashboardBox {

    /** The readiness ring and the four load tiles: how hard the last week was against the usual. */
    LOAD("load"),

    /** The weekly volume bars: the shape of the last two months. */
    VOLUME("volume"),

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
