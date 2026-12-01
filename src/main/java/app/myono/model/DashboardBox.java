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
     * <p>The one box that is about a single day, and since 01/12 the one box written <b>only when the athlete asks</b>,
     * with its button «Come sto andando?». Davide: <i>«Alimentazione deve essere a zero. Solo se l'utente clicca
     * "come sto andando", a quel punto lì si conteggia, ma va conteggiato sul suo budget, non su quello automatico»</i>
     * (DECISIONI 2026-12-01 (14)). Until then it also wrote by itself when the day of eating turned at 04:00, reading how
     * yesterday closed (production scan S-085): one call a day for every athlete who opened the home, paid from the
     * automatic share, which a normal day could not afford next to the headline comment.
     *
     * <p>So it is {@link Refresh#NEVER} like the volume chart - nothing unasked - and, unlike it, still shown: what the
     * button wrote stays under the card for its day ({@link #isAskable}).
     */
    NUTRITION("nutrition", Refresh.NEVER);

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
         * No unprompted advice at all; the athlete can still type a question under the box, and the eating card has its
         * button ({@link DashboardBox#isAskable}), which is the only thing that writes it (01/12).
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
         * "Chiedi a Myono" line under it still works. The schedule list was the other one: it went
         * back to {@code ON_EVENT}, and on 30/11 it went altogether (Luca: «Toglilo del tutto») - it sat inside
         * the fold of the day's gym card and was written, and paid for, at every home visit of a gym day.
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

    /**
     * Whether the page writes advice for this box without being asked.
     *
     * <p>Not the last session since 01/12 (Luca: «lo mettiamo con il bottone come per il cibo, quindi si scrive solo quando
     * l'utente clicca per avere una valutazione sull'allenamento preciso»): it is written by its button, on the athlete's
     * spend, and shown while it is about the last workout ({@link #shows}). Its {@code ON_EVENT} still says when what is
     * on file stops being about the workout on screen.
     */
    public boolean writesUnprompted() {
        return refresh != Refresh.NEVER && this != LAST_SESSION;
    }

    /** Whether what is on file under this box is shown: the boxes that write by themselves, and the ones with a button. */
    public boolean shows() {
        return writesUnprompted() || isAskable();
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
     * <p>The eating card, because the answer genuinely changes during the day: at eleven the advice is about the day
     * ahead, at four it is about what is left of it. And since 01/12 the last session, which is written only by its button
     * (Luca), so that the athlete pays for the reading of the workout they want read and the page pays for none.
     *
     * <p>Separate from {@link #refresh} on purpose. The two were one value — {@code ON_REQUEST} —
     * and for two months they were split so the eating card could both have a button and write the
     * morning advice on its own. Since 01/12 it writes only from the button again ({@link Refresh#NEVER}),
     * and this is what still says it is shown and asked: a box that never writes is hidden
     * ({@code DashboardCommentService.stored}) unless it is askable.
     */
    public boolean isAskable() {
        return this == NUTRITION || this == LAST_SESSION;
    }

    /** The question on the box's button (01/12): «Come sto andando oggi?», «Valuta questo allenamento». */
    public String askKey() {
        return this == LAST_SESSION ? "lastSession.assess" : "nutrition.assessSoFar";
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
     * Six presses a day, paid since 01/12 from the athlete's own spend like a chat question
     * ({@code DashboardCommentService}, the row {@code nutrition-asked}), not from the automatic share.
     *
     * <p>And the headline comment has a morning cap of its own, which is not here because it depends
     * on the athlete's day and not on the box: {@code DashboardCommentService.writesPerDay}.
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
     * <p>Five boxes (four since 30/11) with a plain {@code load} trigger fire five requests in the same instant, and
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
