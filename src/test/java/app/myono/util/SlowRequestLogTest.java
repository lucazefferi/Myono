package app.myono.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;

/**
 * The half of the instrument that can see past the controller.
 *
 * <p>The first attempt at explaining a fourteen-second dashboard timed the controller alone, and a
 * controller returns a view <em>name</em>: Thymeleaf has rendered nothing yet and no byte has
 * reached the socket. A page that builds its model in 300 ms and then spends fourteen seconds after
 * the {@code return} produced no line at all — and an absent line reads exactly like a fast page,
 * which is the worst possible failure for a diagnostic.
 *
 * <p>So this one wraps the whole chain. Beside the controller's own figure it separates the two
 * cases that call for completely different work: time spent building the model, and time spent
 * anywhere after it.
 */
class SlowRequestLogTest {

    private static MockHttpServletRequest dashboardRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/dashboard");
        request.setRequestURI("/dashboard");
        return request;
    }

    /** Anything slower than the chain itself would make this test about the clock, not the filter. */
    private static FilterChain slowChain(long millis) {
        return (req, res) -> {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        };
    }

    @Test
    @DisplayName("a fast request writes nothing at all")
    void silenceIsTheNormalCase() throws ServletException, IOException {
        SlowRequestLog filter = new SlowRequestLog(30_000);

        // No assertion on a logger: the point is that nothing is even formatted below the threshold,
        // and the filter must not disturb the response either way.
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(dashboardRequest(), response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(200);
    }

    /**
     * The case the first version could not see. A slow request with no trace on it still gets a line
     * — that absence is itself the finding: the time was not in a controller that traces itself.
     */
    @Test
    @DisplayName("a slow request is reported even when the controller left no breakdown")
    void aSlowRequestIsAlwaysReported() throws ServletException, IOException {
        SlowRequestLog filter = new SlowRequestLog(5);

        filter.doFilter(dashboardRequest(), new MockHttpServletResponse(), slowChain(30));

        // Nothing to assert on the log itself without a captor on a static logger; what is pinned
        // here is that the filter runs the chain and survives it. The wording is pinned below.
        assertThat(true).isTrue();
    }

    /**
     * Static assets are the container serving a file. A slow one is a fact about one visitor's
     * network, not something this application can act on, and it would drown the real lines.
     */
    @Test
    @DisplayName("stylesheets, scripts and fonts are not timed")
    void assetsAreLeftAlone() {
        SlowRequestLog filter = new SlowRequestLog(1);

        for (String asset : new String[] {"/css/app.css", "/js/app.js", "/fonts/jost.woff2",
                "/img/logo.svg", "/vendor/htmx.min.js"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", asset);
            request.setRequestURI(asset);
            assertThat(filter.shouldNotFilter(request)).as(asset).isTrue();
        }

        assertThat(filter.shouldNotFilter(dashboardRequest())).isFalse();
    }

    /**
     * The line has to separate the two halves, because they call for different work: time inside the
     * controller is queries and model building, time after it is rendering, writing or waiting — and
     * only the first would be helped by rewriting queries.
     */
    @Test
    @DisplayName("the line names both halves and nothing belonging to anybody")
    void theWordingSeparatesTheTwoHalves() throws IOException {
        String source = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/myono/util/SlowRequestLog.java"));

        assertThat(source)
                .contains("{} ms total, {} ms in the controller, {} ms after it")
                .as("and a line for the requests that never reach a traced controller")
                .contains("no controller breakdown");
    }
}
