package app.myono.security;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.model.AccountStatus;
import app.myono.model.Role;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.util.RateLimiter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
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
        return new CurrentUserPrincipal(new CurrentUser(id, email, "Test athlete", Role.USER), "unused-test-hash", app.myono.model.AccountStatus.ACTIVE);
    }

    private record Read(MockHttpSession session, JsonNode context) {}

    /**
     * Il sì alle quattro conferme, poi il biglietto. Il sì prima: dal taglio 9 (27/09, D6) il consenso è il
     * cancello della lettura, e senza il contesto risponde 409 {@code CONSENT} - prima un caricamento
     * scriveva da sé il consenso che mancava, e queste prove non lo davano mai. Dal 25/10 un consenso per
     * lettura, dato dal suo interruttore in «I tuoi consensi».
     */
    private Read context(CurrentUserPrincipal who) throws Exception {
        for (String read : List.of("passi", "calorie", "sonno", "allenamenti")) {
            mvc.perform(post("/consensi/" + read + "/consenso").with(user(who)).with(csrf()))
                    .andExpect(status().is3xxRedirection());
        }
        var result = mvc.perform(post("/api/health/context")
                        .with(user(who)).with(csrf()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.workoutWindow").exists())
                .andExpect(jsonPath("$.workoutsEnabled").doesNotExist())
                .andReturn();
        return new Read((MockHttpSession) result.getRequest().getSession(),
                json.readTree(result.getResponse().getContentAsString()));
    }

    private String body(Read read, Object count) throws Exception {
        String date = read.context().get("windows").get(0).get("date").asString("");
        return json.writeValueAsString(Map.of("ticket", read.context().get("ticket").asString(""),
                "consent", true,
                "provider", "HEALTHKIT", "days", List.of(Map.of("date", date, "steps", count))));
    }

    private AbstractMockHttpServletRequestBuilder<?> upload(Read read, CurrentUserPrincipal who, String body) {
        return post("/api/health/steps").session(read.session())
                .with(user(who)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String workoutBody(Read read, String provider, String externalId) throws Exception {
        Instant windowStart = Instant.parse(
                read.context().get("workoutWindow").get("start").asString(""));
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
                "ticket", read.context().get("ticket").asString(""),
                "consent", true,
                "provider", provider,
                "workouts", List.of(workout)));
    }

    private AbstractMockHttpServletRequestBuilder<?> uploadWorkouts(
            Read read, CurrentUserPrincipal who, String body) {
        return post("/api/health/workouts")
                .session(read.session()).with(user(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void connectionsRendersTheOptInCardWithExternalCspCompatibleAssets() throws Exception {
        var response = mvc.perform(get("/connections").with(user(first)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        // Gli attributi della carta di oggi: una lettura sola, un comando per
        // cancellare tutto. La carta di prima (un consenso e un bottone per ambito) non c'e' piu'
        // dal 21/09, e questa prova la cercava ancora: la CI era rossa per questo (S-002).
        // Dal taglio 9 (27/09, D5) la cancellazione non e' piu' una conferma della carta ma un modulo
        // vero in un foglio, fuori dalla carta: data-health-confirm non c'e' piu'.
        assertThat(response).contains("data-health-card", "data-health-sync-root",
                "data-health-sync",
                "href=\"/css/health-sync-", "src=\"/js/health-sync-");
        assertThat(response).doesNotContain("??health.");
    }

    /**
     * Un caricamento ripetuto scrive una riga, e un'altra atleta non la legge. Si leggeva con
     * {@code GET /api/health/steps}, tolto con T9-D7 (27/09): la lettura vera è la pagina, che il server
     * scrive per chi la chiede.
     */
    @Test
    void replayIsIdempotentAndOtherAthletesCannotReadTheData() throws Exception {
        var read = context(first);
        String payload = body(read, 1234);
        mvc.perform(upload(read, first, payload)).andExpect(status().isOk());
        mvc.perform(upload(read, first, payload)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT steps FROM health_daily_steps WHERE user_id = ?",
                Integer.class, first.userId())).isEqualTo(1234);
        mvc.perform(get("/connections").with(user(second)))
                .andExpect(status().isOk()).andExpect(model().attribute("healthSteps", List.of()));
    }

    /**
     * «Elimina i dati importati» dalla pagina, il modulo vero del taglio 9 (D5, 27/09): cancella solo i
     * dati di chi lo manda, e torna alla pagina.
     */
    @Test
    void theFormOnThePageErasesOnlyTheSendersData() throws Exception {
        var read = context(first);
        mvc.perform(upload(read, first, body(read, 1234))).andExpect(status().isOk());

        context(second);
        mvc.perform(post("/connections/phone/erase").with(user(second)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/connections"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_daily_steps WHERE user_id = ?",
                Integer.class, first.userId())).as("i passi della prima, dopo l'invio della seconda").isEqualTo(1);
        // E i suoi consensi: il ritiro è la query più distruttiva del taglio (consensi dell'art. 9 di un'altra
        // persona), e una prova che guardava solo i passi restava verde con un ritiro di tutte le atlete
        // (verifiche del taglio 9, M19).
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_consents WHERE user_id = ?",
                Integer.class, first.userId())).as("i consensi della prima, dopo l'invio della seconda").isEqualTo(4);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_consents WHERE user_id = ?",
                Integer.class, second.userId())).as("e quelli della seconda, ritirati").isZero();

        mvc.perform(post("/connections/phone/erase").with(user(first)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/connections"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_daily_steps WHERE user_id = ?",
                Integer.class, first.userId())).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_consents WHERE user_id = ?",
                Integer.class, first.userId())).as("e i consensi, ritirati").isZero();
    }

    @Test
    void aReadCannotBeReassignedToAnotherAccount() throws Exception {
        var read = context(first);
        mvc.perform(upload(read, second, body(read, 1234))).andExpect(status().isConflict());
    }

    @Test
    void workoutReplayIsIdempotentTenantScopedAndKeepsTheFullWorkoutMetrics() throws Exception {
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

    /**
     * Il telefono rilegge ogni volta gli ultimi trenta giorni: un allenamento gia' arrivato torna, e
     * quello che porta di nuovo - la potenza e la cadenza, qui - entra; quello che c'era resta. Chiesto
     * il 24/09: <i>«quando ci sono o si ricevono dopo si fa il solito merge dei dati»</i>, <i>«anche da
     * kit e health»</i>. Prima l'allenamento gia' noto si saltava per intero.
     */
    @Test
    void aWorkoutSentAgainFillsWhatItLackedAndKeepsWhatItHad() throws Exception {
        var read = context(first);
        String full = workoutBody(read, "HEALTH_CONNECT", "android-late-power");
        String bare = withWorkout(full, workout -> workout
                .without(List.of("averagePowerWatts", "maxPowerWatts", "averageCadenceSpm")));

        mvc.perform(uploadWorkouts(read, first, bare)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("""
                SELECT avg_power_w FROM activities WHERE user_id = ? AND external_id = 'android-late-power'
                """, Integer.class, first.userId())).isNull();

        mvc.perform(uploadWorkouts(read, first, full)).andExpect(status().isOk());
        mvc.perform(uploadWorkouts(read, first, withWorkout(full,
                workout -> workout.put("averagePowerWatts", 300)))).andExpect(status().isOk());

        Map<String, Object> workout = jdbc.queryForMap("""
                SELECT avg_power_w, max_power_w, avg_cadence, avg_hr FROM activities
                WHERE user_id = ? AND external_id = 'android-late-power'
                """, first.userId());
        assertThat(((Number) workout.get("avg_power_w")).intValue()).as("la prima arrivata").isEqualTo(245);
        assertThat(((Number) workout.get("max_power_w")).intValue()).isEqualTo(510);
        assertThat(((Number) workout.get("avg_cadence")).intValue()).as("per gamba").isEqualTo(88);
        assertThat(((Number) workout.get("avg_hr")).intValue()).isEqualTo(145);
        Map<String, Object> observation = jdbc.queryForMap("""
                SELECT avg_power_w, avg_cadence FROM activity_sources
                WHERE user_id = ? AND provider = 'HEALTH_CONNECT' AND external_id = 'android-late-power'
                """, first.userId());
        assertThat(((Number) observation.get("avg_power_w")).intValue()).isEqualTo(245);
        assertThat(((Number) observation.get("avg_cadence")).intValue()).isEqualTo(88);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, first.userId()))
                .as("sempre un allenamento solo").isEqualTo(1);
    }

    /**
     * Il segno «già nelle attive del giorno del telefono» (V243, 20/11): arriva sull'osservazione del telefono, anche
     * per un allenamento già arrivato; solo un booleano JSON.
     */
    @Test
    void theSignOfThePhoneDayReachesTheObservation() throws Exception {
        var read = context(first);
        String full = workoutBody(read, "HEALTHKIT", "watch-gym");
        mvc.perform(uploadWorkouts(read, first, full)).andExpect(status().isOk());
        String inTheDay = """
                SELECT in_phone_day FROM activity_sources
                WHERE user_id = ? AND provider = 'HEALTHKIT' AND external_id = 'watch-gym'
                """;
        assertThat(jdbc.queryForObject(inTheDay, Boolean.class, first.userId())).as("un'app di prima: niente").isNull();

        mvc.perform(uploadWorkouts(read, first, withWorkout(full, workout -> workout.put("inThePhoneDay", true))))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject(inTheDay, Boolean.class, first.userId())).isTrue();

        mvc.perform(uploadWorkouts(read, first, withWorkout(full, workout -> workout.put("inThePhoneDay", "true"))))
                .andExpect(status().isBadRequest());
    }

    /** Il corpo di una lettura con il primo allenamento cambiato. */
    private String withWorkout(String body, java.util.function.Consumer<tools.jackson.databind.node.ObjectNode> change)
            throws Exception {
        var tree = (tools.jackson.databind.node.ObjectNode) json.readTree(body);
        change.accept((tools.jackson.databind.node.ObjectNode) tree.get("workouts").get(0));
        return json.writeValueAsString(tree);
    }

    @Test
    void athleteCanEraseEverythingTheirPhoneSent() throws Exception {
        var read = context(first);
        mvc.perform(uploadWorkouts(read, first,
                workoutBody(read, "HEALTH_CONNECT", "android-workout-1")))
                .andExpect(status().isOk());

        mvc.perform(post("/connections/phone/erase")
                        .session(read.session()).with(user(first)).with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM activity_sources WHERE user_id = ? AND provider = 'HEALTH_CONNECT'",
                Integer.class, first.userId())).isZero();
    }

    @Test
    void requiresAuthenticationAndCsrf() throws Exception {
        mvc.perform(post("/api/health/context").with(csrf()))
                .andExpect(status().is3xxRedirection());
        mvc.perform(post("/api/health/context").with(user(first)))
                // Signed in and without a token: the ordinary 403, since 14/11 on both doors (StaleVisit asks who is
                // refused first, as the access-denied handler does). health-sync.js reads a 403 as it reads a redirect,
                // «sign in again»; a stranger without a token still gets the sign-in page (the first request above).
                .andExpect(status().isForbidden());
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
        mvc.perform(post("/connections/phone/erase")
                .session(read.session()).with(user(first)).with(csrf())).andExpect(status().is3xxRedirection());
        mvc.perform(upload(read, first, body(read, 1234))).andExpect(status().isConflict());
    }

    /**
     * Dodici richieste al minuto, e la tredicesima si ferma prima del database.
     *
     * <p>Il minuto è quello dell'orologio ({@code date_trunc('minute', now())}): la prova mandava dodici richieste e
     * aspettava il 429 alla tredicesima, e quando il minuto cambiava a metà il conto ripartiva e la tredicesima era un
     * 409 - una volta ogni tanto, nella suite completa (25/10). Ora il cambio di minuto la prova lo fa da sé, spostando
     * indietro la finestra dopo sei richieste, e va avanti fino al primo 429: prima ci sono solo 409, almeno i sei del
     * minuto di prima e i dodici di quello nuovo, e il minuto del 429 ne ha contati dodici - il rifiuto non si conta. Un
     * cambio di minuto vero in mezzo aggiunge 409, e non cambia niente di quello che si guarda.
     */
    @Test
    void excessiveRequestsStopBeforeDatabaseWork() throws Exception {
        int conflicts = 0;
        org.springframework.test.web.servlet.MvcResult refused = null;
        for (int i = 0; i < 40 && refused == null; i++) {
            if (i == 6) {
                jdbc.update("UPDATE health_request_limits SET window_start = window_start - interval '1 minute' "
                        + "WHERE user_id = ?", first.userId());
            }
            var answer = mvc.perform(post("/api/health/context").with(user(first)).with(csrf())).andReturn();
            if (answer.getResponse().getStatus() == 429) {
                refused = answer;
            } else {
                assertThat(answer.getResponse().getStatus()).as("prima del tetto, il consenso che manca").isEqualTo(409);
                conflicts++;
            }
        }
        assertThat(refused).as("il tetto arriva").isNotNull();
        assertThat(refused.getResponse().getHeader("Retry-After")).isEqualTo("60");
        assertThat(conflicts).as("il minuto di prima e dodici di quello nuovo").isGreaterThanOrEqualTo(18);
        assertThat(jdbc.queryForObject("""
                SELECT request_count FROM health_request_limits WHERE user_id = ? AND scope = 'health'
                 ORDER BY window_start DESC LIMIT 1""", Integer.class, first.userId()))
                .as("il minuto del rifiuto ne ha contati dodici").isEqualTo(12);
    }

    /**
     * Le tre API della salute che non scrivono non ci sono più (T9-D7, Luca, 27/09: <i>«Ok togli le api
     * salute»</i>): dal taglio 9 nessuna pagina le chiamava - «I dati letti» li scrive il server, e la pagina
     * cancella con {@code POST /connections/phone/erase}, che funziona anche senza script - e nessuna app nativa.
     * Restano quelle che scrivono: consenso, contesto, passi, notti, allenamenti.
     */
    @Test
    void theThreeRoutesThatDoNotWriteAreGone() throws Exception {
        var read = context(first);
        mvc.perform(upload(read, first, body(read, 1234))).andExpect(status().isOk());

        assertThat(mvc.perform(get("/api/health/steps").with(user(first))).andReturn().getResponse().getStatus())
                .as("GET /api/health/steps").isIn(404, 405);
        assertThat(mvc.perform(get("/api/health/sleep").with(user(first))).andReturn().getResponse().getStatus())
                .as("GET /api/health/sleep").isIn(404, 405);
        assertThat(mvc.perform(delete("/api/health/imports").with(user(first)).with(csrf()))
                .andReturn().getResponse().getStatus()).as("DELETE /api/health/imports").isIn(404, 405);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_daily_steps WHERE user_id = ?",
                Integer.class, first.userId())).as("e niente cancellato").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_consents WHERE user_id = ?",
                Integer.class, first.userId())).isEqualTo(4);
    }
}
