package app.hybrx.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.model.Role;
import app.hybrx.service.GdprService;
import app.hybrx.service.HealthReadPlan;
import app.hybrx.service.HealthStepsService;
import app.hybrx.util.RateLimiter;

/**
 * Un consenso ai dati della salute ritirato non torna da solo (taglio 9, D6, 27/09), su PostgreSQL.
 *
 * <p><b>Prima.</b> Il server accettava un caricamento dal telefono con {@code consent: true} nel corpo e lo
 * registrava ({@code HealthConsentRepository.record}, un {@code INSERT … ON CONFLICT}) senza guardare se il
 * consenso c'era ancora. La home rimasta aperta nell'app, al primo ritorno in primo piano, rileggeva il
 * telefono, ricaricava e <b>riscriveva il consenso</b> che l'atleta aveva appena ritirato su un altro
 * dispositivo - con «Elimina i dati importati» o con «Ricomincia da zero». E un consenso dato al testo di
 * prima (S-130) bastava per caricare.
 *
 * <p><b>E con due transazioni intrecciate</b> (critica al piano, E1): chi cancellava toglieva prima i dati e
 * poi il consenso. La {@code DELETE} dei passi non vedeva le righe di un caricamento non ancora chiuso, e
 * restavano; poi il consenso se ne andava. Il consenso ritirato, con dentro i dati appena letti. Ora il
 * consenso fa da cancello e si prende per primo da tutte e due le parti: il caricamento lo aggiorna
 * ({@code UPDATE … WHERE text_version >= …}, zero righe è il 409 {@code CONSENT}), chi cancella lo toglie per
 * primo e aspetta la fine del caricamento, poi porta via anche quello che ha scritto.
 *
 * <p>Costruita per non bloccarsi: ogni attesa ha un tetto, e il caricamento chiude quando la cancellazione
 * aspetta davvero sul lucchetto ({@code pg_stat_activity}) o ha già finito - mai dopo un'attesa scelta a
 * occhio.
 */
@SpringBootTest(properties = "app.health.enabled=true")
@AutoConfigureMockMvc
@RequiresDocker
class AWithdrawnConsentIsNotGivenBackIT extends DatabaseIntegrationTestBase {

    private static final String PASSWORD = "Allenamento-di-prova-1";

    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RateLimiter limits;
    @Autowired private PasswordEncoder passwords;
    @Autowired private GdprService gdpr;
    @Autowired private HealthStepsService steps;
    @Autowired private TransactionTemplate transactions;

    private UUID athlete;
    private CurrentUserPrincipal who;

    @BeforeEach
    void anAthlete() {
        limits.reset();
        athlete = ItUsers.insert(jdbc, "consenso");
        jdbc.update("""
                UPDATE users SET password_hash = ?, time_zone = 'Europe/Rome', onboarding_done_at = now()
                 WHERE id = ?""", passwords.encode(PASSWORD), athlete);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        who = new CurrentUserPrincipal(new CurrentUser(athlete, email, "Atleta", Role.USER), "x", app.hybrx.model.AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("una pagina rimasta aperta non ridà il consenso ritirato da un altro dispositivo")
    void aPageLeftOpenCannotGiveItBack() throws Exception {
        agree();
        Read read = context();

        // Un altro dispositivo, un'altra sessione: «Elimina i dati importati».
        mvc.perform(post("/connections/phone/erase").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection());

        mvc.perform(post("/api/health/steps").session(read.session).with(user(who)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(stepsBody(read, 4321)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONSENT"));
        mvc.perform(post("/api/health/sleep").session(read.session).with(user(who)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(sleepBody(read)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONSENT"));

        assertThat(rows("health_daily_steps")).as("niente letto dopo il ritiro").isZero();
        assertThat(rows("health_sleep_nights")).isZero();
        assertThat(rows("health_consents")).as("e il consenso resta ritirato").isZero();
    }

    @Test
    @DisplayName("«Ricomincia da zero» ritira il consenso, e la pagina aperta non lo ridà")
    void theResetWithdrawsItToo() throws Exception {
        agree();
        Read read = context();

        assertThat(gdpr.resetRecordedData(athlete, PASSWORD)).isTrue();

        mvc.perform(post("/api/health/steps").session(read.session).with(user(who)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(stepsBody(read, 4321)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONSENT"));

        assertThat(rows("health_daily_steps")).isZero();
        assertThat(rows("health_consents")).isZero();
    }

    @Test
    @DisplayName("un consenso al testo di prima non basta: la lettura non parte")
    void aConsentToTheOldTextIsNotEnough() throws Exception {
        for (String scope : List.of("steps", "workouts", "sleep")) {
            jdbc.update("""
                    INSERT INTO health_consents (user_id, scope, granted_at, text_version)
                    VALUES (?, ?, now(), 1)
                    """, athlete, scope);
        }

        mvc.perform(post("/api/health/context").with(user(who)).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONSENT"));

        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM health_consents WHERE user_id = ? AND text_version >= 2",
                Integer.class, athlete)).as("nessun consenso al testo di oggi scritto da una lettura").isZero();
    }

    @Test
    @DisplayName("«Elimina i dati importati» a metà di un caricamento si porta via anche quello")
    void anEraseMidUploadTakesTheUploadWithIt() throws Exception {
        agree();

        race(() -> mvc.perform(post("/connections/phone/erase").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection()));

        assertThat(rows("health_consents")).as("il consenso, ritirato").isZero();
        assertThat(rows("health_daily_steps"))
                .as("e i passi del caricamento che era a metà: il consenso ritirato non si tiene i dati")
                .isZero();
    }

    @Test
    @DisplayName("«Ricomincia da zero» a metà di un caricamento si porta via anche quello")
    void aResetMidUploadTakesTheUploadWithIt() throws Exception {
        agree();

        race(() -> assertThat(gdpr.resetRecordedData(athlete, PASSWORD)).isTrue());

        assertThat(rows("health_consents")).isZero();
        assertThat(rows("health_daily_steps")).isZero();
    }

    /** Un'azione che si può fare su un altro thread e lanciare un'eccezione. */
    @FunctionalInterface
    private interface Erasure {
        void run() throws Exception;
    }

    /**
     * Il caricamento dei passi apre la sua transazione e scrive, poi aspetta; la cancellazione parte;
     * il caricamento chiude quando la cancellazione aspetta sul lucchetto (o ha già finito).
     */
    private void race(Erasure erasure) throws Exception {
        ZoneId rome = ZoneId.of("Europe/Rome");
        Instant now = Instant.now();
        var plan = HealthReadPlan.windows(rome, now);
        var upload = new HealthStepsUpload("t", true, "HEALTH_CONNECT",
                List.of(new HealthStepsUpload.Day(plan.get(0).date(), 5555)));

        CountDownLatch wrote = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<?> uploading = threads.submit(() -> transactions.executeWithoutResult(status -> {
                steps.save(athlete, upload, rome.getId(), now, plan);
                wrote.countDown();
                await(release);
            }));
            assertThat(wrote.await(20, TimeUnit.SECONDS)).as("il caricamento ha scritto").isTrue();
            Future<?> erasing = threads.submit(() -> {
                erasure.run();
                return null;
            });
            long until = System.currentTimeMillis() + 20_000;
            while (!erasing.isDone() && !aTransactionWaitsOnALock() && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            release.countDown();
            uploading.get(20, TimeUnit.SECONDS);
            erasing.get(20, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }
    }

    private record Read(MockHttpSession session, JsonNode context) {
    }

    /** Il sì ai pop-up di «I tuoi consensi», uno per lettura dal 25/10: i quattro consensi, al testo di oggi. */
    private void agree() throws Exception {
        for (String read : java.util.List.of("passi", "calorie", "sonno", "allenamenti")) {
            mvc.perform(post("/consensi/" + read + "/consenso").with(user(who)).with(csrf()))
                    .andExpect(status().is3xxRedirection());
        }
    }

    private Read context() throws Exception {
        var result = mvc.perform(post("/api/health/context").with(user(who)).with(csrf()))
                .andExpect(status().isOk()).andReturn();
        return new Read((MockHttpSession) result.getRequest().getSession(),
                json.readTree(result.getResponse().getContentAsString()));
    }

    private String stepsBody(Read read, int count) throws Exception {
        String date = read.context.get("windows").get(0).get("date").asString("");
        return json.writeValueAsString(Map.of("ticket", read.context.get("ticket").asString(""),
                "consent", true, "provider", "HEALTH_CONNECT",
                "days", List.of(Map.of("date", date, "steps", count))));
    }

    private String sleepBody(Read read) throws Exception {
        String date = read.context.get("sleepWindows").get(0).get("date").asString("");
        return json.writeValueAsString(Map.of("ticket", read.context.get("ticket").asString(""),
                "consent", true, "provider", "HEALTH_CONNECT",
                "nights", List.of(Map.of("date", date, "minutes", 420))));
    }

    private int rows(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE user_id = ?",
                Integer.class, athlete);
    }

    private boolean aTransactionWaitsOnALock() {
        Integer waiting = jdbc.queryForObject("""
                SELECT count(*) FROM pg_stat_activity
                WHERE wait_event_type = 'Lock' AND datname = current_database()
                """, Integer.class);
        return waiting != null && waiting > 0;
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
