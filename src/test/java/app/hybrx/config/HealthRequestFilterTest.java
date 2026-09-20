package app.hybrx.config;

import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.model.Role;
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
        var limiter = mock(HealthRateLimiter.class);
        when(limiter.tryConsume(any(), anyString(), anyInt())).thenReturn(true);
        var filter = new HealthRequestFilter(limiter, current, true);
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

    @Test
    void workoutEndpointStaysClosedBehindTheSharedHealthFlag() throws Exception {
        var current = mock(CurrentUserProvider.class);
        var filter = new HealthRequestFilter(mock(HealthRateLimiter.class), current, false);
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setServletPath("/api/health/workouts");
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response,
                (req, res) -> { throw new AssertionError("Disabled health API must stay closed"); });

        assertThat(response.getStatus()).isEqualTo(404);
        verifyNoInteractions(current);
    }

    @Test
    void chunkedWorkoutBodyHasAnIndependentBound() throws Exception {
        var current = mock(CurrentUserProvider.class);
        when(current.find()).thenReturn(Optional.of(new CurrentUser(
                UUID.randomUUID(), "test@example.com", "Test", Role.USER)));
        var limiter = mock(HealthRateLimiter.class);
        when(limiter.tryConsume(any(), anyString(), anyInt())).thenReturn(true);
        var filter = new HealthRequestFilter(limiter, current, true);
        var request = new MockHttpServletRequest() {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        request.setMethod("POST");
        request.setServletPath("/api/health/workouts");
        request.setContent(new byte[HealthRequestFilter.MAX_WORKOUT_BYTES + 1]);
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response,
                (req, res) -> { throw new AssertionError("Must reject before parsing"); });

        assertThat(response.getStatus()).isEqualTo(413);
    }
}
