package app.koraei.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.koraei.repository.StravaSubscriptionRepository;
import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSyncService;
import app.koraei.service.strava.StravaSubscription;
import app.koraei.util.RateLimiter;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StravaWebhookControllerTest {

    private final StravaSyncService sync = mock(StravaSyncService.class);
    private final StravaWebhookController controller = new StravaWebhookController(
            new StravaProperties("client", "secret", "verify", "key", 42, "https://www.strava.com"),
            new StravaSubscription(new StravaProperties("client", "secret", "verify", "key", 42, "https://www.strava.com"), noStoredSubscription()),
            sync, new RateLimiter());

    /** Every event in these tests belongs to subscription 42 unless a test says otherwise. */
    private static StravaWebhookController.WebhookEvent event(
            String objectType, String aspectType, Map<String, Object> updates) {
        return new StravaWebhookController.WebhookEvent(10, 20, objectType, aspectType, 42, 30, updates);
    }

    @Test
    void rejectsAnEventForAnotherSubscription() {
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 99, 30, null);

        assertThat(controller.event(event).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    @Test
    void routesAValidEventWithoutAcceptingAnInternalUserId() {
        assertThat(controller.event(event("activity", "create", null))
                .getStatusCode().is2xxSuccessful()).isTrue();
        verify(sync).acceptWebhook(10, 20, "activity", "create", 30, false);
    }

    /** A deletion has to reach the service: it is the one event no later sync could recover. */
    @Test
    void passesDeletionsThrough() {
        assertThat(controller.event(event("activity", "delete", null))
                .getStatusCode().is2xxSuccessful()).isTrue();
        verify(sync).acceptWebhook(10, 20, "activity", "delete", 30, false);
    }

    /**
     * Strava sends the revocation flag as the string "false", not a JSON boolean. Reading it as a
     * boolean would quietly yield false and the revocation would be lost.
     */
    @Test
    void recognisesAWithdrawnAuthorization() {
        controller.event(event("athlete", "update", Map.of("authorized", "false")));

        verify(sync).acceptWebhook(10, 20, "athlete", "update", 30, true);
    }

    /** Any other athlete update is not a revocation, and must not delete anybody's history. */
    @Test
    void anOrdinaryAthleteUpdateIsNotARevocation() {
        controller.event(event("athlete", "update", Map.of("weight", "72")));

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
                new StravaProperties("client", "secret", "verify", "key", 0, "https://www.strava.com"),
                new StravaSubscription(new StravaProperties("client", "secret", "verify", "key", 0, "https://www.strava.com"), noStoredSubscription()),
                sync, new RateLimiter());
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 0, 30, null);

        assertThat(noSubscription.event(event).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    /** The handshake is the one call that must work before a subscription id exists. */
    @Test
    void confirmsTheSubscriptionHandshakeWithTheRightToken() {
        var beforeSubscription = new StravaWebhookController(
                new StravaProperties("client", "secret", "verify", "key", 0, "https://www.strava.com"),
                new StravaSubscription(new StravaProperties("client", "secret", "verify", "key", 0, "https://www.strava.com"), noStoredSubscription()),
                sync, new RateLimiter());

        var accepted = beforeSubscription.verify("subscribe", "verify", "challenge-123");
        assertThat(accepted.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(accepted.getBody()).containsEntry("hub.challenge", "challenge-123");

        assertThat(beforeSubscription.verify("subscribe", "wrong", "c").getStatusCode().value())
                .isEqualTo(403);
    }

    /** With no token configured, nobody gets to register a subscription against this server. */
    @Test
    void refusesTheHandshakeWhenNoVerifyTokenIsConfigured() {
        var unconfigured = new StravaWebhookController(
                new StravaProperties("client", "secret", "  ", "key", 0, "https://www.strava.com"),
                new StravaSubscription(new StravaProperties("client", "secret", "  ", "key", 0, "https://www.strava.com"), noStoredSubscription()),
                sync, new RateLimiter());

        assertThat(unconfigured.verify("subscribe", "", "c").getStatusCode().value()).isEqualTo(403);
        assertThat(unconfigured.verify("subscribe", "  ", "c").getStatusCode().value()).isEqualTo(403);
    }

    /**
     * A deployment that has never registered one.
     *
     * <p>The subscription id lives in the database now, so the holder consults a repository the
     * first time it is asked. These tests are about the callback's own rules — the verify token,
     * the subscription check, the tenant isolation — and every one of them supplies the id through
     * the configured override instead, which is exactly the path an operator uses.
     */
    private static StravaSubscriptionRepository noStoredSubscription() {
        StravaSubscriptionRepository stored = mock(StravaSubscriptionRepository.class);
        when(stored.find()).thenReturn(java.util.Optional.empty());
        return stored;
    }
}
