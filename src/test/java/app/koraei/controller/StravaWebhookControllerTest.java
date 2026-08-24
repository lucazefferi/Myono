package app.koraei.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.koraei.repository.StravaSubscriptionRepository;
import app.koraei.security.StravaWebhookSignatureVerifier;
import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSyncService;
import app.koraei.service.strava.StravaSubscription;
import app.koraei.util.RateLimiter;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StravaWebhookControllerTest {

    private final StravaSyncService sync = mock(StravaSyncService.class);
    private final StravaWebhookSignatureVerifier signatures = mock(StravaWebhookSignatureVerifier.class);
    private final ObjectMapper json = new ObjectMapper();
    private final StravaWebhookController controller = new StravaWebhookController(
            new StravaProperties("client", "secret", "verify", "key", "https://www.strava.com"),
            registeredSubscription(42L),
            sync, new RateLimiter(), signatures, json);

    @BeforeEach
    void acceptSignaturesUnlessATestSaysOtherwise() {
        when(signatures.verify(anyString(), any(byte[].class))).thenReturn(true);
    }

    /** Every event in these tests belongs to subscription 42 unless a test says otherwise. */
    private static StravaWebhookController.WebhookEvent event(
            String objectType, String aspectType, Map<String, Object> updates) {
        return new StravaWebhookController.WebhookEvent(10, 20, objectType, aspectType, 42, 30, updates);
    }

    private org.springframework.http.ResponseEntity<Void> send(
            StravaWebhookController.WebhookEvent event) throws Exception {
        return controller.event("signed", json.writeValueAsBytes(event));
    }

    @Test
    void rejectsAnUnsignedEventBeforeItCanReachTheSyncService() throws Exception {
        byte[] body = json.writeValueAsBytes(event("activity", "delete", null));

        assertThat(controller.event(null, body).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    @Test
    void rejectsAnInvalidSignatureBeforeItCanReachTheSyncService() throws Exception {
        byte[] body = json.writeValueAsBytes(event("athlete", "update", Map.of("authorized", "false")));
        when(signatures.verify("bad", body)).thenReturn(false);

        assertThat(controller.event("bad", body).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    @Test
    void rejectsMalformedJsonOnlyAfterAuthentication() {
        byte[] body = "{not-json".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(controller.event("signed", body).getStatusCode().value()).isEqualTo(400);
        verifyNoInteractions(sync);
    }

    @Test
    void rejectsAnEventForAnotherSubscription() throws Exception {
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 99, 30, null);

        assertThat(send(event).getStatusCode().value()).isEqualTo(403);
        verifyNoInteractions(sync);
    }

    @Test
    void routesAValidEventWithoutAcceptingAnInternalUserId() throws Exception {
        assertThat(send(event("activity", "create", null)).getStatusCode().is2xxSuccessful()).isTrue();
        verify(sync).acceptWebhook(10, 20, "activity", "create", 30, false);
    }

    /** A deletion has to reach the service only after the webhook has been authenticated. */
    @Test
    void passesAuthenticatedDeletionsThrough() throws Exception {
        assertThat(send(event("activity", "delete", null)).getStatusCode().is2xxSuccessful()).isTrue();
        verify(sync).acceptWebhook(10, 20, "activity", "delete", 30, false);
    }

    /** Strava sends the revocation flag as the string "false", not a JSON boolean. */
    @Test
    void recognisesAWithdrawnAuthorization() throws Exception {
        send(event("athlete", "update", Map.of("authorized", "false")));

        verify(sync).acceptWebhook(10, 20, "athlete", "update", 30, true);
    }

    /** Any other athlete update is not a revocation, and must not delete anybody's history. */
    @Test
    void anOrdinaryAthleteUpdateIsNotARevocation() throws Exception {
        send(event("athlete", "update", Map.of("weight", "72")));

        verify(sync).acceptWebhook(10, 20, "athlete", "update", 30, false);
    }

    @Test
    void refusesEveryEventWhileNoSubscriptionIsRegistered() throws Exception {
        var noSubscription = new StravaWebhookController(
                new StravaProperties("client", "secret", "verify", "key", "https://www.strava.com"),
                registeredSubscription(null), sync, new RateLimiter(), signatures, json);
        var event = new StravaWebhookController.WebhookEvent(10, 20, "activity", "create", 0, 30, null);

        assertThat(noSubscription.event("signed", json.writeValueAsBytes(event)).getStatusCode().value())
                .isEqualTo(403);
        verifyNoInteractions(sync);
    }

    /** The handshake is the one call that must work before a subscription id exists. */
    @Test
    void confirmsTheSubscriptionHandshakeWithTheRightToken() {
        var beforeSubscription = new StravaWebhookController(
                new StravaProperties("client", "secret", "verify", "key", "https://www.strava.com"),
                registeredSubscription(null), sync, new RateLimiter(), signatures, json);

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
                new StravaProperties("client", "secret", "  ", "key", "https://www.strava.com"),
                registeredSubscription(null), sync, new RateLimiter(), signatures, json);

        assertThat(unconfigured.verify("subscribe", "", "c").getStatusCode().value()).isEqualTo(403);
        assertThat(unconfigured.verify("subscribe", "  ", "c").getStatusCode().value()).isEqualTo(403);
    }

    private static StravaSubscription registeredSubscription(Long id) {
        StravaSubscriptionRepository stored = mock(StravaSubscriptionRepository.class);
        when(stored.find()).thenReturn(java.util.Optional.ofNullable(id));
        return new StravaSubscription(stored);
    }
}
