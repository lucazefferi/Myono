package app.koraei.service.strava;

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
 */
@ConfigurationProperties("app.strava")
public record StravaProperties(
        String clientId,
        String clientSecret,
        String webhookVerifyToken,
        String tokenEncryptionKey,
        long subscriptionId,
        String baseUrl) {

    /**
     * Whether an athlete can connect an account and sync on demand.
     *
     * <p>The encryption key belongs in this list: without it the OAuth tokens cannot be stored, so
     * offering the button would mean walking the athlete through Strava's consent screen only to
     * fail on the way back.
     */
    public boolean enabled() {
        return present(clientId) && present(clientSecret) && present(tokenEncryptionKey);
    }

    /**
     * Whether Strava's push notifications are accepted.
     *
     * <p>The subscription id is what an unsigned public callback is checked against, and there is
     * no useful default: {@code 0} means "no subscription registered", and every event is refused
     * until a real one is configured.
     */
    public boolean webhookEnabled() {
        return present(webhookVerifyToken) && subscriptionId > 0;
    }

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
