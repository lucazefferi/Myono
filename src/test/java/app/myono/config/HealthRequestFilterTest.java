package app.myono.config;

import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.model.Role;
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
        var filter = new HealthRequestFilter(limiter, new app.myono.util.RateLimiter(), current, true);
        var request = new MockHttpServletRequest() {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        request.setMethod("POST");
        request.setRequestURI("/api/health/steps");
        request.setContent(new byte[4097]);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> { throw new AssertionError("Must reject before parsing"); });
        assertThat(response.getStatus()).isEqualTo(413);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void workoutEndpointStaysClosedBehindTheSharedHealthFlag() throws Exception {
        var current = mock(CurrentUserProvider.class);
        var filter = new HealthRequestFilter(mock(HealthRateLimiter.class), new app.myono.util.RateLimiter(), current, false);
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRequestURI("/api/health/workouts");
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
        var filter = new HealthRequestFilter(limiter, new app.myono.util.RateLimiter(), current, true);
        var request = new MockHttpServletRequest() {
            @Override public long getContentLengthLong() { return -1; }
            @Override public int getContentLength() { return -1; }
        };
        request.setMethod("POST");
        request.setRequestURI("/api/health/workouts");
        request.setContent(new byte[HealthRequestFilter.MAX_WORKOUT_BYTES + 1]);
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response,
                (req, res) -> { throw new AssertionError("Must reject before parsing"); });

        assertThat(response.getStatus()).isEqualTo(413);
    }

    /**
     * A week of nights with every stage, and a week of hearts with every slot, at their widest, pass the body bound
     * (16/12: the night's stages went over the 4 KiB of the steps, and every sync stopped at a 413 on the sleep).
     */
    @Test
    void aFullWeekOfNightsAndHeartsFitsTheBound() throws Exception {
        var night = new StringBuilder("{\"date\":\"2026-12-16\",\"minutes\":1200,\"stages\":[");
        for (int i = 0; i < app.myono.dto.HealthSleepUpload.MAX_STAGES; i++) {
            night.append(i == 0 ? "" : ",").append("{\"stage\":\"AWAKE\",\"from\":1080,\"to\":1080}");
        }
        night.append("]}");
        var sleep = new StringBuilder("{\"ticket\":\"").append("x".repeat(36)).append("\",\"nights\":[");
        for (int i = 0; i < 7; i++) sleep.append(i == 0 ? "" : ",").append(night);
        sleep.append("]}");
        var day = new StringBuilder("{\"date\":\"2026-12-16\",\"restingBpm\":120,\"hrvMs\":300,\"bands\":[");
        for (int i = 0; i < 12; i++) day.append(i == 0 ? "" : ",").append("{\"min\":250,\"max\":250}");
        day.append("]}");
        var heart = new StringBuilder("{\"ticket\":\"").append("x".repeat(36)).append("\",\"days\":[");
        for (int i = 0; i < 7; i++) heart.append(i == 0 ? "" : ",").append(day);
        heart.append("]}");

        for (var sent : java.util.Map.of("/api/health/sleep", sleep, "/api/health/heart", heart).entrySet()) {
            var current = mock(CurrentUserProvider.class);
            when(current.find()).thenReturn(Optional.of(new CurrentUser(UUID.randomUUID(), "test@example.com", "Test", Role.USER)));
            var limiter = mock(HealthRateLimiter.class);
            when(limiter.tryConsume(any(), anyString(), anyInt())).thenReturn(true);
            var filter = new HealthRequestFilter(limiter, new app.myono.util.RateLimiter(), current, true);
            var request = new MockHttpServletRequest();
            request.setMethod("POST");
            request.setRequestURI(sent.getKey());
            request.setContent(sent.getValue().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var reached = new java.util.concurrent.atomic.AtomicBoolean();
            filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> reached.set(true));
            assertThat(reached).as(sent.getKey() + " of " + sent.getValue().length() + " bytes").isTrue();

            var over = new MockHttpServletRequest();
            over.setMethod("POST");
            over.setRequestURI(sent.getKey());
            over.setContent(new byte[HealthRequestFilter.MAX_DAYS_BYTES + 1]);
            var refused = new MockHttpServletResponse();
            filter.doFilter(over, refused, (req, res) -> { throw new AssertionError("Must reject before parsing"); });
            assertThat(refused.getStatus()).isEqualTo(413);
        }
    }

    /**
     * The path is read the way the application routes, not the way a container happens to split it.
     *
     * <p>Every test here used to call {@code setServletPath}, which is the shape that let
     * {@code LoginThrottleFilter} pass its tests for months while protecting nothing under MockMvc.
     * A request that carries only a URI - which is every request a test builds, and every request
     * at all once the dispatcher is mapped anywhere but "/" - must still be filtered, because this
     * filter is the body limit and the rate limit.
     */
    @Test
    void aRequestWithNoServletPathIsStillFiltered() throws Exception {
        var current = mock(CurrentUserProvider.class);
        var filter = new HealthRequestFilter(mock(HealthRateLimiter.class), new app.myono.util.RateLimiter(), current, false);
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRequestURI("/api/health/workouts");
        request.setServletPath("");
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response,
                (req, res) -> { throw new AssertionError("the filter must not be skipped"); });

        assertThat(response.getStatus()).isEqualTo(404);
    }

    /** And a context path does not smuggle a request past it either. */
    @Test
    void aContextPathDoesNotHideTheEndpoint() throws Exception {
        var current = mock(CurrentUserProvider.class);
        var filter = new HealthRequestFilter(mock(HealthRateLimiter.class), new app.myono.util.RateLimiter(), current, false);
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setContextPath("/myono");
        request.setRequestURI("/myono/api/health/steps");
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response,
                (req, res) -> { throw new AssertionError("the filter must not be skipped"); });

        assertThat(response.getStatus()).isEqualTo(404);
    }

    /**
     * Il contatore del database scrive una riga anche quando risponde 429 (14/11): con il secchio in memoria vuoto il
     * database non si tocca, e un client che martella non scrive WAL a ogni colpo.
     */
    @Test
    void withTheMemoryBucketEmptyTheDatabaseIsNotTouched() throws Exception {
        var current = mock(CurrentUserProvider.class);
        when(current.find()).thenReturn(Optional.of(new CurrentUser(UUID.randomUUID(), "test@example.com", "Test", Role.USER)));
        var limiter = mock(HealthRateLimiter.class);
        when(limiter.tryConsume(any(), anyString(), anyInt())).thenReturn(true);
        var filter = new HealthRequestFilter(limiter, new app.myono.util.RateLimiter(), current, true);

        MockHttpServletResponse last = null;
        for (int i = 0; i <= HealthRequestFilter.HEALTH_IN_MEMORY_PER_MINUTE; i++) {
            var request = new MockHttpServletRequest();
            request.setMethod("GET");
            request.setRequestURI("/api/health/consent");
            last = new MockHttpServletResponse();
            filter.doFilter(request, last, (req, res) -> { });
        }

        assertThat(last.getStatus()).isEqualTo(429);
        verify(limiter, times(HealthRequestFilter.HEALTH_IN_MEMORY_PER_MINUTE)).tryConsume(any(), eq("health"), anyInt());
    }

    /** La memoria non rifiuta mai quello che il database lascerebbe passare: almeno il doppio, minuto di calendario o no. */
    @Test
    void theMemoryIsAtLeastTwiceTheDatabase() {
        assertThat(HealthRequestFilter.HEALTH_IN_MEMORY_PER_MINUTE).isGreaterThanOrEqualTo(2 * HealthRequestFilter.HEALTH_PER_MINUTE);
        assertThat(HealthRequestFilter.WORKOUTS_IN_MEMORY_PER_MINUTE)
                .isGreaterThanOrEqualTo(2 * HealthRequestFilter.WORKOUTS_PER_MINUTE);
    }

    /**
     * The whole server has a ceiling on syncs in flight (10/12): with the database pool at ten, a crowd of phones opening
     * at once waited for a connection and failed after three seconds. Beyond the ceiling the answer is 503 with a wait,
     * before the database limit is charged, so the phone's retry is not a spent request there.
     */
    @Test
    void aFullServerAnswersBusyBeforeTheDatabaseLimit() throws Exception {
        var current = mock(CurrentUserProvider.class);
        when(current.find()).thenReturn(Optional.of(new CurrentUser(UUID.randomUUID(), "test@example.com", "Test", Role.USER)));
        var limiter = mock(HealthRateLimiter.class);
        var full = new java.util.concurrent.Semaphore(1);
        full.acquire();
        var filter = new HealthRequestFilter(limiter, new app.myono.util.RateLimiter(), current, true, full,
                java.time.Duration.ofMillis(20));
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRequestURI("/api/health/steps");
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> { throw new AssertionError("Must not run when the server is full"); });

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getHeader("Retry-After")).isEqualTo("5");
        assertThat(response.getContentAsString()).isEqualTo("{\"code\":\"BUSY\"}");
        verifyNoInteractions(limiter);
    }

    @Test
    void thePlaceIsGivenBackEvenWhenTheRequestFails() throws Exception {
        var current = mock(CurrentUserProvider.class);
        when(current.find()).thenReturn(Optional.of(new CurrentUser(UUID.randomUUID(), "test@example.com", "Test", Role.USER)));
        var limiter = mock(HealthRateLimiter.class);
        when(limiter.tryConsume(any(), anyString(), anyInt())).thenReturn(true);
        var places = new java.util.concurrent.Semaphore(1);
        var filter = new HealthRequestFilter(limiter, new app.myono.util.RateLimiter(), current, true, places,
                java.time.Duration.ofMillis(20));
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRequestURI("/api/health/context");

        try {
            filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> { throw new IllegalStateException("boom"); });
        } catch (Exception expected) {
            // The chain failed; the place must still come back.
        }
        assertThat(places.availablePermits()).isEqualTo(1);
    }

    /**
     * Only a request that may run waits for a place (10/12): the athlete's bucket in memory and the body's bound answer
     * first, so one client cannot park threads on a full server, and a slow upload does not hold a place.
     */
    @Test
    void aRequestThatMayNotRunDoesNotWaitForAPlace() throws Exception {
        var current = mock(CurrentUserProvider.class);
        when(current.find()).thenReturn(Optional.of(new CurrentUser(UUID.randomUUID(), "test@example.com", "Test", Role.USER)));
        var full = new java.util.concurrent.Semaphore(1);
        full.acquire();
        var memory = new app.myono.util.RateLimiter();
        var waiting = java.time.Duration.ofSeconds(30);
        var filter = new HealthRequestFilter(mock(HealthRateLimiter.class), memory, current, true, full, waiting);
        long started = System.nanoTime();

        var tooBig = new MockHttpServletRequest();
        tooBig.setMethod("POST");
        tooBig.setRequestURI("/api/health/steps");
        tooBig.setContent(new byte[HealthRequestFilter.MAX_BYTES + 1]);
        var refused = new MockHttpServletResponse();
        filter.doFilter(tooBig, refused, (req, res) -> { throw new AssertionError("Must not run"); });
        assertThat(refused.getStatus()).isEqualTo(413);

        var open = new HealthRequestFilter(mock(HealthRateLimiter.class), memory, current, true,
                new java.util.concurrent.Semaphore(1), waiting);
        for (int i = 1; i < HealthRequestFilter.HEALTH_IN_MEMORY_PER_MINUTE; i++) {
            open.doFilter(context(), new MockHttpServletResponse(), (req, res) -> { });
        }
        var hammered = new MockHttpServletResponse();
        filter.doFilter(context(), hammered, (req, res) -> { throw new AssertionError("Must not run"); });
        assertThat(hammered.getStatus()).isEqualTo(429);
        assertThat(java.time.Duration.ofNanos(System.nanoTime() - started)).isLessThan(java.time.Duration.ofSeconds(5));
    }

    private static MockHttpServletRequest context() {
        var request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/health/context");
        return request;
    }
}
