package app.hybrx.util;

import java.time.Duration;
import java.util.function.IntUnaryOperator;

/**
 * A nightly {@code DELETE} cut in slices: each its own short statement, for as long as the slices
 * come back full and the night's budget lasts.
 *
 * <p>One statement over a months-old backlog is a long transaction and a pile of WAL at the hour
 * the other nightly work runs, and past {@code statement_timeout} (thirty seconds, scan S-135) it
 * fails - every night, while the backlog grows. The loop lived in the AI ledger's purge only; the
 * other purges were one statement each, against the database's own rule that named them as the
 * model (scan, giro 3, S-182). Now they all run through here.
 */
public final class SlicedPurge {

    /** Rows removed per statement, so no single delete holds a long transaction. */
    public static final int SLICE = 5_000;
    /**
     * How long a purge may keep deleting in one night.
     *
     * <p>Time, not a number of passes. Four passes of 5,000 were 20,000 rows a night, and at 15-30
     * ledger rows per athlete a day that is the break-even around 700-1,300 active athletes: past
     * it the "ninety days" stopped being true and the only sign was a fixed "Purged 20000" (scan
     * S-044). A slice takes milliseconds, so two minutes is a backlog of hundreds of thousands and
     * still nothing anybody at 03:50 would notice.
     */
    public static final Duration BUDGET = Duration.ofMinutes(2);
    /** And a hard ceiling under the budget, so a clock that misbehaves cannot make it unbounded. */
    public static final int MAX_PASSES = 400;

    /**
     * What a night's purge did.
     *
     * @param removed     rows deleted
     * @param backlogLeft true when it stopped on a full slice - the retention is no longer being
     *                    kept, and the caller's log should say so
     */
    public record Outcome(int removed, boolean backlogLeft) { }

    private SlicedPurge() {
    }

    /** With the defaults above. */
    public static Outcome run(IntUnaryOperator deleteAtMost) {
        return run(deleteAtMost, SLICE, BUDGET, MAX_PASSES);
    }

    /**
     * Calls {@code deleteAtMost} with the slice size until it deletes fewer rows than that, the
     * budget is spent, or the passes run out.
     *
     * @param deleteAtMost deletes at most the given number of rows and says how many it deleted
     */
    public static Outcome run(IntUnaryOperator deleteAtMost, int slice, Duration budget, int maxPasses) {
        long stopAt = System.nanoTime() + budget.toNanos();
        int removed = 0;
        boolean backlogLeft = false;
        for (int pass = 0; pass < maxPasses; pass++) {
            int gone = deleteAtMost.applyAsInt(slice);
            removed += gone;
            backlogLeft = gone == slice;
            if (!backlogLeft || System.nanoTime() - stopAt >= 0) {
                break;
            }
        }
        return new Outcome(removed, backlogLeft);
    }
}
