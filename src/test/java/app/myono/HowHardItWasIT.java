package app.myono;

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

import app.myono.model.Role;
import app.myono.repository.EffortRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserPrincipal;

/**
 * «Quanto hai spinto?» su PostgreSQL (07/11, V213): lo sforzo si scrive solo sull'allenamento dell'atleta e solo da 1 a 10
 * (il {@code CHECK}), la carta chiede dell'ultimo delle 48 ore che non ce l'ha, e «Dopo» passa a quello prima. E quello che
 * la condizione nuova legge per il costo di un allenamento ({@code WorkoutCosts}): gli allenamenti recenti con la seduta
 * dietro, le serie spuntate di quella seduta, i test e le gare di corsa con un tempo.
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
                app.myono.model.AccountStatus.ACTIVE);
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
    @DisplayName("la condizione legge gli allenamenti recenti con lo sforzo e la seduta dietro, e le serie spuntate")
    void whatTheConditionReads() {
        Instant start = Instant.now().minus(5, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        UUID session = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at) VALUES (?, ?, 'Gambe', ?, ?)",
                session, athlete, Timestamp.from(start), Timestamp.from(start.plus(1, ChronoUnit.HOURS)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name) VALUES (?, ?, 1, 'Squat')",
                exercise, session);
        for (int i = 0; i < 3; i++) {
            jdbc.update("""
                    INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, rest_seconds, completed)
                    VALUES (?, ?, ?, '5', 80, 120, ?)
                    """, UUID.randomUUID(), exercise, i + 1, i < 2);
        }
        UUID gym = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id, duration_s)
                VALUES (?, ?, ?, 'STRENGTH', 'Gambe', 'IN_APP', ?, 3600)
                """, gym, athlete, Timestamp.from(start), session.toString());
        UUID run = workout(athlete, start.minus(1, ChronoUnit.DAYS), "Corsa");
        efforts.rate(athlete, run, 6);
        workout(someoneElse, start, "Di un altro");

        List<EffortRepository.Recent> recent = efforts.recentSince(athlete, start.minus(2, ChronoUnit.DAYS));

        assertThat(recent).extracting(EffortRepository.Recent::activityId).as("dal più vecchio, solo i suoi")
                .containsExactly(run, gym);
        assertThat(recent.get(0).effort()).isEqualTo(6);
        assertThat(recent.get(1).session()).as("la seduta dietro, da external_id").isEqualTo(session);
        assertThat(recent.get(1).seconds()).isEqualTo(3600);
        assertThat(recent.get(1).end()).isEqualTo(start.plus(1, ChronoUnit.HOURS));
        assertThat(efforts.doneSets(athlete, Set.of(session))).as("solo le spuntate").hasSize(2)
                .allSatisfy(set -> assertThat(set.kg()).isEqualByComparingTo("80"));
        assertThat(efforts.doneSets(someoneElse, Set.of(session))).as("la seduta di un altro").isEmpty();
    }

    @Test
    @DisplayName("le ripetute: la condizione legge il tempo e i metri dei giri veloci, non quelli dei recuperi (21/12)")
    void theWorkLaps() {
        Instant start = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        UUID run = workout(athlete, start, "4x800");
        double[][] laps = { {360, 1000}, {160, 800}, {180, 400}, {161, 800}, {180, 400}, {159, 800}, {180, 400},
                {160, 800}, {90, 150} };
        for (int i = 0; i < laps.length; i++) {
            jdbc.update("""
                    INSERT INTO activity_laps (user_id, activity_id, lap_index, elapsed_s, distance_m, source)
                    VALUES (?, ?, ?, ?, ?, 'FIT_UPLOAD')
                    """, athlete, run, i + 1, laps[i][0], laps[i][1]);
        }
        UUID steady = workout(athlete, start.minus(1, ChronoUnit.DAYS), "Lento");

        List<EffortRepository.Recent> recent = efforts.recentSince(athlete, start.minus(2, ChronoUnit.DAYS));

        assertThat(recent).extracting(EffortRepository.Recent::activityId).containsExactly(steady, run);
        assertThat(recent.get(0).workMeters()).as("senza giri, niente").isNull();
        assertThat(recent.get(1).workSeconds()).as("i quattro 800").isEqualTo(640.0);
        assertThat(recent.get(1).workMeters()).isEqualTo(3200.0);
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
