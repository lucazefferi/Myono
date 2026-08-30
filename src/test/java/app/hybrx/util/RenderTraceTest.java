package app.hybrx.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.Logger;

/**
 * The instrument that answers "where did the fourteen seconds go".
 *
 * <p>A load test found the dashboard at a p95 of 14,46 s while the database accounted for about
 * 1,58 s of it, the connection pool had nothing pending and the collector had paused for 281 ms
 * across three minutes. Nine tenths of the time was in none of the things that had been measured,
 * and the report's own recommendation — rewrite the page as an aggregated read model — would have
 * been a large change made on a guess about which phase holds the time.
 *
 * <p>Two properties are what make it safe to leave on in production, and both are pinned here: a
 * fast render logs nothing at all, and the line carries phase names written in the source and no
 * value belonging to anybody.
 */
class RenderTraceTest {

    @Test
    @DisplayName("a fast render says nothing")
    void silenceIsTheNormalCase() {
        Logger log = mock(Logger.class);
        RenderTrace trace = RenderTrace.start("dashboard");
        trace.mark("summary");

        trace.finishIfSlow(log, Duration.ofSeconds(30));

        verify(log, never()).warn(anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("a slow one names its phases, in the order they ran")
    void aSlowRenderExplainsItself() throws InterruptedException {
        Logger log = mock(Logger.class);
        RenderTrace trace = RenderTrace.start("dashboard");
        Thread.sleep(3);
        trace.mark("summary");
        Thread.sleep(3);
        trace.mark("advice");

        // Threshold at zero: this is about what the line says, not about how slow is slow.
        trace.finishIfSlow(log, Duration.ZERO);

        ArgumentCaptor<Object> phases = ArgumentCaptor.forClass(Object.class);
        verify(log).warn(anyString(), any(), anyLong(), phases.capture());
        assertThat(phases.getValue().toString())
                .contains("summary=")
                .contains("advice=")
                .as("and the tail after the last mark, so the parts add up to the total")
                .contains("rest=");
    }

    /**
     * The line goes into a production log. Nothing about the athlete may reach it — the phase names
     * are literals in the source, and no id, address or figure from an account is ever passed in.
     */
    @Test
    @DisplayName("nothing belonging to an athlete can reach the line")
    void theLineCarriesNothingPersonal() {
        Logger log = mock(Logger.class);
        RenderTrace trace = RenderTrace.start("dashboard");
        trace.mark("summary");

        trace.finishIfSlow(log, Duration.ZERO);

        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(log).warn(message.capture(), any(), anyLong(), any());
        assertThat(message.getValue())
                .as("three placeholders: what, the total, and the phases — no athlete anywhere")
                .isEqualTo("Slow {} render: {} ms total, phases in ms: {}");
    }
}
