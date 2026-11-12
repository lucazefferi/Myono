package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.Role;
import app.myono.service.HealthSleepService;
import app.myono.util.RateLimiter;

/**
 * «Elimina i dati importati» si fa tutto o niente (taglio 9, D10, 27/09), su PostgreSQL.
 *
 * <p><b>Prima.</b> Tre servizi, tre transazioni: gli allenamenti, poi i passi, poi le notti, ognuno
 * {@code @Transactional} per conto suo. Se il terzo falliva, allenamenti e passi erano andati, le notti e il
 * loro consenso restavano, e la pagina diceva «qualcosa è andato storto»: un ritiro a metà di un consenso
 * dell'art. 9, e nessun modo di sapere cosa era rimasto. Ora è un metodo solo, in una transazione.
 */
@SpringBootTest(properties = "app.health.enabled=true")
@AutoConfigureMockMvc
@RequiresDocker
class ThePhoneErasureIsOneTransactionIT extends DatabaseIntegrationTestBase {

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private RateLimiter limits;
    @MockitoSpyBean private HealthSleepService sleep;

    @Test
    @DisplayName("se la cancellazione delle notti fallisce, i passi e il consenso restano dove sono")
    void allOrNothing() throws Exception {
        limits.reset();
        UUID athlete = ItUsers.insert(jdbc, "tutto-o-niente");
        jdbc.update("UPDATE users SET onboarding_done_at = now() WHERE id = ?", athlete);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        var who = new CurrentUserPrincipal(new CurrentUser(athlete, email, "Atleta", Role.USER), "x", app.myono.model.AccountStatus.ACTIVE);
        for (String read : java.util.List.of("passi", "calorie", "sonno", "allenamenti")) {
            mvc.perform(post("/consensi/" + read + "/consenso").with(user(who)).with(csrf()))
                    .andExpect(status().is3xxRedirection());
        }
        jdbc.update("""
                INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at)
                VALUES (?, 'HEALTH_CONNECT', current_date, 'Europe/Rome', 6200, now())
                """, athlete);
        doThrow(new IllegalStateException("il disco delle notti")).when(sleep).delete(any());

        mvc.perform(post("/connections/phone/erase").with(user(who)).with(csrf()));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_daily_steps WHERE user_id = ?",
                Integer.class, athlete)).as("i passi, non cancellati a metà").isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM health_consents WHERE user_id = ?",
                Integer.class, athlete)).as("e i quattro consensi, uno per lettura dal 25/10, non ritirati a metà").isEqualTo(4);
    }
}
