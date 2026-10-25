package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import app.hybrx.model.PhoneRead;
import app.hybrx.model.Role;
import app.hybrx.repository.HealthConsentRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserPrincipal;

/**
 * Il primo consenso si da' accendendo l'interruttore (25/10, Luca: <i>«L'interruttore deve essere sempre attivabile e
 * disattivabile. Se uno lo sta attivando per la prima volta, gli mostri il pop-up»</i>), e chiede solo la sua lettura
 * (<i>«Ogni interruttore deve chiedere permesso solo di quello che riguarda se stesso»</i>): il si' concede e accende
 * quella, piu' i passi per le calorie, che viaggiano con loro. E «Sincronizza» legge solo quello che e' concesso e acceso
 * (<i>«fa Sync solo di quello cui hai dato i permessi»</i>). Su PostgreSQL.
 */
@SpringBootTest(properties = "app.health.enabled=true")
@AutoConfigureMockMvc
@RequiresDocker
class TheFirstConsentIsGivenFromTheSwitchIT extends DatabaseIntegrationTestBase {

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private HealthConsentRepository consents;

    private UUID athlete;
    private CurrentUserPrincipal who;

    @BeforeEach
    void anAthleteWhoNeverAgreed() {
        athlete = ItUsers.insert(jdbc, "primo-consenso");
        jdbc.update("UPDATE users SET time_zone = 'Europe/Rome', onboarding_done_at = now() WHERE id = ?", athlete);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        who = new CurrentUserPrincipal(new CurrentUser(athlete, email, "Atleta", Role.USER), "x",
                app.hybrx.model.AccountStatus.ACTIVE);
    }

    @Test
    @DisplayName("il sonno acceso la prima volta: il consenso al sonno e basta, e «Sincronizza» legge solo lui")
    void sleepFirst() throws Exception {
        mvc.perform(post("/api/health/context").with(user(who)).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONSENT"));

        mvc.perform(post("/consensi/sonno/consenso").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/consensi"));

        assertThat(consents.grantedAt(athlete)).containsOnlyKeys(HealthConsentRepository.SLEEP);
        assertThat(consents.switchedOff(athlete)).isEmpty();
        mvc.perform(post("/api/health/context").with(user(who)).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reads", contains("sleep")));
        // E la carta di Sincronizzazioni dice sotto il bottone cosa legge, e dove si accende il resto.
        String card = mvc.perform(get("/connections").with(user(who))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(card).contains("Premendo il bottone sincronizzerai:").contains("Per sincronizzare altro");
    }

    @Test
    @DisplayName("le calorie la prima volta portano con se' i passi, che servono a leggerle, e nient'altro")
    void energyBringsTheSteps() throws Exception {
        mvc.perform(post("/consensi/calorie/consenso").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection());

        assertThat(consents.grantedAt(athlete)).containsOnlyKeys(HealthConsentRepository.ENERGY,
                HealthConsentRepository.STEPS);
        mvc.perform(post("/api/health/context").with(user(who)).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.reads", contains("steps", "energy")));
    }

    @Test
    @DisplayName("senza nessun consenso il bottone e' spento, e la riga manda a «I tuoi consensi»")
    void withoutConsentTheButtonIsOff() throws Exception {
        String card = mvc.perform(get("/connections").with(user(who))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int at = card.indexOf("health-sync-btn");
        String button = card.substring(card.lastIndexOf("<button", at), card.indexOf('>', at));
        assertThat(button).contains("disabled");
        assertThat(card).contains("Nessun consenso dato: attiva i tuoi consensi").contains("href=\"/consensi\"")
                .doesNotContain("Premendo il bottone sincronizzerai:");
    }

    @Test
    @DisplayName("il GPS non ha un consenso di Hybrx: non c'e' niente da concedere")
    void theGpsHasNoConsent() throws Exception {
        mvc.perform(post("/consensi/gps/consenso").with(user(who)).with(csrf())).andExpect(status().isNotFound());
        assertThat(consents.grantedAt(athlete)).isEmpty();
    }
}
