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
}
