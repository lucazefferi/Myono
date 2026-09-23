package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.hybrx.repository.StravaSubscriptionRepository;
import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSyncService;
import app.hybrx.service.strava.StravaSubscription;
import app.hybrx.util.RateLimiter;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StravaWebhookControllerTest {

    private final StravaSyncService sync = mock(StravaSyncService.class);
    private final StravaWebhookController controller = new StravaWebhookController(
            new StravaProperties("client", "secret", "verify", "key", "https://www.strava.com"),
            registeredSubscription(42L),
            sync, new RateLimiter(), new app.hybrx.util.ClientIpResolver());

    /** Every event in these tests belongs to subscription 42 unless a test says otherwise. */
    private static StravaWebhookController.WebhookEvent event(
            String objectType, String aspectType, Map<String, Object> updates) {
        return new StravaWebhookController.WebhookEvent(10, 20, objectType, aspectType, 42, 30, updates);
    }

    @Test
    void rejectsAnEventForAnotherSubscription() {
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 99, 30, null);

        assertThat(controller.event(event, request()).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    /**
     * Scan S-013: a wrong id was a cheap question with a precise answer. Past the allowance the
     * source gets 429 for everything, the right id included, so guessing stops telling it anything.
     */
    @Test
    void guessingTheSubscriptionIdStopsAnswering() {
        var wrong = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 99, 30, null);
        for (int i = 0; i < StravaWebhookController.WRONG_IDS_PER_HOUR; i++) {
            assertThat(controller.event(wrong, request()).getStatusCode().value()).isEqualTo(403);
        }

        assertThat(controller.event(wrong, request()).getStatusCode().value()).isEqualTo(429);
        assertThat(controller.event(event("activity", "create", null), request()).getStatusCode().value())
                .as("the right id, from the same source, says nothing either")
                .isEqualTo(429);
        verifyNoInteractions(sync);
    }

    @Test
    void routesAValidEventWithoutAcceptingAnInternalUserId() {
        assertThat(controller.event(event("activity", "create", null), request())
                .getStatusCode().is2xxSuccessful()).isTrue();
        verify(sync).acceptWebhook(10, 20, "activity", "create", 30, false);
    }

    /** A deletion has to reach the service: it is the one event no later sync could recover. */
    @Test
    void passesDeletionsThrough() {
        assertThat(controller.event(event("activity", "delete", null), request())
                .getStatusCode().is2xxSuccessful()).isTrue();
        verify(sync).acceptWebhook(10, 20, "activity", "delete", 30, false);
    }

    /**
     * Strava sends the revocation flag as the string "false", not a JSON boolean. Reading it as a
     * boolean would quietly yield false and the revocation would be lost.
     */
    @Test
    void recognisesAWithdrawnAuthorization() {
        controller.event(event("athlete", "update", Map.of("authorized", "false")), request());

        verify(sync).acceptWebhook(10, 20, "athlete", "update", 30, true);
    }

    /** Any other athlete update is not a revocation, and must not delete anybody's history. */
    @Test
    void anOrdinaryAthleteUpdateIsNotARevocation() {
        controller.event(event("athlete", "update", Map.of("weight", "72")), request());

        verify(sync).acceptWebhook(10, 20, "athlete", "update", 30, false);
    }

    /**
     * A server configured for OAuth but not yet for webhooks — the normal state between deploying
     * and registering the subscription with Strava — must refuse events rather than accept them on
     * a subscription id of zero, which any caller can send.
     */
    @Test
    void refusesEveryEventWhileNoSubscriptionIsRegistered() {
        var noSubscription = new StravaWebhookController(
                new StravaProperties("client", "secret", "verify", "key", "https://www.strava.com"),
                registeredSubscription(null),
                sync, new RateLimiter(), new app.hybrx.util.ClientIpResolver());
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 0, 30, null);

        assertThat(noSubscription.event(event, request()).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    /** The handshake is the one call that must work before a subscription id exists. */
    @Test
    void confirmsTheSubscriptionHandshakeWithTheRightToken() {
        var beforeSubscription = new StravaWebhookController(
                new StravaProperties("client", "secret", "verify", "key", "https://www.strava.com"),
                registeredSubscription(null),
                sync, new RateLimiter(), new app.hybrx.util.ClientIpResolver());

        var accepted = beforeSubscription.verify("subscribe", "verify", "challenge-123", request());
        assertThat(accepted.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(accepted.getBody()).containsEntry("hub.challenge", "challenge-123");

        assertThat(beforeSubscription.verify("subscribe", "wrong", "c", request()).getStatusCode().value())
                .isEqualTo(403);
    }

    /** With no token configured, nobody gets to register a subscription against this server. */
    @Test
    void refusesTheHandshakeWhenNoVerifyTokenIsConfigured() {
        var unconfigured = new StravaWebhookController(
                new StravaProperties("client", "secret", "  ", "key", "https://www.strava.com"),
                registeredSubscription(null),
                sync, new RateLimiter(), new app.hybrx.util.ClientIpResolver());

        assertThat(unconfigured.verify("subscribe", "", "c", request()).getStatusCode().value()).isEqualTo(403);
        assertThat(unconfigured.verify("subscribe", "  ", "c", request()).getStatusCode().value()).isEqualTo(403);
    }

    /**
     * The limiter is keyed by source and by athlete id, so one source cannot exhaust everybody's
     * allowance (security audit of September 2026, M-5). A source sending wrong subscription ids
     * spends only its own allowance of wrong ids (S-013): Strava, from its own address, is untouched.
     */
    @Test
    void refusedEventsSpendNoTokensAndOneSourceCannotStarveAnother() {
        RateLimiter limiter = new RateLimiter();
        var limited = new StravaWebhookController(
                new StravaProperties("client", "secret", "verify", "key", "https://www.strava.com"),
                registeredSubscription(42L), sync, limiter, new app.hybrx.util.ClientIpResolver());
        var foreign = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 99, 30, null);
        var guesser = new org.springframework.mock.web.MockHttpServletRequest();
        guesser.setRemoteAddr("203.0.113.66");

        for (int i = 0; i < 200; i++) {
            assertThat(limited.event(foreign, guesser).getStatusCode().value()).isIn(403, 429);
        }
        assertThat(limited.event(event("activity", "create", null), request()).getStatusCode().value())
                .as("two hundred refusals from somebody else charged Strava nothing")
                .isEqualTo(200);

        var other = new org.springframework.mock.web.MockHttpServletRequest();
        other.setRemoteAddr("198.51.100.1");
        for (int i = 0; i < StravaWebhookController.PER_SOURCE_PER_MINUTE; i++) {
            limited.event(new StravaWebhookController.WebhookEvent(1000 + i, 20, "activity",
                    "create", 42, 30, null), other);
        }
        assertThat(limited.event(new StravaWebhookController.WebhookEvent(5000, 20, "activity",
                "create", 42, 30, null), other).getStatusCode().value())
                .as("the flooding source is throttled")
                .isEqualTo(429);
        assertThat(limited.event(new StravaWebhookController.WebhookEvent(6000, 21, "activity",
                "create", 42, 30, null), request()).getStatusCode().value())
                .as("and another source is not")
                .isEqualTo(200);
    }

    private static org.springframework.mock.web.MockHttpServletRequest request() {
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.9");
        return request;
    }

    /**
     * <b>The handshake is an oracle on the verify token, and it is now bounded.</b> Sixty per
     * source per minute; the sixty-first gets a 429 with nothing compared. Security audit of
     * September 2026, B-4.
     */
    @Test
    void theHandshakeIsRateLimitedPerSource() {
        var limited = new StravaWebhookController(
                new StravaProperties("client", "secret", "verify", "key", "https://www.strava.com"),
                registeredSubscription(null), sync, new RateLimiter(),
                new app.hybrx.util.ClientIpResolver());

        for (int i = 0; i < 60; i++) {
            assertThat(limited.verify("subscribe", "wrong", "c", request()).getStatusCode().value())
                    .isEqualTo(403);
        }
        assertThat(limited.verify("subscribe", "verify", "c", request()).getStatusCode().value())
                .as("the right token after sixty guesses is refused too: the count is what is bounded")
                .isEqualTo(429);
    }

    /**
     * A subscription holder backed by a stored row, or by nothing at all.
     *
     * <p>The subscription id lives in the database and nowhere else — the environment variable that
     * used to seed it is gone — so the holder consults the repository the first time it is asked.
     * A null id is a deployment that has never registered one, which is the state every event must
     * be refused in.
     */
    private static StravaSubscription registeredSubscription(Long id) {
        StravaSubscriptionRepository stored = mock(StravaSubscriptionRepository.class);
        when(stored.find()).thenReturn(java.util.Optional.ofNullable(id));
        return new StravaSubscription(stored);
    }
}
