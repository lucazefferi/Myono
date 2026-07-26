package app.koraei.service.strava;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Configuration is disabled until all secrets are supplied by the environment. */
@ConfigurationProperties("app.strava")
public record StravaProperties(
        String clientId,
        String clientSecret,
        String webhookVerifyToken,
        String tokenEncryptionKey,
        long subscriptionId,
        String baseUrl) {

    public boolean enabled() {
        return present(clientId) && present(clientSecret) && present(webhookVerifyToken)
                && present(tokenEncryptionKey);
    }

    private boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
