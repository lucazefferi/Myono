package app.koraei.service.strava;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import app.koraei.repository.StravaSubscriptionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Registering the callback, which is the link that was missing.
 *
 * <p>Everything downstream of the webhook was built and correct — the handshake, the deduplication,
 * the queue, the import. Nobody had told Strava where to push, and could not have: a subscription
 * is created against a deployment that is already answering, so it cannot be part of an environment
 * written before the first deploy. What follows is the behaviour that closes that gap.
 */
class StravaWebhookRegistrarTest {

    private static final String BASE = "https://koraei.example.app";
    private static final String CALLBACK = BASE + "/webhooks/strava";

    private final ObjectMapper json = new ObjectMapper();
    private StravaClient client;
    private StravaSubscription subscription;
    private StravaSubscriptionRepository storedSubscription;

    @BeforeEach
    void setUp() {
        client = mock(StravaClient.class);
        storedSubscription = mock(StravaSubscriptionRepository.class);
        when(storedSubscription.find()).thenReturn(Optional.empty());
        subscription = new StravaSubscription(props(0), storedSubscription);
    }

    @Test
    @DisplayName("with nothing registered it creates one and remembers the id")
    void createsWhenThereIsNone() {
        when(client.pushSubscriptions()).thenReturn(List.of());
        when(client.createPushSubscription(CALLBACK, "verify")).thenReturn(4242L);

        registrar(BASE).registerOnStartup();

        assertThat(subscription.id()).isEqualTo(4242L);
        assertThat(subscription.registered()).isTrue();
    }

    @Test
    @DisplayName("a redeploy adopts the existing subscription instead of creating a second")
    void adoptsTheMatchingOne() {
        when(client.pushSubscriptions()).thenReturn(List.of(node(99, CALLBACK)));

        registrar(BASE).registerOnStartup();

        assertThat(subscription.id()).isEqualTo(99L);
        // Strava allows exactly one per application and answers a second with a 400 that reads
        // like a credentials problem. Listing first is what turns every redeploy into a no-op.
        verify(client, never()).createPushSubscription(anyString(), anyString());
        verify(client, never()).deletePushSubscription(anyLong());
    }

    @Test
    @DisplayName("a subscription pointing at an old address is replaced, not left in the way")
    void replacesOneAtADifferentAddress() {
        when(client.pushSubscriptions())
                .thenReturn(List.of(node(7, "https://old-preview.example.app/webhooks/strava")));
        when(client.createPushSubscription(CALLBACK, "verify")).thenReturn(8L);

        registrar(BASE).registerOnStartup();

        // Two deployments cannot both receive. Deleting the stale one is what makes moving a
        // domain work at all, and the deployment that booted last wins.
        verify(client).deletePushSubscription(7L);
        assertThat(subscription.id()).isEqualTo(8L);
    }

    @Test
    @DisplayName("a trailing slash on the base URL does not produce a double slash")
    void toleratesATrailingSlash() {
        when(client.pushSubscriptions()).thenReturn(List.of());
        when(client.createPushSubscription(eq(CALLBACK), anyString())).thenReturn(1L);

        registrar(BASE + "/").registerOnStartup();

        assertThat(subscription.id()).isEqualTo(1L);
    }

    @Test
    @DisplayName("without a public address it does nothing rather than registering localhost")
    void doesNothingWithoutABaseUrl() {
        registrar("").registerOnStartup();

        verify(client, never()).pushSubscriptions();
        assertThat(subscription.registered()).isFalse();
    }

    @Test
    @DisplayName("Strava being unreachable does not stop the application starting")
    void aFailureIsSwallowed() {
        when(client.pushSubscriptions()).thenThrow(new IllegalStateException("connection refused"));

        // Manual sync still works and the next boot tries again. Refusing to start because a
        // third party is down would turn their outage into ours.
        registrar(BASE).registerOnStartup();

        assertThat(subscription.registered()).isFalse();
    }

    @Test
    @DisplayName("an id set by hand is kept and never overwritten")
    void aPinnedIdWins() {
        StravaSubscription pinned = new StravaSubscription(props(555), storedSubscription);

        assertThat(pinned.id()).isEqualTo(555L);
        assertThat(pinned.registered()).isTrue();
    }

    private StravaWebhookRegistrar registrar(String baseUrl) {
        return new StravaWebhookRegistrar(client, props(0), subscription, baseUrl);
    }

    private static StravaProperties props(long subscriptionId) {
        return new StravaProperties("id", "secret", "verify", "key", subscriptionId,
                "https://www.strava.com");
    }

    private JsonNode node(long id, String callbackUrl) {
        return json.createObjectNode().put("id", id).put("callback_url", callbackUrl);
    }

    // ---------- the id survives a restart ----------

    /**
     * The whole reason the id moved into the database.
     *
     * <p>It used to live only in memory, so every deploy began at zero and had to ask Strava again
     * before a single workout could be accepted. When Strava was unreachable during that one
     * request the id stayed at zero for the entire life of the process, and the callback refused
     * every event, silently, until somebody restarted. The environment variable existed to paper
     * over exactly this.
     */
    @Test
    @DisplayName("a restart while Strava is down keeps delivering to the stored subscription")
    void theStoredIdSurvivesAnOutage() {
        when(storedSubscription.find()).thenReturn(Optional.of(4242L));
        when(client.pushSubscriptions()).thenThrow(new IllegalStateException("connection refused"));

        registrar(BASE).registerOnStartup();

        assertThat(subscription.registered())
                .as("the row is what carries push notifications through their outage")
                .isTrue();
        assertThat(subscription.id()).isEqualTo(4242L);
    }

    @Test
    @DisplayName("a newly created subscription is written down, with the address it was made for")
    void creatingOneStoresIt() {
        when(client.pushSubscriptions()).thenReturn(List.of());
        when(client.createPushSubscription(CALLBACK, "verify")).thenReturn(4242L);

        registrar(BASE).registerOnStartup();

        verify(storedSubscription).save(4242L, CALLBACK);
    }

    /**
     * The reconciliation runs once per boot, and on an ordinary boot it agrees with what is already
     * on file. Writing the same value back every start would be a pointless write and would move
     * {@code updated_at}, which is the one column an operator reads to see when anything last
     * actually changed.
     */
    @Test
    @DisplayName("an ordinary restart confirms the stored id without rewriting the row")
    void confirmingChangesNothing() {
        when(storedSubscription.find()).thenReturn(Optional.of(99L));
        when(client.pushSubscriptions()).thenReturn(List.of(node(99, CALLBACK)));

        registrar(BASE).registerOnStartup();

        assertThat(subscription.id()).isEqualTo(99L);
        verify(storedSubscription, never()).save(anyLong(), anyString());
    }

    /**
     * A domain change is the one case where the stored value is genuinely wrong, and it is the case
     * the environment variable could never handle: the old id keeps sitting in the configuration
     * while Strava delivers to a subscription that no longer exists.
     */
    @Test
    @DisplayName("moving to a new address replaces the subscription and updates the row")
    void aNewAddressUpdatesTheRow() {
        when(storedSubscription.find()).thenReturn(Optional.of(7L));
        when(client.pushSubscriptions())
                .thenReturn(List.of(node(7, "https://old-preview.example.app/webhooks/strava")));
        when(client.createPushSubscription(CALLBACK, "verify")).thenReturn(8L);

        registrar(BASE).registerOnStartup();

        verify(client).deletePushSubscription(7L);
        verify(storedSubscription).save(8L, CALLBACK);
        assertThat(subscription.id()).isEqualTo(8L);
    }

    /** Nothing stored and nothing reachable is the only state where events are genuinely refused. */
    @Test
    @DisplayName("with neither a row nor a reachable provider, nothing is registered")
    void nothingStoredAndNothingReachable() {
        when(client.pushSubscriptions()).thenThrow(new IllegalStateException("connection refused"));

        registrar(BASE).registerOnStartup();

        assertThat(subscription.registered()).isFalse();
    }
}
