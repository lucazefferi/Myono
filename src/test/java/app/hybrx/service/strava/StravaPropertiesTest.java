package app.hybrx.service.strava;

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

    /** A key the cipher can use: 32 bytes, base64. */
    private static final String KEY =
            java.util.Base64.getEncoder().encodeToString(new byte[32]);

    private static StravaProperties with(String clientId, String secret, String verifyToken,
            String encryptionKey) {
        return new StravaProperties(clientId, secret, verifyToken,
                "key".equals(encryptionKey) ? KEY : encryptionKey, "https://www.strava.com");
    }

    /**
     * <b>The key has to be usable, not merely present.</b> {@code STRAVA_TOKEN_ENCRYPTION_KEY=cambiami}
     * used to switch the connect button on, and the athlete found out on the way back from
     * Strava's consent screen - having already granted the permission. Security audit of
     * September 2026, B-5.
     */
    @Test
    @DisplayName("a malformed encryption key keeps the connect button off")
    void aMalformedKeyDisablesTheConnector() {
        assertThat(with("id", "secret", null, "cambiami").enabled()).isFalse();
        assertThat(with("id", "secret", null,
                java.util.Base64.getEncoder().encodeToString(new byte[16])).enabled())
                .as("sixteen bytes is not the AES-256 key the cipher wants").isFalse();
        assertThat(with("id", "secret", null, "key").enabled()).isTrue();
    }

    /**
     * <b>The token exchange only ever goes to Strava, over https.</b> The consent screen is
     * hard-wired; the exchange followed a property nobody validated. Security audit of September
     * 2026, B-7.
     */
    @Test
    @DisplayName("a base url that is not https on strava.com keeps the connector off")
    void anUntrustedBaseUrlDisablesTheConnector() {
        assertThat(new StravaProperties("id", "secret", null, KEY, "http://www.strava.com").enabled())
                .as("plain http would send the client secret in the clear").isFalse();
        assertThat(new StravaProperties("id", "secret", null, KEY, "https://strava.example.net").enabled())
                .as("another host would receive the client secret and the code").isFalse();
        assertThat(new StravaProperties("id", "secret", null, KEY, "https://www.strava.com").enabled())
                .isTrue();
        assertThat(new StravaProperties("id", "secret", null, KEY, "https://www.strava.com/").enabled())
                .isTrue();
    }

    @Test
    @DisplayName("connecting an account needs OAuth only, not the webhook token")
    void manualSyncNeedsOnlyOauthSecrets() {
        assertThat(with("id", "secret", null, "key").enabled()).isTrue();
        assertThat(with("id", "secret", "", "key").enabled()).isTrue();
    }

    @Test
    @DisplayName("no OAuth secret, no connect button")
    void everyOauthSecretIsRequired() {
        assertThat(with(null, "secret", "verify", "key").enabled()).isFalse();
        assertThat(with("id", null, "verify", "key").enabled()).isFalse();
        // Without the encryption key the tokens cannot be stored, so offering the button would
        // send the athlete through Strava's consent screen only to fail on the way back.
        assertThat(with("id", "secret", "verify", null).enabled()).isFalse();
        assertThat(with("id", "secret", "verify", "  ").enabled()).isFalse();
    }

    @Test
    @DisplayName("an unconfigured verify token matches nothing, not even an empty challenge")
    void verifyTokenNeverMatchesWhenUnset() {
        StravaProperties unset = with("id", "secret", null, "key");
        assertThat(unset.verifyTokenMatches(null)).isFalse();
        assertThat(unset.verifyTokenMatches("")).isFalse();
        assertThat(unset.verifyTokenMatches("anything")).isFalse();

        StravaProperties set = with("id", "secret", "verify", "key");
        assertThat(set.verifyTokenMatches("verify")).isTrue();
        assertThat(set.verifyTokenMatches("Verify")).isFalse();
        assertThat(set.verifyTokenMatches(null)).isFalse();
    }
}
