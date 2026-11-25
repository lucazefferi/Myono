package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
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
 * Cosa l'atleta ha allenato ieri e l'altro ieri, letto da PostgreSQL per il controllo del mattino: il giorno nel fuso
 * dell'atleta, solo le sue righe, e della palestra solo gli esercizi fatti davvero.
 */
@SpringBootTest
@RequiresDocker
class RecentTrainingRepositoryIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 29);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private RecentTrainingRepository repository;

    private static Timestamp at(LocalDate day, int hour, int minute) {
        return Timestamp.from(LocalDateTime.of(day, java.time.LocalTime.of(hour, minute)).atZone(ROME).toInstant());
    }

    private void workout(UUID athlete, String sport, Timestamp start) {
        jdbc.update("INSERT INTO activities (id, user_id, start_time, sport_type) VALUES (gen_random_uuid(), ?, ?, ?)",
                athlete, start, sport);
    }

    @Test
    @DisplayName("una corsa alle 23:30 di Roma è di quel giorno; fuori dalla finestra e di un altro atleta non si legge")
    void theDayIsTheAthletes() {
        UUID athlete = ItUsers.insert(jdbc, "recenti-giorno");
        UUID other = ItUsers.insert(jdbc, "recenti-altro");
        workout(athlete, "RUNNING", at(TODAY.minusDays(1), 23, 30));
        workout(athlete, "CYCLING", at(TODAY.minusDays(2), 0, 15));
        workout(athlete, "SWIMMING", at(TODAY.minusDays(3), 23, 59));
        workout(athlete, "WALKING", at(TODAY, 6, 0));
        workout(other, "RUNNING", at(TODAY.minusDays(1), 9, 0));

        assertThat(repository.workouts(athlete, TODAY.minusDays(2), TODAY.minusDays(1), ROME)).containsExactlyInAnyOrder(
                new RecentTrainingRepository.Done("RUNNING", TODAY.minusDays(1), null, "FIT_UPLOAD"),
                new RecentTrainingRepository.Done("CYCLING", TODAY.minusDays(2), null, "FIT_UPLOAD"));
    }

    @Test
    @DisplayName("palestra: contano gli esercizi con una serie spuntata delle sedute finite, non quelli lasciati fuori")
    void onlyWhatWasDone() {
        UUID athlete = ItUsers.insert(jdbc, "recenti-palestra");
        UUID other = ItUsers.insert(jdbc, "recenti-palestra-altro");
        UUID finished = session(athlete, at(TODAY.minusDays(1), 23, 10), true);
        exercise(finished, 1, "Squat", false, true);
        exercise(finished, 2, "Panca piana", false, false);
        exercise(finished, 3, "Croci ai cavi", true, true);
        exercise(session(athlete, at(TODAY.minusDays(1), 8, 0), false), 1, "Stacco", false, true);
        exercise(session(other, at(TODAY.minusDays(1), 8, 0), true), 1, "Affondi", false, true);

        assertThat(repository.gymExercises(athlete, TODAY.minusDays(2), TODAY.minusDays(1), ROME))
                .containsExactly(new RecentTrainingRepository.Exercise(null, "Squat", TODAY.minusDays(1)));
    }

    /**
     * Le gare dei giorni prima (02/11, Luca: «gli allenamenti pesanti e le gare dei giorni prima devono contare un giorno
     * dopo»): quelle segnate, anche senza la corsa dell'orologio; non un test, non oggi, non di un altro atleta.
     */
    @Test
    @DisplayName("le gare segnate ieri e l'altro ieri, con la disciplina e il titolo; non i test, non oggi, non degli altri")
    void theRacesOfTheDaysBefore() {
        UUID athlete = ItUsers.insert(jdbc, "recenti-gare");
        UUID other = ItUsers.insert(jdbc, "recenti-gare-altro");
        event(athlete, TODAY.minusDays(1), "RACE", "RUNNING", "Corsa dei Santi");
        event(athlete, TODAY.minusDays(2), "RACE", null, "Gara senza disciplina");
        event(athlete, TODAY.minusDays(1), "TEST", "RUNNING", "Test 5 km");
        event(athlete, TODAY, "RACE", "RUNNING", "Gara di oggi");
        event(athlete, TODAY.minusDays(3), "RACE", "RUNNING", "Gara di tre giorni fa");
        event(other, TODAY.minusDays(1), "RACE", "RUNNING", "Gara di un altro");

        assertThat(repository.races(athlete, TODAY.minusDays(2), TODAY.minusDays(1))).containsExactlyInAnyOrder(
                new RecentTrainingRepository.Race("RUNNING", TODAY.minusDays(1), "Corsa dei Santi"),
                new RecentTrainingRepository.Race(null, TODAY.minusDays(2), "Gara senza disciplina"));
    }

    /**
     * «I più usati prima» nel foglio del catalogo (25/11): gli esercizi collegati delle sedute finite, il più fatto prima;
     * non quelli lasciati fuori, non una seduta aperta, non prima della finestra, non di un altro atleta.
     */
    @Test
    @DisplayName("i più usati: il più fatto prima, solo sedute finite e sue, dalla data chiesta")
    void theMostUsedComeFirst() {
        UUID athlete = ItUsers.insert(jdbc, "recenti-usati");
        UUID other = ItUsers.insert(jdbc, "recenti-usati-altro");
        String squat = "Barbell_Squat";
        String bench = "Barbell_Bench_Press_-_Medium_Grip";
        String row = "Bent_Over_Barbell_Row";
        for (int day = 1; day <= 3; day++) {
            linked(session(athlete, at(TODAY.minusDays(day), 18, 0), true), 1, bench, false);
        }
        linked(session(athlete, at(TODAY.minusDays(4), 18, 0), true), 1, squat, false);
        linked(session(athlete, at(TODAY.minusDays(5), 18, 0), true), 1, row, true);
        linked(session(athlete, at(TODAY.minusDays(1), 8, 0), false), 1, row, false);
        linked(session(athlete, at(TODAY.minusDays(400), 18, 0), true), 1, row, false);
        for (int day = 1; day <= 5; day++) {
            linked(session(other, at(TODAY.minusDays(day), 18, 0), true), 1, row, false);
        }
        exercise(session(athlete, at(TODAY.minusDays(2), 7, 0), true), 1, "Esercizio mio", false, true);

        assertThat(repository.mostUsed(athlete, at(TODAY.minusDays(365), 0, 0).toInstant()))
                .containsExactly(bench, squat);
    }

    private void linked(UUID session, int position, String catalogId, boolean leftOut) {
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, left_out, catalog_id)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?)
                """, session, position, catalogId, leftOut, catalogId);
    }

    private void event(UUID athlete, LocalDate day, String kind, String sport, String title) {
        jdbc.update("""
                INSERT INTO athlete_events (id, user_id, event_on, kind, sport, title)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?)
                """, athlete, java.sql.Date.valueOf(day), kind, sport, title);
    }

    private UUID session(UUID athlete, Timestamp start, boolean finished) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at) VALUES (?, ?, 'Scheda', ?, ?)
                """, id, athlete, start, finished ? new Timestamp(start.getTime() + 3_600_000) : null);
        return id;
    }

    private void exercise(UUID session, int position, String name, boolean leftOut, boolean ticked) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, left_out)
                VALUES (?, ?, ?, ?, ?)
                """, id, session, position, name, leftOut);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, completed) VALUES (gen_random_uuid(), ?, 1, ?)
                """, id, ticked);
    }
}
