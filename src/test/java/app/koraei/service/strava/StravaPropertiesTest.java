package app.koraei.service.strava;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The two halves of the connector switch on independently, and this is what pins that apart.
 *
 * <p>It used to be one flag over all four secrets, which made the connect button wait on a webhook
 * verify token it never uses — and the webhook cannot be registered at all until the application is
 * already deployed, so the strict version made the first half of the feature depend on the second.
 */
class StravaPropertiesTest {

    private static StravaProperties with(String clientId, String secret, String verifyToken,
            String encryptionKey, long subscriptionId) {
        return new StravaProperties(clientId, secret, verifyToken, encryptionKey, subscriptionId,
                "https://www.strava.com");
    }

    @Test
    @DisplayName("connecting an account needs OAuth only, not the webhook token")
    void manualSyncNeedsOnlyOauthSecrets() {
        assertThat(with("id", "secret", null, "key", 0).enabled()).isTrue();
        assertThat(with("id", "secret", "", "key", 0).enabled()).isTrue();
    }

    @Test
    @DisplayName("no OAuth secret, no connect button")
    void everyOauthSecretIsRequired() {
        assertThat(with(null, "secret", "verify", "key", 1).enabled()).isFalse();
        assertThat(with("id", null, "verify", "key", 1).enabled()).isFalse();
        // Without the encryption key the tokens cannot be stored, so offering the button would
        // send the athlete through Strava's consent screen only to fail on the way back.
        assertThat(with("id", "secret", "verify", null, 1).enabled()).isFalse();
        assertThat(with("id", "secret", "verify", "  ", 1).enabled()).isFalse();
    }

    @Test
    @DisplayName("the webhook stays off until a subscription is actually registered")
    void webhookNeedsTokenAndSubscriptionId() {
        assertThat(with("id", "secret", "verify", "key", 0).webhookEnabled()).isFalse();
        assertThat(with("id", "secret", null, "key", 7).webhookEnabled()).isFalse();
        assertThat(with("id", "secret", "verify", "key", 7).webhookEnabled()).isTrue();
    }

    @Test
    @DisplayName("an unconfigured verify token matches nothing, not even an empty challenge")
    void verifyTokenNeverMatchesWhenUnset() {
        StravaProperties unset = with("id", "secret", null, "key", 0);
        assertThat(unset.verifyTokenMatches(null)).isFalse();
        assertThat(unset.verifyTokenMatches("")).isFalse();
        assertThat(unset.verifyTokenMatches("anything")).isFalse();

        StravaProperties set = with("id", "secret", "verify", "key", 0);
        assertThat(set.verifyTokenMatches("verify")).isTrue();
        assertThat(set.verifyTokenMatches("Verify")).isFalse();
        assertThat(set.verifyTokenMatches(null)).isFalse();
    }
}
