package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.repository.YearRecapRepository.MonthRow;
import app.myono.repository.YearRecapRepository.OutingRow;
import app.myono.repository.YearRecapRepository.SportRow;

/**
 * «Il tuo 2026» counts the year of the athlete's calendar, on a real PostgreSQL (27/12): a run at half past midnight on
 * New Year's day in Rome is still the 31st for the database, and would open the wrong year.
 */
@SpringBootTest
@RequiresDocker
class TheYearIsCountedOnTheAthletesDaysIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final Instant FROM = LocalDate.of(2026, 1, 1).atStartOfDay(ROME).toInstant();
    private static final Instant TO = LocalDate.of(2027, 1, 1).atStartOfDay(ROME).toInstant();

    @Autowired private JdbcTemplate jdbc;
    @Autowired private YearRecapRepository year;

    private UUID athlete;
    private UUID stranger;

    @BeforeEach
    void twoAthletes() {
        athlete = ItUsers.insert(jdbc, "anno");
        stranger = ItUsers.insert(jdbc, "anno-altrui");
    }

    @Test
    @DisplayName("i giorni sono quelli dell'atleta: a Capodanno, al cambio dell'ora, con due allenamenti in un giorno")
    void theDaysAreTheAthletes() {
        run(athlete, "2025-12-31T23:30:00Z", 5000);     // 00:30 on 1 January 2026 in Rome
        run(athlete, "2026-12-31T23:30:00Z", 5000);     // 00:30 on 1 January 2027
        run(athlete, "2026-03-28T23:30:00Z", 5000);     // 00:30 on 29 March, the day of 23 hours
        run(athlete, "2026-03-29T21:30:00Z", 5000);     // 23:30 of the same day
        run(athlete, "2026-03-29T22:30:00Z", 5000);     // 00:30 on the 30th
        run(athlete, "2026-10-24T22:30:00Z", 5000);     // 00:30 on 25 October, the day of 25 hours
        run(athlete, "2026-10-25T22:30:00Z", 5000);     // 23:30 of the same day
        run(stranger, "2026-07-10T08:00:00Z", 5000);

        assertThat(year.months(athlete, ROME, FROM, TO)).containsExactly(
                new MonthRow(1, 1, 1), new MonthRow(3, 2, 3), new MonthRow(10, 1, 2));
    }

    @Test
    @DisplayName("la domanda della Home conta gli allenamenti dell'anno e dell'atleta, e si ferma al limite")
    void theGateStopsAtTheLimit() {
        for (int day = 1; day <= 9; day++) {
            run(athlete, "2026-05-0" + day + "T08:00:00Z", 5000);
        }
        run(athlete, "2025-06-01T08:00:00Z", 5000);
        run(athlete, "2026-12-31T23:30:00Z", 5000);
        run(stranger, "2026-06-01T08:00:00Z", 5000);
        assertThat(year.workoutsUpTo(athlete, FROM, TO, 10)).isEqualTo(9);

        run(athlete, "2026-06-01T08:00:00Z", 5000);
        assertThat(year.workoutsUpTo(athlete, FROM, TO, 10)).isEqualTo(10);

        run(athlete, "2026-06-02T08:00:00Z", 5000);
        assertThat(year.workoutsUpTo(athlete, FROM, TO, 10)).as("non oltre il limite").isEqualTo(10);
    }

    @Test
    @DisplayName("l'uscita più lunga non è un giro in moto, e di due uguali è la più nuova, nel giorno dell'atleta")
    void theLongestOutingIsOneOnFootOrByBikeOrInWater() {
        run(athlete, "2026-02-10T08:00:00Z", 10_000);
        activity(athlete, "2026-04-10T08:00:00Z", "TRAIL", 21_500, 9000);
        run(athlete, "2026-06-10T22:30:00Z", 21_500);    // 00:30 on the 11th in Rome
        activity(athlete, "2026-07-10T08:00:00Z", "OTHER", 90_000, 5400);
        run(athlete, "2027-01-10T08:00:00Z", 42_195);
        run(stranger, "2026-08-10T08:00:00Z", 30_000);

        assertThat(year.longest(athlete, ROME, FROM, TO))
                .contains(new OutingRow("RUNNING", 21_500, LocalDate.of(2026, 6, 11)));
        assertThat(year.bySport(athlete, FROM, TO))
                .extracting(SportRow::sport, SportRow::workouts, SportRow::metres)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("RUNNING", 2, 31_500.0),
                        org.assertj.core.groups.Tuple.tuple("TRAIL", 1, 21_500.0),
                        org.assertj.core.groups.Tuple.tuple("OTHER", 1, 90_000.0));
    }

    @Test
    @DisplayName("senza chilometri non c'è un'uscita più lunga")
    void withoutKilometresThereIsNoLongestOuting() {
        activity(athlete, "2026-02-10T08:00:00Z", "STRENGTH", null, 3600);
        run(athlete, "2026-02-11T08:00:00Z", null);

        assertThat(year.longest(athlete, ROME, FROM, TO)).isEmpty();
        assertThat(year.bySport(athlete, FROM, TO)).extracting(SportRow::metres).containsExactlyInAnyOrder(0.0, 0.0);
    }

    @Test
    @DisplayName("i minuti sono quelli delle carte: il tempo corretto a mano, e niente zero per chi non ha un tempo")
    void theMinutesAreTheWorkingTime() {
        UUID corrected = activity(athlete, "2026-02-10T08:00:00Z", "STRENGTH", null, 5000);
        jdbc.update("UPDATE activities SET moving_time_s = 4500, effective_time_s = 3000 WHERE id = ?", corrected);
        UUID noTimer = activity(athlete, "2026-02-11T08:00:00Z", "STRENGTH", null, 1800);
        jdbc.update("UPDATE activities SET moving_time_s = 0 WHERE id = ?", noTimer);
        activity(athlete, "2026-02-12T08:00:00Z", "STRENGTH", null, null);

        assertThat(year.bySport(athlete, FROM, TO)).containsExactly(new SportRow("STRENGTH", 3, 0, 4800, 2));
    }

    /** 28/12, Luca: the year is told from the first workout, imported or logged, on the athlete's own day. */
    @Test
    @DisplayName("il primo allenamento, sul giorno dell'atleta, e mai quello di un altro")
    void theFirstWorkoutEver() {
        run(stranger, "2024-01-01T10:00:00Z", 5_000);
        assertThat(year.firstWorkout(athlete, ROME)).isEmpty();

        run(athlete, "2026-10-04T08:00:00Z", 5_000);
        run(athlete, "2026-09-22T22:30:00Z", 5_000);
        assertThat(year.firstWorkout(athlete, ROME)).contains(LocalDate.of(2026, 9, 23));
    }

    @Test
    @DisplayName("le settimane sono quelle dell'atleta, dal lunedì: la domenica sera a Roma è già lunedì")
    void theWeeks() {
        run(athlete, "2026-03-01T22:30:00Z", 5000);     // Sunday 23:30
        run(athlete, "2026-03-01T23:30:00Z", 5000);     // 00:30 on Monday 2 March
        run(athlete, "2026-03-05T08:00:00Z", 5000);
        run(stranger, "2026-03-10T08:00:00Z", 5000);

        assertThat(year.weeks(athlete, ROME, FROM, TO)).containsExactly(LocalDate.of(2026, 2, 23), LocalDate.of(2026, 3, 2));
    }

    @Test
    @DisplayName("una gara conta se ha un risultato o un allenamento quel giorno, non se è solo segnata")
    void theRacesDone() {
        LocalDate first = LocalDate.of(2026, 1, 1);
        race(athlete, LocalDate.of(2026, 4, 12), "RACE", true);
        race(athlete, LocalDate.of(2026, 5, 10), "RACE", false);
        run(athlete, "2026-05-09T22:30:00Z", 10_000);   // 00:30 on the 10th in Rome
        race(athlete, LocalDate.of(2026, 6, 14), "RACE", false);
        race(athlete, LocalDate.of(2026, 7, 5), "TEST", true);
        race(athlete, LocalDate.of(2025, 7, 5), "RACE", true);
        race(stranger, LocalDate.of(2026, 8, 5), "RACE", true);

        assertThat(year.races(athlete, ROME, first, first.plusYears(1))).isEqualTo(2);
    }

    @Test
    @DisplayName("di ogni lunghezza la corsa più veloce, gare comprese; non quelle scritte a mano, né un'altra disciplina")
    void theFastestRuns() {
        LocalDate first = LocalDate.of(2026, 1, 1);
        activity(athlete, "2026-02-10T08:00:00Z", "RUNNING", 10_050, 3300);
        activity(athlete, "2026-02-12T08:00:00Z", "RUNNING", 10_000, 3000);
        activity(athlete, "2026-02-14T08:00:00Z", "RUNNING", 5_000, 1500);
        activity(athlete, "2026-02-15T08:00:00Z", "RUNNING", 3_000, 700);
        activity(athlete, "2026-02-16T08:00:00Z", "CYCLING", 20_000, 2400);
        activity(stranger, "2026-02-16T08:00:00Z", "RUNNING", 21_100, 5000);
        UUID typed = activity(athlete, "2026-02-17T08:00:00Z", "RUNNING", 5_000, 1000);
        jdbc.update("UPDATE activities SET source = 'MANUAL' WHERE id = ?", typed);
        UUID race = race(athlete, LocalDate.of(2026, 4, 12), "RACE", true);
        jdbc.update("UPDATE athlete_results SET sport = 'RUNNING', distance_m = 21097, duration_s = 6300 WHERE event_id = ?", race);

        assertThat(year.fastestRuns(athlete, ROME, first, first.plusYears(1), 4950, 43_500)).containsExactly(
                new YearRecapRepository.RunRow(5000, 1500), new YearRecapRepository.RunRow(10_000, 3000),
                new YearRecapRepository.RunRow(21_097, 6300));
    }

    private UUID race(UUID user, LocalDate day, String kind, boolean result) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title, created_at) VALUES (?, ?, ?, ?, 'x', now())",
                id, user, day, kind);
        if (result) {
            jdbc.update("INSERT INTO athlete_results (id, user_id, event_id, happened_on, created_at) VALUES (?, ?, ?, ?, now())",
                    UUID.randomUUID(), user, id, day);
        }
        return id;
    }

    /** The watch's row keeps its own source: read from there, a session merged into it would lose its kilos. */
    @Test
    @DisplayName("una seduta unita alla riga dell'orologio si trova; una aperta, un CrossFit e un id che non è suo no")
    void theSessionsBehindTheGymWorkouts() {
        UUID alone = UUID.randomUUID();
        inApp(athlete, "2026-02-10T08:00:00Z", "STRENGTH", alone.toString());
        UUID merged = UUID.randomUUID();
        UUID watch = activity(athlete, "2026-02-11T08:00:00Z", "STRENGTH", null, 3600);
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, external_id, start_time, sport_type,
                                              data_quality)
                VALUES (?, ?, ?, 'IN_APP', ?, ?, 'STRENGTH', 20)
                """, UUID.randomUUID(), athlete, watch, merged.toString(),
                Timestamp.from(Instant.parse("2026-02-11T08:00:00Z")));
        inApp(athlete, "2026-02-12T08:00:00Z", "STRENGTH", "en-3");
        inApp(athlete, "2026-02-13T08:00:00Z", "CROSSFIT", UUID.randomUUID().toString());
        inApp(athlete, "2027-02-10T08:00:00Z", "STRENGTH", UUID.randomUUID().toString());
        inApp(stranger, "2026-02-10T08:00:00Z", "STRENGTH", UUID.randomUUID().toString());
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at) VALUES (?, ?, 'Aperta', ?)",
                UUID.randomUUID(), athlete, Timestamp.from(Instant.parse("2026-02-14T08:00:00Z")));

        assertThat(year.gymSessions(athlete, FROM, TO)).containsExactlyInAnyOrder(alone, merged);
    }

    private void run(UUID user, String start, Integer metres) {
        activity(user, start, "RUNNING", metres, 1800);
    }

    private void inApp(UUID user, String start, String sport, String externalId) {
        insert(user, start, sport, null, 3600, "IN_APP", externalId);
    }

    private UUID activity(UUID user, String start, String sport, Integer metres, Integer seconds) {
        return insert(user, start, sport, metres, seconds, "FIT_UPLOAD", UUID.randomUUID().toString());
    }

    private UUID insert(UUID user, String start, String sport, Integer metres, Integer seconds, String source,
            String externalId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, distance_m)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, user, source, externalId, Timestamp.from(Instant.parse(start)), sport, seconds, metres);
        return id;
    }
}
