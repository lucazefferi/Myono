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
        if (!java.util.Objects.equals(factsFingerprint, currentFacts)) {
            return box.writesUnprompted();
        }
        return switch (box.refresh()) {
            case ON_EVENT -> stale;
            // Stale means the same thing everywhere: this is out of date, rewrite it. It used to
            // be ignored here, on the reasoning that one workout should not rewrite a seven-day
            // rolling figure - which is true, and is enforced where it belongs, in the listener
            // that decides which boxes a workout invalidates (it does not name this one). A flag
            // some boxes quietly disregard is a trap: V26 marked everything stale after the rules
            // changed, this box alone ignored it, and nobody would have known why.
            case DAILY -> stale || !day.equals(today);
            // Only the button writes this one, and the button does not consult staleness.
            case ON_REQUEST -> false;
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
     * <p>The nutrition card is the exception, and it took a second pair of eyes on two phones to see
     * it. Its subject is not a rolling figure that spans days: it is <em>today's eating</em>, the
     * same day the tiles above it count. A verdict from last night therefore survived midnight and
     * sat under a card reading 0 kcal, still quoting yesterday's dinner, with the button already
     * offering to "update the verdict" on a day where nothing had been eaten yet. The freshness
     * rules could not catch it — {@code ON_REQUEST} advice never needs rewriting by definition, and
     * the page skips those boxes entirely when deciding what to fetch — so the fix belongs here, on
     * the way out of the store rather than on the way in.
     *
     * <p>Nothing is deleted and nothing is spent: the row stays, the card goes back to offering to
     * close the day, and pressing it writes today's verdict over yesterday's.
     */
    public boolean isAbout(DashboardBox box, LocalDate today) {
        return !box.isOnRequest() || day.equals(today);
    }

    /** How many more times this box may be written today. */
    public int writesLeftToday(LocalDate today, int perDay) {
        return day.equals(today) ? Math.max(0, perDay - writesToday) : perDay;
    }

}
