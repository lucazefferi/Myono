package app.hybrx.security;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.model.AccountStatus;
import app.hybrx.model.Role;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.RateLimiter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real security filters + Flyway + PostgreSQL: no H2 substitute for isolation and upsert tests. */
@SpringBootTest(properties = "app.health.enabled=true")
@AutoConfigureMockMvc
@RequiresDocker
class HealthSyncIT extends DatabaseIntegrationTestBase {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository users;
    @Autowired RateLimiter limits;
    private CurrentUserPrincipal first;
    private CurrentUserPrincipal second;

    @BeforeEach
    void setup() {
        limits.reset();
        first = athlete();
        second = athlete();
    }

    private CurrentUserPrincipal athlete() {
        var id = UUID.randomUUID();
        var email = id + "@example.com";
        var account = new UserAccount(id, email, "unused-test-hash", "Test athlete", Instant.now());
        account.setBirthDate(LocalDate.of(1990, 1, 1));
        account.setAccountStatus(AccountStatus.ACTIVE);
        account.markOnboardingDone();
        account.setTimeZone("Europe/Rome");
        users.saveAndFlush(account);
        return new CurrentUserPrincipal(new CurrentUser(id, email, "Test athlete", Role.USER), "unused-test-hash", true);
    }

    private record Read(MockHttpSession session, JsonNode context) {}

    private Read context(CurrentUserPrincipal who) throws Exception {
        var result = mvc.perform(post("/api/health/context").servletPath("/api/health/context")
                        .with(user(who)).with(csrf()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.workoutWindow").exists())
                .andExpect(jsonPath("$.workoutsEnabled").doesNotExist())
                .andReturn();
        return new Read((MockHttpSession) result.getRequest().getSession(),
                json.readTree(result.getResponse().getContentAsString()));
    }

    private String body(Read read, Object count) throws Exception {
        String date = read.context().get("windows").get(0).get("date").asText();
        return json.writeValueAsString(Map.of("ticket", read.context().get("ticket").asText(),
                "provider", "HEALTHKIT", "days", List.of(Map.of("date", date, "steps", count))));
    }

    private MockHttpServletRequestBuilder upload(Read read, CurrentUserPrincipal who, String body) {
        return post("/api/health/steps").servletPath("/api/health/steps").session(read.session())
                .with(user(who)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String workoutBody(Read read, String provider, String externalId) throws Exception {
        Instant windowStart = Instant.parse(
                read.context().get("workoutWindow").get("start").asText());
        Instant start = windowStart.plusSeconds(86400);
        Map<String, Object> workout = Map.ofEntries(
                Map.entry("externalId", externalId),
                Map.entry("title", "Morning Run"),
                Map.entry("originalAppId", "com.apple.health"),
                Map.entry("startTime", start.toString()),
                Map.entry("endTime", start.plusSeconds(3600).toString()),
                Map.entry("sportType", "RUNNING"),
                Map.entry("movingTimeSeconds", 3500),
                Map.entry("distanceMeters", 10000),
                Map.entry("averageHeartRate", 145),
                Map.entry("maxHeartRate", 171),
                Map.entry("averagePowerWatts", 245),
                Map.entry("maxPowerWatts", 510),
                Map.entry("averageCadenceSpm", 176),
                Map.entry("elevationGainMeters", 52),
                Map.entry("calories", 620));
        return json.writeValueAsString(Map.of(
                "ticket", read.context().get("ticket").asText(),
                "provider", provider,
                "workouts", List.of(workout)));
    }

    private MockHttpServletRequestBuilder uploadWorkouts(
            Read read, CurrentUserPrincipal who, String body) {
        return post("/api/health/workouts").servletPath("/api/health/workouts")
                .session(read.session()).with(user(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void connectionsRendersTheOptInCardWithExternalCspCompatibleAssets() throws Exception {
        var response = mvc.perform(get("/connections").with(user(first)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(response).contains("data-health-card", "data-health-consent", "data-health-confirm",
                "data-health-workout-consent", "data-health-workout-confirm",
                "href=\"/css/health-sync-", "src=\"/js/health-sync-", "data-health-sync disabled",
                "data-health-workout-sync disabled");
        assertThat(response).doesNotContain("??health.");
    }

    @Test
    void replayIsIdempotentAndOtherAthletesCannotReadOrDeleteTheData() throws Exception {
        var read = context(first);
        String payload = body(read, 1234);
        mvc.perform(upload(read, first, payload)).andExpect(status().isOk());
        mvc.perform(upload(read, first, payload)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_daily_steps WHERE user_id = ?",
                Integer.class, first.userId())).isEqualTo(1);
        mvc.perform(get("/api/health/steps").servletPath("/api/health/steps").with(user(second)))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(delete("/api/health/steps").servletPath("/api/health/steps").with(user(second)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/health/steps").servletPath("/api/health/steps").with(user(first)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].steps").value(1234));
    }

    @Test
    void aReadCannotBeReassignedToAnotherAccount() throws Exception {
        var read = context(first);
        mvc.perform(upload(read, second, body(read, 1234))).andExpect(status().isConflict());
    }

    @Test
    void workoutReplayIsIdempotentTenantScopedAndKeepsTheStravaEquivalentMetrics() throws Exception {
        var read = context(first);
        String payload = workoutBody(read, "HEALTHKIT", "apple-workout-1");
        mvc.perform(uploadWorkouts(read, first, payload)).andExpect(status().isOk());
        mvc.perform(uploadWorkouts(read, first, payload)).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM activity_sources
                WHERE user_id = ? AND provider = 'HEALTHKIT' AND external_id = 'apple-workout-1'
                """, Integer.class, first.userId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM activities
                WHERE user_id = ? AND source = 'HEALTHKIT' AND external_id = 'apple-workout-1'
                """, Integer.class, first.userId())).isEqualTo(1);
        Map<String, Object> stored = jdbc.queryForMap("""
                SELECT duration_s, moving_time_s, distance_m, avg_hr, max_hr,
                       avg_pace_s_km, avg_power_w, max_power_w, avg_cadence,
                       elevation_gain_m, calories
                FROM activities
                WHERE user_id = ? AND external_id = 'apple-workout-1'
                """, first.userId());
        assertThat(stored.get("duration_s")).isEqualTo(3600);
        assertThat(stored.get("moving_time_s")).isEqualTo(3500);
        assertThat(stored.get("distance_m").toString()).isEqualTo("10000.0");
        assertThat(((Number) stored.get("avg_hr")).intValue()).isEqualTo(145);
        assertThat(((Number) stored.get("max_hr")).intValue()).isEqualTo(171);
        assertThat(stored.get("avg_pace_s_km").toString()).isEqualTo("350.0");
        assertThat(((Number) stored.get("avg_power_w")).intValue()).isEqualTo(245);
        assertThat(((Number) stored.get("max_power_w")).intValue()).isEqualTo(510);
        assertThat(((Number) stored.get("avg_cadence")).intValue()).isEqualTo(88);
        assertThat(stored.get("elevation_gain_m").toString()).isEqualTo("52.0");
        assertThat(stored.get("calories")).isEqualTo(620);

        mvc.perform(uploadWorkouts(read, second, payload)).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM activity_sources WHERE user_id = ?",
                Integer.class, second.userId())).isZero();
    }

    @Test
    void athleteCanEraseOneNativeWorkoutProvider() throws Exception {
        var read = context(first);
        mvc.perform(uploadWorkouts(read, first,
                workoutBody(read, "HEALTH_CONNECT", "android-workout-1")))
                .andExpect(status().isOk());

        mvc.perform(delete("/api/health/workouts/HEALTH_CONNECT")
                        .servletPath("/api/health/workouts/HEALTH_CONNECT")
                        .session(read.session()).with(user(first)).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.removed").value(1));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM activity_sources WHERE user_id = ? AND provider = 'HEALTH_CONNECT'",
                Integer.class, first.userId())).isZero();
    }

    @Test
    void requiresAuthenticationAndCsrf() throws Exception {
        mvc.perform(get("/api/health/steps").servletPath("/api/health/steps"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/api/health/context").servletPath("/api/health/context").with(user(first)))
                // The application's anonymous CSRF handler returns a fresh login instead of a dead-end 403.
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login?expired"));
    }

    @Test
    void rejectsOversizedMalformedAndOutOfRangeInput() throws Exception {
        var read = context(first);
        mvc.perform(upload(read, first, body(read, -1))).andExpect(status().isBadRequest());
        mvc.perform(upload(read, first, body(read, 200001))).andExpect(status().isBadRequest());
        mvc.perform(upload(read, first, body(read, 12.5))).andExpect(status().isBadRequest());
        mvc.perform(upload(read, first, body(read, "12"))).andExpect(status().isBadRequest());
        mvc.perform(upload(read, first, "{broken"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_HEALTH_DATA"));
        mvc.perform(upload(read, first, " ".repeat(4097))).andExpect(status().isPayloadTooLarge());

        String workout = workoutBody(read, "HEALTHKIT", "strict-number");
        mvc.perform(uploadWorkouts(read, first,
                workout.replace("\"movingTimeSeconds\":3500", "\"movingTimeSeconds\":\"3500\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void deletingDataAlsoInvalidatesThePendingRead() throws Exception {
        var read = context(first);
        mvc.perform(delete("/api/health/steps").servletPath("/api/health/steps")
                .session(read.session()).with(user(first)).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(upload(read, first, body(read, 1234))).andExpect(status().isConflict());
    }

    @Test
    void excessiveRequestsStopBeforeDatabaseWork() throws Exception {
        for (int i = 0; i < 12; i++) {
            mvc.perform(get("/api/health/steps").servletPath("/api/health/steps").with(user(first)))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/health/steps").servletPath("/api/health/steps").with(user(first)))
                .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After", "60"));
    }
}
