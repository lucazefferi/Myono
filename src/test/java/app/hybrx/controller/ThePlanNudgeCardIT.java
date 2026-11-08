package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.Role;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserPrincipal;

/**
 * «Imposta il tuo piano» sulla catena vera (Spring Security, la home resa, PostgreSQL): la carta si vede a chi non ha un
 * piano, il suo modulo porta il gettone CSRF, senza gettone il tocco è rifiutato, con il gettone si scrive e porta a «Crea
 * un piano», la carta sparisce anche senza piano, torna a sette giorni dal tocco, e con un piano aperto non c'è.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class ThePlanNudgeCardIT extends DatabaseIntegrationTestBase {

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("si vede, si tocca con il gettone, sparisce senza piano, torna a sette giorni, e un piano la toglie")
    void theWholeLife() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "imposta-piano");
        jdbc.update("UPDATE users SET time_zone = 'Europe/Rome', onboarding_done_at = now() WHERE id = ?", athlete);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        CurrentUserPrincipal who = new CurrentUserPrincipal(new CurrentUser(athlete, email, "Atleta", Role.USER), "x",
                app.hybrx.model.AccountStatus.ACTIVE);

        // Il benvenuto prima (07/11, Welcome): finché c'è, «Imposta il tuo piano» non si vede - due carte grandi per la
        // stessa cosa. Spento il benvenuto, la carta del piano torna con le sue regole.
        String first = home(who);
        assertThat(first).as("il benvenuto a un account nuovo").contains("id=\"benvenuto\"");
        assertThat(theCard(first)).as("con il benvenuto, niente «Imposta il tuo piano»").isEmpty();
        jdbc.update("UPDATE users SET welcome_done_at = now() WHERE id = ?", athlete);

        String form = theCard(home(who)).orElseThrow(() -> new AssertionError("la carta a chi non ha un piano"));
        assertThat(form).contains("action=\"/dashboard/imposta-piano\"").contains("method=\"post\"")
                .containsPattern("<input type=\"hidden\" name=\"_csrf\" value=\"[^\"]+\"");

        // Senza gettone in sessione Spring manda la richiesta alla strategia della sessione non valida (StaleVisit, un
        // rimando): non è il rimando a «Crea un piano», e non si scrive niente.
        String refused = mvc.perform(post("/dashboard/imposta-piano").with(user(who)))
                .andReturn().getResponse().getRedirectedUrl();
        assertThat(refused).as("senza gettone non si arriva ai piani").isNotEqualTo("/piani/nuovo");
        assertThat(tappedAt(athlete)).as("senza gettone non si scrive niente").isNull();

        mvc.perform(post("/dashboard/imposta-piano").with(user(who)).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/piani/nuovo"));
        assertThat(tappedAt(athlete)).as("il tocco").isNotNull();
        assertThat(theCard(home(who))).as("toccata: sparisce, anche senza un piano").isEmpty();

        jdbc.update("UPDATE users SET plan_nudge_tapped_at = now() - interval '6 days 23 hours' WHERE id = ?", athlete);
        assertThat(theCard(home(who))).as("sei giorni e 23 ore dopo").isEmpty();
        jdbc.update("UPDATE users SET plan_nudge_tapped_at = now() - interval '7 days 1 minute' WHERE id = ?", athlete);
        assertThat(theCard(home(who))).as("sette giorni dopo, senza piano, torna").isPresent();

        jdbc.update("""
                INSERT INTO macro_cycles (id, user_id, race_on, started_on, open_ended)
                VALUES (?, ?, current_date + 60, current_date, true)
                """, UUID.randomUUID(), athlete);
        assertThat(theCard(home(who))).as("con un piano aperto").isEmpty();

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    private String home(CurrentUserPrincipal who) throws Exception {
        return mvc.perform(get("/dashboard").with(user(who)).locale(Locale.ITALIAN))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static java.util.Optional<String> theCard(String page) {
        assertThat(page).as("la home intera").contains("</main>");
        Matcher form = Pattern.compile("(?s)<form\\b[^>]*\\bid=\"imposta-piano\".*?</form>").matcher(page);
        return form.find() ? java.util.Optional.of(form.group()) : java.util.Optional.empty();
    }

    private java.sql.Timestamp tappedAt(UUID athlete) {
        return jdbc.queryForObject("SELECT plan_nudge_tapped_at FROM users WHERE id = ?", java.sql.Timestamp.class,
                athlete);
    }
}
