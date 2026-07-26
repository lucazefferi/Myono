package app.koraei.service.strava;

import com.fasterxml.jackson.databind.JsonNode;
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
        return new Tokens(json.get("access_token").asText(), json.get("refresh_token").asText(),
                Instant.ofEpochSecond(json.path("expires_at").asLong()), athleteId);
    }

    public record Tokens(String accessToken, String refreshToken, Instant expiresAt, long athleteId) {
    }
}
