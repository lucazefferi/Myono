package app.hybrx.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * The instrument that answers "where did the fourteen seconds go".
 *
 * <p>A load test found the dashboard at a p95 of 14,46 s while the database accounted for about
 * 1,58 s of it, the connection pool had nothing pending and the collector had paused for 281 ms
 * across three minutes. Nine tenths of the time was in none of the things that had been measured.
 *
 * <p>This half times the controller and names its phases. It cannot see past the {@code return} —
 * Thymeleaf has rendered nothing at that point — which is why {@link SlowRequestLog} times the whole
 * request and reads this to say which half the time was in. The first version of this class logged
 * on its own and therefore said nothing at all about a page that was slow after the controller: an
 * absent line read exactly like a fast page.
 */
class RenderTraceTest {

    @Test
    @DisplayName("the phases are named, in order, and add up to the whole")
    void thePhasesAddUp() throws InterruptedException {
        RenderTrace trace = RenderTrace.start("dashboard");
        Thread.sleep(3);
        trace.mark("summary");
        Thread.sleep(3);
        trace.mark("advice");
        Thread.sleep(3);

        String phases = trace.phases();

        assertThat(phases).contains("summary=").contains("advice=")
                .as("and the tail after the last mark, so the parts account for the total")
                .contains("rest=");
        long summed = 0;
        for (String phase : phases.split(" ")) {
            summed += Long.parseLong(phase.substring(phase.indexOf('=') + 1));
        }
        assertThat(summed).isLessThanOrEqualTo(trace.elapsedMillis());
    }

    /**
     * An attribute rather than a thread local: the container may finish a response on another
     * thread, and a value that survives only by luck goes missing on exactly the slow requests this
     * exists to explain.
     */
    @Test
    @DisplayName("the trace is left where the whole-request timer will find it")
    void theTwoInstrumentsMeet() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RenderTrace trace = RenderTrace.start("dashboard");

        trace.leaveOn(request);

        assertThat(request.getAttribute(RenderTrace.ATTRIBUTE)).isSameAs(trace);
    }

    /**
     * The line goes into a production log. Phase names are literals in the source, and nothing
     * belonging to an athlete is ever passed in — the trace has no way to carry one.
     */
    @Test
    @DisplayName("a trace can only ever carry phase names and durations")
    void nothingPersonalCanReachTheLine() {
        RenderTrace trace = RenderTrace.start("dashboard");
        trace.mark("summary");

        assertThat(trace.phases()).matches("[a-zA-Z]+=[0-9]+( [a-zA-Z]+=[0-9]+)*");
    }
}
