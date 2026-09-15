package app.hybrx.config;

import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.model.Role;
import app.hybrx.util.RateLimiter;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class HealthRequestFilterTest {
    @Test
    void chunkedBodyCannotBypassTheSizeLimit() throws Exception {
        var current = mock(CurrentUserProvider.class);
        when(current.find()).thenReturn(Optional.of(new CurrentUser(UUID.randomUUID(), "test@example.com", "Test", Role.USER)));
        var filter = new HealthRequestFilter(new RateLimiter(), current, true);
        var request = new MockHttpServletRequest() {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        request.setMethod("POST");
        request.setServletPath("/api/health/steps");
        request.setContent(new byte[4097]);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> { throw new AssertionError("Must reject before parsing"); });
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }
}
