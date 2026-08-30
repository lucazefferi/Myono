package app.hybrx.util;

import java.util.ArrayList;
import java.util.List;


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
     * The request attribute the whole-request timer looks for.
     *
     * <p>The two instruments have to meet somewhere. This one can only see the controller — it stops
     * the moment the method returns a view name, which is before Thymeleaf has rendered anything and
     * before a byte has reached the socket. {@code SlowRequestLog} measures the request end to end
     * and reads this to say which half of it the time was in. Alone, each answers half a question.
     */
    public static final String ATTRIBUTE = "hybrx.renderTrace";

    /** How long the traced part has taken so far. */
    public long elapsedMillis() {
        return millisSince(startedNanos, System.nanoTime());
    }

    /**
     * The breakdown, as one line: {@code summary=12 planned=41 ... rest=8}.
     *
     * <p>Closing the final phase here rather than at construction means the parts always add up to
     * {@link #elapsedMillis()}, whenever it is asked for.
     */
    public String phases() {
        List<String> closed = new ArrayList<>(phases);
        closed.add("rest=" + millisSince(lastMark, System.nanoTime()));
        return String.join(" ", closed);
    }

    /**
     * Leaves this trace where the whole-request timer will find it.
     *
     * <p>An attribute rather than a thread local: the servlet container is entitled to hand the
     * response off to another thread, and a value that survives a controller only by luck is a value
     * that goes missing on exactly the slow requests this exists to explain.
     */
    public void leaveOn(jakarta.servlet.ServletRequest request) {
        request.setAttribute(ATTRIBUTE, this);
    }

    private static long millisSince(long from, long to) {
        return (to - from) / 1_000_000;
    }
}
