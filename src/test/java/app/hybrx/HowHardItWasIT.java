package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import app.hybrx.model.Role;
import app.hybrx.repository.EffortRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserPrincipal;

/**
 * «Quanto hai spinto?» su PostgreSQL (07/11, V213): lo sforzo si scrive solo sull'allenamento dell'atleta e solo da 1 a 10
 * (il {@code CHECK}), la carta chiede dell'ultimo delle 48 ore che non ce l'ha, e «Dopo» passa a quello prima.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class HowHardItWasIT extends DatabaseIntegrationTestBase {

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EffortRepository efforts;

    private UUID athlete;
    private UUID someoneElse;
    private CurrentUserPrincipal who;

    @BeforeEach
    void twoAthletes() {
        athlete = ItUsers.insert(jdbc, "sforzo");
        someoneElse = ItUsers.insert(jdbc, "sforzo-altro");
        jdbc.update("UPDATE users SET time_zone = 'Europe/Rome', onboarding_done_at = now() WHERE id IN (?, ?)",
                athlete, someoneElse);
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, athlete);
        who = new CurrentUserPrincipal(new CurrentUser(athlete, email, "Atleta", Role.USER), "x",
                app.hybrx.model.AccountStatus.ACTIVE);
    }

    private UUID workout(UUID owner, Instant start, String title) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id)
                VALUES (?, ?, ?, 'running', ?, 'MANUAL', ?)
                """, id, owner, Timestamp.from(start), title, id.toString());
        return id;
    }

    @Test
    @DisplayName("si scrive solo sul proprio allenamento, e il database tiene fuori lo 0 e l'11")
    void onlyOnTheirOwn() {
        Instant now = Instant.now();
        UUID mine = workout(athlete, now.minus(2, ChronoUnit.HOURS), "Corsa lenta");
        UUID theirs = workout(someoneElse, now.minus(2, ChronoUnit.HOURS), "Ripetute");

        assertThat(efforts.rate(athlete, theirs, 7)).as("l'allenamento di un altro").isFalse();
        assertThat(jdbc.queryForObject("SELECT effort FROM activities WHERE id = ?", Integer.class, theirs)).isNull();
        assertThat(efforts.rate(athlete, mine, 7)).isTrue();
        assertThat(jdbc.queryForObject("SELECT effort FROM activities WHERE id = ?", Integer.class, mine)).isEqualTo(7);
        assertThat(jdbc.queryForObject("SELECT effort_at IS NOT NULL FROM activities WHERE id = ?", Boolean.class, mine))
                .isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> efforts.rate(athlete, mine, 11))
                .as("il CHECK della V213").isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("la carta chiede dell'ultimo delle 48 ore senza sforzo; «Dopo» passa a quello prima")
    void theLatestWaiting() {
        Instant now = Instant.now();
        workout(athlete, now.minus(60, ChronoUnit.HOURS), "Troppo vecchia");
        UUID morning = workout(athlete, now.minus(10, ChronoUnit.HOURS), "Palestra");
        UUID evening = workout(athlete, now.minus(1, ChronoUnit.HOURS), "Corsa lenta");
        workout(someoneElse, now.minus(10, ChronoUnit.MINUTES), "Di un altro");
        Instant since = now.minus(48, ChronoUnit.HOURS);

        assertThat(efforts.waiting(athlete, since, List.of())).get()
                .extracting(EffortRepository.Waiting::activityId).isEqualTo(evening);
        assertThat(efforts.waiting(athlete, since, Set.of(evening))).get()
                .extracting(EffortRepository.Waiting::activityId).as("dopo il «Dopo»").isEqualTo(morning);
        efforts.rate(athlete, evening, 4);
        assertThat(efforts.waiting(athlete, since, List.of())).get()
                .extracting(EffortRepository.Waiting::activityId).isEqualTo(morning);
        assertThat(efforts.unrated(athlete, evening, since)).as("detto, non aspetta più").isEmpty();
        assertThat(efforts.unrated(athlete, morning, since)).isPresent();
        efforts.rate(athlete, morning, 9);
        assertThat(efforts.waiting(athlete, since, List.of())).as("quella di 60 ore fa non si chiede").isEmpty();
    }

    @Test
    @DisplayName("il tocco dalla Home: il numero segnato, la riga che lo dice, e fuori scala niente")
    void theTap() throws Exception {
        UUID run = workout(athlete, Instant.now().minus(1, ChronoUnit.HOURS), "Corsa lenta");

        mvc.perform(post("/sforzo").with(user(who)).with(csrf()).header("HX-Request", "true")
                .param("activity", run.toString()).param("decision", "11").param("back", "home"))
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT effort FROM activities WHERE id = ?", Integer.class, run)).isNull();

        mvc.perform(post("/sforzo").with(user(who)).with(csrf()).header("HX-Request", "true")
                .param("activity", run.toString()).param("decision", "8").param("back", "home"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("effort-done")));
        assertThat(jdbc.queryForObject("SELECT effort FROM activities WHERE id = ?", Integer.class, run)).isEqualTo(8);
    }
}
