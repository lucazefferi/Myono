package app.hybrx.service.strava;

import tools.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/** The only class that knows Strava's HTTP and JSON shapes. */
@Component
public class StravaClient {

    private final RestClient http;
    private final StravaProperties properties;

    public StravaClient(RestClient stravaRestClient, StravaProperties properties) {
        this.http = stravaRestClient;
        this.properties = properties;
    }

    public Tokens exchange(String code) {
        return tokenRequest("authorization_code", code);
    }

    public Tokens refresh(String refreshToken) {
        return tokenRequest("refresh_token", refreshToken);
    }

    public List<JsonNode> activities(String accessToken, Instant after) {
        JsonNode response = http.get()
                .uri(uri -> uri.path("/api/v3/athlete/activities")
                        .queryParam("after", after.getEpochSecond()).queryParam("per_page", 100).build())
                .header("Authorization", "Bearer " + accessToken)
                .retrieve().body(JsonNode.class);
        List<JsonNode> result = new ArrayList<>();
        if (response != null && response.isArray()) {
            response.forEach(result::add);
        }
        return result;
    }

    public JsonNode activity(String accessToken, long id) {
        return http.get().uri("/api/v3/activities/{id}", id)
                .header("Authorization", "Bearer " + accessToken)
                .retrieve().body(JsonNode.class);
    }

    /**
     * One activity's streams: its second-by-second series, keyed by type ({@link StravaStreams}).
     *
     * <p>A 404 when Strava has none - a workout typed in on its site - which the caller treats as an
     * answer rather than a failure.
     */
    public JsonNode streams(String accessToken, long id) {
        return http.get()
                .uri(uri -> uri.path("/api/v3/activities/{id}/streams")
                        .queryParam("keys", StravaStreams.KEYS)
                        .queryParam("key_by_type", true)
                        .build(id))
                .header("Authorization", "Bearer " + accessToken)
                .retrieve().body(JsonNode.class);
    }

    /**
     * Tells Strava to forget this authorization.
     *
     * <p>{@code /oauth/revoke} rather than {@code /oauth/deauthorize}: since 1 June 2026 revoke is
     * the endpoint Strava recommends, and deauthorize is the legacy path it replaced. Both still
     * answer today, which is exactly why this is worth writing down — nothing would have failed to
     * tell us we were on the old one.
     */
    public void revoke(String accessToken) {
        http.post().uri("/oauth/revoke")
                .header("Authorization", "Bearer " + accessToken)
                .retrieve().toBodilessEntity();
    }

    /**
     * The push subscriptions this application has registered with Strava.
     *
     * <p>Client credentials, not an athlete token: a subscription belongs to the application, and
     * there is exactly one of them however many athletes have connected.
     *
     * <p>Asked before creating one, because Strava refuses a second and answers with a 400 that
     * reads like a configuration error. Listing first turns a redeploy into a no-op.
     */
    public List<JsonNode> pushSubscriptions() {
        JsonNode response = http.get()
                .uri(uri -> uri.path("/api/v3/push_subscriptions")
                        .queryParam("client_id", properties.clientId())
                        .queryParam("client_secret", properties.clientSecret())
                        .build())
                .retrieve().body(JsonNode.class);
        List<JsonNode> result = new ArrayList<>();
        if (response != null && response.isArray()) {
            response.forEach(result::add);
        }
        return result;
    }

    /**
     * Registers the callback, and returns the id Strava assigns it.
     *
     * <p>Strava verifies the callback synchronously inside this call: it issues a GET to
     * {@code callbackUrl} carrying the verify token and a challenge, and only answers this POST
     * once our own handshake has replied correctly. So a failure here usually means the callback is
     * not reachable from the internet, not that the credentials are wrong — which is worth knowing
     * before reading the error.
     */
    public long createPushSubscription(String callbackUrl, String verifyToken) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("client_id", properties.clientId());
        form.add("client_secret", properties.clientSecret());
        form.add("callback_url", callbackUrl);
        form.add("verify_token", verifyToken);
        JsonNode json = http.post().uri("/api/v3/push_subscriptions")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(JsonNode.class);
        return json == null ? 0 : json.path("id").asLong(0);
    }

    /** Removes a subscription, so a callback that has moved can be registered at its new address. */
    public void deletePushSubscription(long subscriptionId) {
        http.delete()
                .uri(uri -> uri.path("/api/v3/push_subscriptions/{id}")
                        .queryParam("client_id", properties.clientId())
                        .queryParam("client_secret", properties.clientSecret())
                        .build(subscriptionId))
                .retrieve().toBodilessEntity();
    }

    private Tokens tokenRequest(String grantType, String credential) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("client_id", properties.clientId());
        form.add("client_secret", properties.clientSecret());
        form.add("grant_type", grantType);
        form.add(grantType.equals("authorization_code") ? "code" : "refresh_token", credential);
        JsonNode json = http.post().uri("/oauth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(JsonNode.class);
        if (json == null || !json.hasNonNull("access_token") || !json.hasNonNull("refresh_token")) {
            throw new IllegalStateException("Strava returned an incomplete token response");
        }
        long athleteId = json.path("athlete").path("id").asLong(0);
        return new Tokens(json.get("access_token").asString(""), json.get("refresh_token").asString(""),
                Instant.ofEpochSecond(json.path("expires_at").asLong(0L)), athleteId);
    }

    public record Tokens(String accessToken, String refreshToken, Instant expiresAt, long athleteId) {
    }
}
