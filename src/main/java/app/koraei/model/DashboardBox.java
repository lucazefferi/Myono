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
    LOAD("load", Refresh.DAILY),

    /** The weekly volume bars: the shape of the last two months. */
    VOLUME("volume", Refresh.NEVER),

    /**
     * The last workout.
     *
     * <p>This card also carries the observation the nightly job writes, and the two are not the
     * same thing: that one is a reading of what happened, written once for everybody in the same
     * voice, and this is advice about what to do next, in the tone the athlete chose.
     */
    LAST_SESSION("last_session", Refresh.ON_EVENT),

    /** Today's eating against the day's targets. */
    NUTRITION("nutrition", Refresh.ON_REQUEST),

    /** The gym schedules and what has been done with them. */
    PLANS("plans", Refresh.NEVER);

    /**
     * When a box's advice stops being an answer to the current question.
     *
     * <p>Per box, because the boxes measure different things over different spans. Rewriting the
     * eight-week volume chart's advice because one run landed spends a completion to say the same
     * sentence; not rewriting the last session's advice when a new session lands leaves the coach
     * discussing the wrong workout.
     */
    public enum Refresh {
        /** Something happened that this box is about: a workout, a schedule change. */
        ON_EVENT,
        /** A rolling figure that barely moves per workout, and is worth one look a day. */
        DAILY,
        /**
         * Only when the athlete asks for it.
         *
         * <p>The nutrition card. A verdict on what somebody has eaten is meaningless at eleven in
         * the morning and useful when the day is over, so there is a button that says the day is
         * over and nothing happens until it is pressed.
         */
        ON_REQUEST,
        /**
         * No unprompted advice at all; the athlete can still type a question under the box.
         *
         * <p>Four sections each writing three sentences of advice, from four separate calls, is
         * four coaches who have not met. Sharing their facts and telling them they are one coach
         * narrowed the gap and could not close it — on one screen the volume chart advised catching
         * up, the schedule card called a missed week unacceptable, and the load card advised rest.
         * Each was defensible; together they were noise the athlete had to arbitrate.
         *
         * <p>So two of them stopped talking unless asked. The load card keeps the recommendation,
         * because it sits under the ring and is where "what do I do now" belongs, and the last
         * session keeps its reading of the workout just finished, which is what an athlete opens
         * the app for afterwards. The volume chart and the schedule list are reference: they show
         * their figures, and the "Chiedi a Koræi" line under them still works.
         */
        NEVER
    }

    private final String id;
    private final Refresh refresh;

    DashboardBox(String id, Refresh refresh) {
        this.id = id;
        this.refresh = refresh;
    }

    /** When this box's advice needs rewriting. */
    public Refresh refresh() {
        return refresh;
    }

    /** Whether the athlete has to ask for this one, rather than the page fetching it. */
    public boolean isOnRequest() {
        return refresh == Refresh.ON_REQUEST;
    }

    /** Whether the page writes advice for this box without being asked. */
    public boolean writesUnprompted() {
        return refresh != Refresh.ON_REQUEST && refresh != Refresh.NEVER;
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
