package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * I segni dei messaggi che il coach scrive da solo (V206) su PostgreSQL: un motivo e il suo soggetto si prendono una volta
 * per atleta, e la notte toglie quelli vecchi.
 */
@SpringBootTest
@RequiresDocker
class CoachNudgeRepositoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private CoachNudgeRepository repository;

    @Test
    @DisplayName("lo stesso motivo una volta sola; un altro soggetto, un altro motivo o un altro atleta sono nuovi")
    void once() {
        UUID athlete = ItUsers.insert(jdbc, "coach-scrive");
        UUID other = ItUsers.insert(jdbc, "coach-scrive-altro");

        assertThat(repository.claim(athlete, "FUEL_FOR_TODAY", "2026-11-05")).isTrue();
        assertThat(repository.claim(athlete, "FUEL_FOR_TODAY", "2026-11-05")).isFalse();
        assertThat(repository.claim(athlete, "FUEL_FOR_TODAY", "2026-11-06")).isTrue();
        assertThat(repository.claim(athlete, "NO_MEAL_YET", "2026-11-05")).isTrue();
        assertThat(repository.claim(other, "FUEL_FOR_TODAY", "2026-11-05")).isTrue();
    }

    /** Una query sola per i soggetti dei dovuti di «com'è adesso?» (16/11, la revisione: era una per riga). */
    @Test
    @DisplayName("quali soggetti sono presi, in una query: solo di quell'atleta e di quel motivo")
    void takenAmongInOneQuery() {
        UUID athlete = ItUsers.insert(jdbc, "coach-chiede");
        UUID other = ItUsers.insert(jdbc, "coach-chiede-altro");
        repository.claim(athlete, "PAIN_CHECK", "dolore:HAMSTRINGS:LEFT:2026-11-14:1");
        repository.claim(athlete, "TEST_RESULT", "infortunio:x:7:1");
        repository.claim(other, "PAIN_CHECK", "infortunio:x:7:1");

        assertThat(repository.takenAmong(athlete, "PAIN_CHECK", java.util.List.of(
                "dolore:HAMSTRINGS:LEFT:2026-11-14:1", "infortunio:x:7:1", "giorno:2026-11-16")))
                .containsExactly("dolore:HAMSTRINGS:LEFT:2026-11-14:1");
        assertThat(repository.takenAmong(athlete, "PAIN_CHECK", java.util.List.of())).isEmpty();
    }

    /**
     * Gli allenamenti che aspettano il messaggio dopo un allenamento (01/12, {@code WorkoutCheers}): una query per tutti, con le
     * tre finestre e il messaggio già scritto fuori; e il conto della settimana fino all'allenamento compreso.
     */
    @Test
    @DisplayName("gli allenamenti maturi senza il loro messaggio, e il numero dell'allenamento nella settimana")
    void workoutsWaitingForTheirMessage() {
        UUID athlete = ItUsers.insert(jdbc, "coach-festeggia");
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        UUID ripe = activity(athlete, now.minus(1, ChronoUnit.HOURS), now.minus(10, ChronoUnit.MINUTES));
        UUID tooFresh = activity(athlete, now.minus(30, ChronoUnit.MINUTES), now.minus(2, ChronoUnit.MINUTES));
        UUID tooLate = activity(athlete, now.minus(8, ChronoUnit.HOURS), now.minus(7, ChronoUnit.HOURS));
        UUID oldWorkout = activity(athlete, now.minus(3, ChronoUnit.DAYS), now.minus(20, ChronoUnit.MINUTES));
        UUID cheered = activity(athlete, now.minus(2, ChronoUnit.HOURS), now.minus(15, ChronoUnit.MINUTES));
        repository.claim(athlete, "WORKOUT_DONE", cheered.toString());

        var found = repository.workoutsWithoutTheirMessage("WORKOUT_DONE", now.minus(6, ChronoUnit.HOURS),
                now.minus(5, ChronoUnit.MINUTES), now.minus(24, ChronoUnit.HOURS), 1000).stream()
                .filter(one -> one.userId().equals(athlete)).toList();

        assertThat(found).extracting(CoachNudgeRepository.WorkoutDone::activityId).containsExactly(ripe)
                .doesNotContain(tooFresh, tooLate, oldWorkout, cheered);
        assertThat(found.get(0).sportType()).isEqualTo("RUNNING");
        assertThat(found.get(0).source()).isEqualTo("IN_APP");
        assertThat(repository.workoutsStartedBetween(athlete, now.minus(4, ChronoUnit.DAYS), now.minus(1, ChronoUnit.HOURS)))
                .as("dal primo a quello maturo compreso, non quelli dopo").isEqualTo(4);
    }

    private UUID activity(UUID athlete, Instant startedAt, Instant enteredAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, start_time, sport_type, source, external_id, created_at)
                VALUES (?, ?, ?, 'RUNNING', 'IN_APP', ?, ?)
                """, id, athlete, java.sql.Timestamp.from(startedAt), id.toString(), java.sql.Timestamp.from(enteredAt));
        return id;
    }

    @Test
    @DisplayName("la notte toglie i segni più vecchi, e lascia quelli recenti")
    void theNightForgets() {
        UUID athlete = ItUsers.insert(jdbc, "coach-scrive-notte");
        repository.claim(athlete, "TEST_RESULT", "vecchio");
        repository.claim(athlete, "TEST_RESULT", "nuovo");
        jdbc.update("UPDATE coach_nudges SET created_at = now() - interval '40 days' WHERE user_id = ? AND subject = 'vecchio'",
                athlete);

        int removed = repository.deleteOlderThan(Instant.now().minus(30, ChronoUnit.DAYS), 100);

        assertThat(removed).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.queryForList("SELECT subject FROM coach_nudges WHERE user_id = ?", String.class, athlete))
                .containsExactly("nuovo");
    }
}
