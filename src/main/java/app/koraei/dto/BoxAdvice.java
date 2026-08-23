package app.koraei.dto;

import java.time.Instant;
import java.time.LocalDate;

import app.koraei.model.DashboardBox;

/**
 * The coach's advice on file for one dashboard box, and everything needed to decide whether it
 * still answers the question.
 *
 * @param html      the advice, already through {@code CoachReplyRenderer}
 * @param writtenAt when it was written, shown under it so nobody reads Tuesday's advice as today's
 * @param day       the athlete's local date it was written on
 * @param stale     whether something the box is about has happened since
 * @param writesToday completions spent on this box on {@code day}
 * @param factsFingerprint the figures it was written from, or null for advice written before the
 *                         column existed - which counts as out of date
 */
public record BoxAdvice(String html, Instant writtenAt, LocalDate day, boolean stale,
        int writesToday, String factsFingerprint) {

    /**
     * Whether this needs rewriting, given what the box measures.
     *
     * <p>The whole point of the per-box policy: a run landing makes the last session's advice wrong
     * and leaves the eight-week volume chart's advice exactly as right as it was.
     */
    public boolean needsRewriting(DashboardBox box, LocalDate today, String currentFacts) {
        // Before anything else: if the figures moved, the sentence about them is wrong, whatever
        // the box's own policy says. Every other rule here is an occasion somebody thought of in
        // advance - a workout, a new day, a new week - and the failure that kept being reported was
        // none of them. The percentage was recomputed on a different basis, the tile changed from
        // 162% to 0%, and the advice underneath went on quoting 162% because no event had happened.
        //
        // A null fingerprint is advice written before this existed. Out of date by definition.
        //
        // Not for a box about one day of eating, and a test caught this the hour it became possible.
        // The fingerprint is of the *training* figures - the week against the usual week, the ratio,
        // the last workout - and none of the eating card's numbers are in it. So a run landing changes
        // the fingerprint, which would have made this return true for the eating card and spent a
        // completion rewriting the day's food advice that nobody asked for, twice over on a day with
        // two sessions. That is the exact cost the workout listener was careful not to incur, avoided
        // there and then walked straight into here.
        //
        // The eating card has one occasion (its day turning) and one request (its button), and neither
        // of them is somebody else's figures moving.
        if (!java.util.Objects.equals(factsFingerprint, currentFacts)) {
            return box.writesUnprompted() && !box.isAboutOneDay();
        }
        return switch (box.refresh()) {
            case ON_EVENT -> stale;
            // Stale means the same thing everywhere: this is out of date, rewrite it. It used to
            // be ignored here, on the reasoning that one workout should not rewrite a seven-day
            // rolling figure - which is true, and is enforced where it belongs, in the listener
            // that decides which boxes a workout invalidates (it does not name this one). A flag
            // some boxes quietly disregard is a trap: V26 marked everything stale after the rules
            // changed, this box alone ignored it, and nobody would have known why.
            // For the eating card, "today" is the day of eating rather than the calendar day, so
            // this is what makes the morning advice happen: at 03:00 the stored day stops being the
            // current one and the box becomes something the page fetches.
            case DAILY -> stale || !day.equals(today);
            // No unprompted advice at all. The athlete can still ask a question under the box.
            case NEVER -> false;
        };
    }

    /**
     * Whether this advice is still about the day the card is showing.
     *
     * <p>Separate from {@link #needsRewriting} on purpose, because it answers a different question.
     * That one asks "should we spend a completion on this"; this one asks "may the athlete see what
     * we already have". For four of the five boxes the answer is always yes — Tuesday's reading of
     * the last session is still the right reading on Wednesday if nothing has been trained since,
     * and the timestamp under it says which day it belongs to.
     *
     * <p>The eating card is the exception, and it took a second pair of eyes on two phones to see it.
     * Its subject is not a rolling figure that spans days: it is <em>one day's eating</em>, the same
     * day the tiles above it count. A verdict from last night therefore survived the turn of the day
     * and sat under a card reading 0 kcal, still quoting yesterday's dinner. Being current and being
     * showable turn out to be two questions, and only the first one had an answer — so this is the
     * second, asked on the way out of the store rather than on the way in.
     *
     * <p>Nothing is deleted and nothing is spent by answering no: the row stays where it is until the
     * morning's advice is written over it.
     *
     * @param today for a box about one day, the day of eating rather than the calendar day — the
     *              caller picks, because it is the caller that knows which boundary the box uses
     */
    public boolean isAbout(DashboardBox box, LocalDate today) {
        return !box.isAboutOneDay() || day.equals(today);
    }

    /** How many more times this box may be written today. */
    /**
     * How much text is worth putting behind a control.
     *
     * <p>Roughly three lines of Italian on a 390px screen. Counted in characters because that is
     * what the server has: the clamp itself is done in CSS, which knows the font and the width and
     * is the only thing that can fold accurately — this only decides whether to draw the control at
     * all. Getting it a little wrong is cheap in one direction (a control that opens a comment
     * already fully visible) and cheap in the other (a comment of four lines shown whole).
     */
    private static final int LONG_ENOUGH_TO_FOLD = 190;

    /**
     * Whether this comment needs an "Espandi" under it.
     *
     * <p>Every card's comment folds now, not only the overall reading — three sentences of Italian
     * is five or six lines on a phone, under every card on the page. But a comment that already fits
     * must not carry a control that does nothing, which is what this decides.
     *
     * <p>Measured on the text rather than the markup: the html carries paragraph tags, and counting
     * those as text would fold a two-line comment because it happened to be in two paragraphs.
     */
    public boolean isLong() {
        return html != null && html.replaceAll("<[^>]*>", "").strip().length() > LONG_ENOUGH_TO_FOLD;
    }

    public int writesLeftToday(LocalDate today, int perDay) {
        return day.equals(today) ? Math.max(0, perDay - writesToday) : perDay;
    }

}
