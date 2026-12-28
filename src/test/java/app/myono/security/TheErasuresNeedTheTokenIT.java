package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.Role;
import app.myono.util.RateLimiter;

/**
 * Le tre azioni che non si annullano non partono senza il gettone CSRF, e il rifiuto dice «Accesso negato»
 * (taglio 9, E7, 27/09), con i filtri veri e su PostgreSQL.
 *
 * <p><b>Il caso.</b> Una pagina aperta prima di un nuovo accesso fatto in un'altra scheda porta un gettone
 * che non vale più; un invio di «Elimina l'account», «Ricomincia da zero» o «Elimina i dati importati» da
 * lì è rifiutato dal filtro, prima del controller - e deve restarlo. <b>Prima</b> il rifiuto finiva su
 * {@code /error/403}, un indirizzo che nessuno serviva: l'atleta leggeva «Non trovato», con un 404, invece
 * di «Accesso negato». MockMvc non esegue il forward: si guarda dove porta, e poi quell'indirizzo.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class TheErasuresNeedTheTokenIT extends DatabaseIntegrationTestBase {

    private static final String PASSWORD = "Allenamento-di-prova-4";

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder passwords;
    @Autowired private RateLimiter limits;

    private UUID athlete;
    private CurrentUserPrincipal who;

    @BeforeEach
    void anAthleteWithSomethingToLose() {
        limits.reset();
        athlete = ItUsers.insert(jdbc, "gettone");
        jdbc.update("UPDATE users SET password_hash = ?, onboarding_done_at = now() WHERE id = ?",
                passwords.encode(PASSWORD), athlete);
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, 'HEALTH_CONNECT', current_date, 'Europe/Rome', 6200, now())
                """, athlete);
        jdbc.update("INSERT INTO weight_entries (user_id, weighed_on, weight_kg) VALUES (?, current_date, 62)",
                athlete);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        who = new CurrentUserPrincipal(new CurrentUser(athlete, email, "Atleta", Role.USER), "x", app.myono.model.AccountStatus.ACTIVE);
    }

    /**
     * Con una sessione vera, fatta dal modulo d'accesso, e una pagina aperta dopo, che mette in sessione il
     * suo gettone: è il caso vero, la pagina rimasta aperta con un gettone che non combacia. Una sessione
     * senza gettone è un'altra strada (Spring la manda all'accesso con «sessione scaduta»), e anche con
     * {@code user(...)} di MockMvc il rifiuto finiva lì: non era la strada da provare.
     */
    @Test
    @DisplayName("senza gettone nessuna delle tre parte, e il rifiuto va alla pagina 403")
    void noneGoesWithoutTheToken() throws Exception {
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        var session = (org.springframework.mock.web.MockHttpSession) mvc.perform(
                        org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders
                                .formLogin("/login").user(email).password(PASSWORD))
                .andExpect(status().is3xxRedirection()).andReturn().getRequest().getSession();
        // Una pagina aperta: il gettone della sessione nasce qui, e l'invio sotto ne porta un altro.
        mvc.perform(get("/dashboard").session(session)).andExpect(status().isOk());

        mvc.perform(post("/privacy/delete-account").param("password", PASSWORD).session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/error/403"));
        mvc.perform(post("/profile/reset").param("password", PASSWORD).session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/error/403"));
        mvc.perform(post("/connections/phone/erase").session(session))
                .andExpect(status().isForbidden()).andExpect(forwardedUrl("/error/403"));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, athlete))
                .as("l'account").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM weight_entries WHERE user_id = ?",
                Integer.class, athlete)).as("le pesate").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_daily_steps WHERE user_id = ?",
                Integer.class, athlete)).as("i passi").isEqualTo(1);
    }

    /** The session remembers that the setup was over: starting over must make it forget, or every page would open on an empty profile. */
    @Test
    @DisplayName("«Ricomincia da zero» riporta all'onboarding anche la sessione che lo ricordava finito")
    void startingOverOpensTheOnboardingAgain() throws Exception {
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        var session = (org.springframework.mock.web.MockHttpSession) mvc.perform(
                        org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders
                                .formLogin("/login").user(email).password(PASSWORD))
                .andExpect(status().is3xxRedirection()).andReturn().getRequest().getSession();
        mvc.perform(get("/dashboard").session(session)).andExpect(status().isOk());

        mvc.perform(post("/profile/reset").param("password", PASSWORD).session(session)
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/welcome/body"));

        mvc.perform(get("/welcome/body").session(session)).andExpect(status().isOk());
        mvc.perform(get("/dashboard").session(session))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/welcome"));
    }

    @Test
    @DisplayName("e la pagina 403 c'è: «Accesso negato», non «Non trovato»")
    void theForbiddenPageIsServed() throws Exception {
        mvc.perform(get("/error/403").with(user(who)))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
        // E in POST: il rifiuto del filtro è un forward, che tiene il metodo della richiesta rifiutata - un
        // invio. Con la pagina servita solo in GET era un 405 reso come «Qui non c'è niente» (E7), sulle tre
        // azioni che non si annullano, e la prova in GET restava verde (verifiche del taglio 9, M07).
        mvc.perform(post("/error/403").with(user(who)).with(csrf()))
                .andExpect(status().isForbidden())
                .andExpect(view().name("error/403"));
    }
}
