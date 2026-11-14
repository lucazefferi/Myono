package app.myono.model;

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

    /**
     * The weekly volume bars: the shape of the last two months.
     *
     * <p>No advice at all under this one, by request, and the request was right. The card is a chart
     * of eight weeks and the sentence under it kept being about this week — "you have not trained
     * since Monday, which is unacceptable" — which is the load card's job, said twice, from a card
     * whose own figures span two months. Two coaches disagreeing about the timescale on one screen.
     *
     * <p>The bars stay, the "ask Myono" line stays: the athlete can still ask about what they see.
     * What is gone is an unprompted opinion this card was never the right place for.
     */
    VOLUME("volume", Refresh.NEVER),

    /**
     * The last workout.
     *
     * <p>This card also carries the observation the nightly job writes, and the two are not the
     * same thing: that one is a reading of what happened, written once for everybody in the same
     * voice, and this is advice about what to do next, in the tone the athlete chose.
     */
    LAST_SESSION("last_session", Refresh.ON_EVENT),

    /**
     * The day's eating against the day's targets.
     *
     * <p>The one box that is about a single day and can also be asked again inside it. It used to
     * wait for a button and write nothing until the athlete pressed it, on the reasoning that a
     * verdict on a day's eating is meaningless at eleven in the morning. That was half right: a
     * <em>verdict</em> is, but advice is not. What an athlete wants before breakfast is how to eat
     * today, and being told at eight in the evening how they should have eaten is the one time it is
     * too late to act on.
     *
     * <p>So it writes when the day of eating turns, reading how yesterday closed and saying what
     * today needs, and the button stays for asking again once the day is under way. For a while the
     * first half did not happen - the fingerprint was looked at before the day, production scan
     * S-085 - and since that was corrected it does ({@link app.myono.dto.BoxAdvice#needsRewriting}).
     */
    NUTRITION("nutrition", Refresh.DAILY),

    /**
     * The gym schedules and what has been done with them.
     *
     * <p>{@code ON_EVENT}, and it used to be {@code NEVER}. That was reported from a live screen and
     * the screenshot is the argument: the advice under this card was stamped 03/08 00:19 and read
     * "concentrati sulla corsa leggera programmata per domani" on the evening of the 7th. Four days
     * later, still calling the 4th "tomorrow". {@code NEVER} does not mean "rarely" — it means the
     * sentence written the first time the card was ever drawn is the sentence it shows forever.
     *
     * <p>A workout landing is exactly the event this card is about, so it is what rewrites it.
     */
    PLANS("plans", Refresh.ON_EVENT);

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
         * the app for afterwards. The volume chart is reference: it shows its figures, and the
         * "Chiedi a Myono" line under it still works. The schedule list was the other one, and went
         * back to {@code ON_EVENT} - see {@link DashboardBox#PLANS} for why.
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

    /** Whether the page writes advice for this box without being asked. */
    public boolean writesUnprompted() {
        return refresh != Refresh.NEVER;
    }

    /**
     * Whether this box's advice is about one particular day, and no other.
     *
     * <p>Eating is; nothing else on the dashboard is. The last session's reading is about a workout
     * and is still the right reading a week later if nothing has been trained since; the volume bars
     * cover eight weeks. Those carry a date so the athlete can see how old they are, and that is
     * enough. A sentence about what somebody ate is different in kind: shown on the wrong day it is
     * not merely old, it is about food that is not on the screen. So it is dated by the day of eating
     * and not shown outside it.
     *
     * <p>Written as a test against the constant rather than as a flag in the constructor because
     * that is the truth of it — there is one such box, and the sentence above is its reason. If a
     * second one ever arrives this becomes a set, and it will still be one place.
     */
    public boolean isAboutOneDay() {
        return this == NUTRITION;
    }

    /**
     * Whether the athlete can ask this box to think again, with a button of its own.
     *
     * <p>Only the eating card, and only because the answer genuinely changes during the day: at
     * eleven the advice is about the day ahead, at four it is about what is left of it. Every other
     * box changes when its figures change, which the page already notices without being asked.
     *
     * <p>Separate from {@link #refresh} on purpose. The two were one value — {@code ON_REQUEST} —
     * and conflating them is what kept the morning advice from existing: the box could not both have
     * a button and write on its own, because having a button was expressed as never writing.
     */
    public boolean isAskable() {
        return this == NUTRITION;
    }

    /**
     * How many times a day this box's advice may be written.
     *
     * <p>This used to be two for every box, and it was the wrong economy in the wrong place.
     * Reported with a screenshot: advice written at 01:14 and 02:29, then a gym session at 13:59 and
     * a walk at 15:27 that changed nothing on the page. Nothing was broken - the workouts arrived,
     * the cache was evicted, the boxes were marked stale - the application simply refused to rewrite
     * because the day's two were spent before three in the morning. A coach that agrees with you at
     * dawn and ignores you until midnight.
     *
     * <p>So a box that writes on its own has no ceiling: <b>when a workout is recorded or changed,
     * every piece of advice takes it into account.</b> The saving was never supposed to come from
     * here. It comes from the fingerprint, which is the honest gate - it rewrites when the facts
     * moved and does nothing when they did not, so opening the application ten times costs one
     * completion and opening it after training costs one more. A ceiling on top of that only ever
     * refuses the rewrites that were needed, because the unnecessary ones never got this far.
     *
     * <p>The cap stays where the athlete is the one choosing to spend: the eating card's button.
     * Six. The number was chosen when the fingerprint began to carry which third of the day it is,
     * on the reading that morning, afternoon and evening would each get their own advice plus the
     * asks; for the eating card that does not happen - a moved fingerprint never rewrites it
     * ({@link app.myono.dto.BoxAdvice#needsRewriting}) - so in practice the six are the morning's
     * advice and the button's.
     */
    public int maxWritesPerDay() {
        return isAskable() ? ASKABLE_WRITES_PER_DAY : Integer.MAX_VALUE;
    }

    /** The six of {@link #maxWritesPerDay}, named so docs/prodotto/LIMITI.md can be checked against it. */
    static final int ASKABLE_WRITES_PER_DAY = 6;

    /** The value in the URL, in the column, and the suffix of its message key. */
    public String id() {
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
