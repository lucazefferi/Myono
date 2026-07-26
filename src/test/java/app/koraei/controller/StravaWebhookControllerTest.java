package app.koraei.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSyncService;
import app.koraei.util.RateLimiter;
import org.junit.jupiter.api.Test;

class StravaWebhookControllerTest {

    private final StravaSyncService sync = mock(StravaSyncService.class);
    private final StravaWebhookController controller = new StravaWebhookController(
            new StravaProperties("client", "secret", "verify", "key", 42, "https://www.strava.com"),
            sync, new RateLimiter());

    @Test
    void rejectsAnEventForAnotherSubscription() {
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 99, 30);

        assertThat(controller.event(event).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    @Test
    void routesAValidEventWithoutAcceptingAnInternalUserId() {
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 42, 30);

        assertThat(controller.event(event).getStatusCode().is2xxSuccessful()).isTrue();
        verify(sync).acceptWebhook(10, 20, "activity", "create", 30);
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
                sync, new RateLimiter());
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 0, 30);

        assertThat(noSubscription.event(event).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    /** The handshake is the one call that must work before a subscription id exists. */
    @Test
    void confirmsTheSubscriptionHandshakeWithTheRightToken() {
        var beforeSubscription = new StravaWebhookController(
                new StravaProperties("client", "secret", "verify", "key", 0, "https://www.strava.com"),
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
                sync, new RateLimiter());

        assertThat(unconfigured.verify("subscribe", "", "c").getStatusCode().value()).isEqualTo(403);
        assertThat(unconfigured.verify("subscribe", "  ", "c").getStatusCode().value()).isEqualTo(403);
    }
}
