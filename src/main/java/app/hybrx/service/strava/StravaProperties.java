package app.hybrx.service.strava;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strava credentials, supplied only by the environment.
 *
 * <p>There are two switches here, not one, because the feature arrives in two halves and an
 * operator can legitimately stop after the first. Connecting an account and pressing "Sync now"
 * needs nothing but OAuth. Being called by Strava the moment a workout is saved additionally needs
 * a subscription registered with them, which can only be done once the application is deployed and
 * answering — so a server that has OAuth but no webhook yet is a normal state, not a broken one.
 *
 * <p>Requiring all five values for either half would have made the manual path wait on the
 * automatic one, and hidden the connect button behind a token it does not use.
 *
 * <p>There is no subscription id here, and that is the point. It cannot be configuration: a
 * subscription is registered against a deployment that is already answering, so the id does not
 * exist at the time an environment file is written. Treating it as a setting is what kept push
 * notifications switched off - a required value that could never be filled in. It is discovered at
 * startup and stored in {@code strava_subscription}; see {@link StravaSubscription}.
 */
@ConfigurationProperties("app.strava")
public record StravaProperties(
        String clientId,
        String clientSecret,
        String webhookVerifyToken,
        String tokenEncryptionKey,
        String baseUrl) {

    /**
     * Whether an athlete can connect an account and sync on demand.
     *
     * <p>The encryption key belongs in this list: without it the OAuth tokens cannot be stored, so
     * offering the button would mean walking the athlete through Strava's consent screen only to
     * fail on the way back.
     */
    public boolean enabled() {
        return present(clientId) && present(clientSecret) && encryptionKeyWellFormed()
                && baseUrlTrusted();
    }

    /**
     * Whether the encryption key is one {@link TokenCipher} can actually use: 32 bytes of base64.
     *
     * <p>{@code present()} alone let {@code STRAVA_TOKEN_ENCRYPTION_KEY=cambiami} switch the connect
     * button on: the athlete went through Strava's consent screen and failed on the way back,
     * having already granted the permission - exactly the outcome {@link #enabled()} says it
     * exists to prevent. The real check lived in the cipher and fired at the first encryption.
     * Security audit of September 2026, B-5.
     */
    public boolean encryptionKeyWellFormed() {
        if (!present(tokenEncryptionKey)) {
            return false;
        }
        try {
            return java.util.Base64.getDecoder().decode(tokenEncryptionKey.strip()).length == 32;
        } catch (IllegalArgumentException notBase64) {
            return false;
        }
    }

    /**
     * Whether the token exchange goes where the consent screen went.
     *
     * <p>Authorisation is hard-wired to {@code https://www.strava.com}; the token exchange followed
     * this property. An altered {@code STRAVA_BASE_URL} - a compromised environment, an operator's
     * slip - would have shown the athlete the genuine consent page and sent our client secret and
     * their code somewhere else, over plain HTTP if it said so. Not reachable from a request, but
     * a configuration weakness with no check behind it. Security audit of September 2026, B-7:
     * https, and a host on the short list of Strava's own.
     */
    public boolean baseUrlTrusted() {
        if (!present(baseUrl)) {
            return false;
        }
        try {
            var url = java.net.URI.create(baseUrl.strip());
            return "https".equals(url.getScheme())
                    && url.getHost() != null
                    && TRUSTED_HOSTS.contains(url.getHost().toLowerCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    /** Strava's API host and its web host; nothing else may receive the client secret. */
    private static final java.util.Set<String> TRUSTED_HOSTS =
            java.util.Set.of("www.strava.com", "strava.com");

    /**
     * Whether a challenge from Strava carries our verify token.
     *
     * <p>An unconfigured token never matches, including against an empty candidate: otherwise a
     * server that simply has no Strava setup would confirm anybody's subscription.
     *
     * <p>The comparison is constant-time. The token is a shared secret and this endpoint is public
     * and unauthenticated, which is exactly the situation where {@code equals} leaks its answer
     * one character at a time.
     */
    public boolean verifyTokenMatches(String candidate) {
        if (!present(webhookVerifyToken) || candidate == null) {
            return false;
        }
        return MessageDigest.isEqual(webhookVerifyToken.getBytes(StandardCharsets.UTF_8),
                candidate.getBytes(StandardCharsets.UTF_8));
    }

    private boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
