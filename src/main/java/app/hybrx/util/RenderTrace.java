package app.hybrx.util;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;

/**
 * Where a slow page actually spent its time, said once, in the log.
 *
 * <p>Written for one open question. A load test found the dashboard at a p95 of fourteen and a half
 * seconds while the database accounted for about a second and a half of it, the connection pool had
 * nothing waiting, and the garbage collector had paused for 281 milliseconds across three minutes.
 * Roughly ninety per cent of the time was in none of the things anybody had measured. Rewriting the
 * page before knowing which phase holds it would be rewriting the wrong thing quickly.
 *
 * <p>Two properties make it safe to leave switched on in production:
 *
 * <ul>
 *   <li><b>it costs nothing when the page is fast.</b> Marking a phase is a {@code nanoTime} call and
 *       an add to a small list; nothing is formatted and nothing is logged unless the whole render
 *       crosses the threshold. A page that answers in 300 ms produces no output at all;
 *   <li><b>it says nothing about anybody.</b> Phase names are written here, in the source. No id, no
 *       email, no figure from the athlete's account ever reaches the line — the same rule the rest of
 *       this application's logging follows.
 * </ul>
 *
 * <p>Deliberately not a metrics library, a filter or an aspect. The question is which <em>phase</em>
 * of one page is slow, and a phase is a run of statements that only the method itself can name.
 */
public final class RenderTrace {

    private final String what;
    private final long startedNanos;
    private final List<String> phases = new ArrayList<>();
    private long lastMark;

    private RenderTrace(String what) {
        this.what = what;
        this.startedNanos = System.nanoTime();
        this.lastMark = startedNanos;
    }

    /** Starts timing one render. */
    public static RenderTrace start(String what) {
        return new RenderTrace(what);
    }

    /**
     * Closes the phase that has just finished and opens the next.
     *
     * @param phase what the statements since the last mark were doing, in one word
     */
    public void mark(String phase) {
        long now = System.nanoTime();
        phases.add(phase + "=" + millisSince(lastMark, now));
        lastMark = now;
    }

    /**
     * Logs the breakdown, but only for a render slow enough to be worth explaining.
     *
     * <p>At WARN, because a page over the threshold is a defect rather than a statistic, and because
     * an INFO line on a busy dashboard would be a log nobody reads at the moment somebody needs to.
     *
     * @param log       the caller's own logger, so the line is attributed to the page it is about
     * @param threshold anything faster than this is not worth a line
     */
    public void finishIfSlow(Logger log, Duration threshold) {
        long total = System.nanoTime() - startedNanos;
        if (total < threshold.toNanos()) {
            return;
        }
        mark("rest");
        log.warn("Slow {} render: {} ms total, phases in ms: {}",
                what, millisSince(startedNanos, System.nanoTime()), String.join(" ", phases));
    }

    private static long millisSince(long from, long to) {
        return (to - from) / 1_000_000;
    }
}
