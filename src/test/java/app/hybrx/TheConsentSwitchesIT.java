package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import app.hybrx.dto.HealthStepsUpload;
import app.hybrx.model.PhoneRead;
import app.hybrx.model.Role;
import app.hybrx.repository.HealthConsentRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserPrincipal;
import app.hybrx.service.HealthReadPlan;
import app.hybrx.service.HealthStepsService;

/**
 * Gli interruttori di «I tuoi consensi» (23/10, V172) su PostgreSQL: spegnere scrive una riga e la tiene alla prima data,
 * riaccendere la toglie, ogni lettura entra nel {@code CHECK}, e un caricamento dei passi rispetta quello che è spento -
 * le calorie spente non si scrivono, e quelle arrivate prima restano.
 */
@SpringBootTest(properties = "app.health.enabled=true")
@AutoConfigureMockMvc
@RequiresDocker
class TheConsentSwitchesIT extends DatabaseIntegrationTestBase {

    private static final Instant NOW = Instant.parse("2026-10-23T08:00:00Z");

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private HealthConsentRepository consents;
    @Autowired private HealthStepsService steps;

    private UUID athlete;
    private CurrentUserPrincipal who;

    @BeforeEach
    void anAthleteWhoAgreed() {
        athlete = ItUsers.insert(jdbc, "interruttori");
        jdbc.update("UPDATE users SET time_zone = 'Europe/Rome', onboarding_done_at = now() WHERE id = ?", athlete);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        who = new CurrentUserPrincipal(new CurrentUser(athlete, email, "Atleta", Role.USER), "x",
                app.hybrx.model.AccountStatus.ACTIVE);
        for (String scope : List.of(HealthConsentRepository.STEPS, HealthConsentRepository.ENERGY,
                HealthConsentRepository.WORKOUTS, HealthConsentRepository.SLEEP)) {
            consents.grant(athlete, scope, NOW.minusSeconds(86_400));
        }
    }

    @Test
    @DisplayName("spento due volte resta la prima data, riacceso la riga se ne va, e ogni lettura entra nel CHECK")
    void switchingOffAndOn() {
        for (PhoneRead read : PhoneRead.values()) {
            consents.switchTo(athlete, read, false, NOW);
        }
        assertThat(consents.switchedOff(athlete)).containsOnlyKeys(PhoneRead.values());
        consents.switchTo(athlete, PhoneRead.STEPS, false, NOW.plusSeconds(600));
        assertThat(consents.switchedOff(athlete).get(PhoneRead.STEPS)).as("il doppio tocco tiene la prima").isEqualTo(NOW);

        consents.switchTo(athlete, PhoneRead.STEPS, true, NOW);
        assertThat(consents.isOff(athlete, PhoneRead.STEPS)).isFalse();
        assertThat(consents.isOff(athlete, PhoneRead.SLEEP)).isTrue();
        assertThat(consents.grantedAt(athlete)).containsOnlyKeys(HealthConsentRepository.STEPS,
                HealthConsentRepository.ENERGY, HealthConsentRepository.WORKOUTS, HealthConsentRepository.SLEEP);
    }

    @Test
    @DisplayName("le calorie spente: i passi arrivano, le calorie di prima restano; i passi spenti: non arriva niente")
    void anUploadRespectsWhatIsOff() {
        var plan = HealthReadPlan.windows(ZoneId.of("Europe/Rome"), NOW);
        LocalDate day = plan.getLast().date();
        steps.save(athlete, new HealthStepsUpload("t", true, "HEALTHKIT",
                List.of(new HealthStepsUpload.Day(day, 1000, 120, 900))), "Europe/Rome", NOW, plan);

        consents.switchTo(athlete, PhoneRead.ENERGY, false, NOW);
        steps.save(athlete, new HealthStepsUpload("t", true, "HEALTHKIT",
                List.of(new HealthStepsUpload.Day(day, 2000, 999, 999))), "Europe/Rome", NOW.plusSeconds(60), plan);
        assertThat(jdbc.queryForMap("SELECT steps, active_kcal, basal_kcal FROM health_daily_steps WHERE user_id = ?",
                athlete)).containsEntry("steps", 2000).containsEntry("active_kcal", 120).containsEntry("basal_kcal", 900);

        consents.switchTo(athlete, PhoneRead.STEPS, false, NOW);
        steps.save(athlete, new HealthStepsUpload("t", true, "HEALTHKIT",
                List.of(new HealthStepsUpload.Day(day, 3000, null, null))), "Europe/Rome", NOW.plusSeconds(120), plan);
        assertThat(jdbc.queryForObject("SELECT steps FROM health_daily_steps WHERE user_id = ?", Integer.class, athlete))
                .as("spenti: quello che è arrivato resta, il nuovo non si scrive").isEqualTo(2000);
    }

    @Test
    @DisplayName("sulla catena vera: la pagina si apre, il modulo spegne, con lo script torna la carta")
    void throughTheRealChain() throws Exception {
        mvc.perform(get("/consensi").with(user(who))).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("action=\"/consensi/passi\"")));
        mvc.perform(post("/consensi/passi").param("acceso", "false").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection());
        assertThat(consents.isOff(athlete, PhoneRead.STEPS)).isTrue();
        mvc.perform(post("/consensi/passi").param("acceso", "true").header("HX-Request", "true")
                        .with(user(who)).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.startsWith("<section id=\"consensi-telefono\"")));
        assertThat(consents.isOff(athlete, PhoneRead.STEPS)).isFalse();
    }
}
