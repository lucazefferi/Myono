package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * Le tre misure che dicono quando un account sta riempiendo il disco (14/11), su un PostgreSQL vero: le sedute avviate
 * nel giorno con le righe che portano ({@code WorkoutStarts}), i giri scritti da un telefono nel mese
 * ({@code HealthWorkoutService.MOST_LAPS_PER_MONTH}) e quanto è grande il database ({@code DiskSpace}).
 *
 * <p>Nessun {@code DELETE FROM users}: ogni prova ha i suoi atleti, e gli altri restano fuori dal conto perché l'atleta è
 * nella query - che è proprio una delle cose da provare.
 */
@SpringBootTest
@RequiresDocker
class TheCountsThatFillTheDiskIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;
    @Autowired private ActivityLapRepository laps;
    @Autowired private DatabaseSizeRepository size;

    private UUID session(UUID athlete, Instant createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, created_at) VALUES (?, ?, 'Scheda', ?, ?)",
                id, athlete, java.sql.Timestamp.from(createdAt.minus(Duration.ofDays(400))),
                java.sql.Timestamp.from(createdAt));
        return id;
    }

    private void exercise(UUID session, int sets) {
        UUID exercise = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name) VALUES (?, ?, 1, 'Panca')",
                exercise, session);
        for (int i = 1; i <= sets; i++) {
            jdbc.update("INSERT INTO workout_set_logs (id, exercise_note_id, position) VALUES (?, ?, ?)",
                    UUID.randomUUID(), exercise, i);
        }
    }

    private void block(UUID session, int reps) {
        UUID block = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_blocks (id, session_id, position, kind) VALUES (?, ?, 1, 'WORK')", block, session);
        for (int i = 1; i <= reps; i++) {
            jdbc.update("INSERT INTO workout_block_reps (id, block_id, position) VALUES (?, ?, ?)",
                    UUID.randomUUID(), block, i);
        }
    }

    @Test
    @DisplayName("le sedute nate nelle ultime 24 ore si contano con le loro righe, anche spostate indietro, solo dell'atleta")
    void theStartsOfTheDayAreCountedWithTheirRows() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "avvii");
        UUID other = app.myono.ItUsers.insert(jdbc, "avvii-altro");
        Instant now = Instant.now();
        // Una palestra di oggi: un esercizio e tre serie, quattro righe; spostata indietro di un anno, conta lo stesso.
        exercise(session(athlete, now.minus(Duration.ofHours(2))), 3);
        // Una seduta a blocchi di oggi: un blocco e cinque ripetute, sei righe.
        block(session(athlete, now.minus(Duration.ofHours(1))), 5);
        // Di ieri l'altro, e di un altro atleta: fuori.
        exercise(session(athlete, now.minus(Duration.ofDays(2))), 10);
        exercise(session(other, now), 10);

        List<Object[]> found = sessions.startedSince(athlete, now.minus(Duration.ofDays(1)));

        assertThat(found).hasSize(1);
        assertThat(((Number) found.getFirst()[0]).longValue()).as("le sedute").isEqualTo(2);
        assertThat(((Number) found.getFirst()[1]).longValue()).as("le righe").isEqualTo(10);
    }

    @Test
    @DisplayName("un atleta senza sedute oggi ha zero e zero, non un nullo")
    void nothingIsZero() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "avvii-niente");

        Object[] row = sessions.startedSince(athlete, Instant.now().minus(Duration.ofDays(1))).getFirst();

        assertThat(((Number) row[0]).longValue()).isZero();
        assertThat(((Number) row[1]).longValue()).isZero();
    }

    @Test
    @DisplayName("i giri di un telefono nel mese si contano per atleta e fonte, i vecchi no")
    void theLapsOfTheMonthAreCounted() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "giri");
        UUID activity = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s)
                VALUES (?, ?, 'WATCH', ?, now(), 'RUNNING', 3600)
                """, activity, athlete, UUID.randomUUID().toString());
        for (int i = 1; i <= 6; i++) {
            String source = i <= 4 ? "HEALTHKIT" : "FIT_UPLOAD";
            String age = i == 1 ? "40 days" : "1 hour";
            jdbc.update("INSERT INTO activity_laps (user_id, activity_id, lap_index, elapsed_s, source, created_at)"
                    + " VALUES (?, ?, ?, 60, ?, now() - CAST(? AS interval))", athlete, activity, i, source, age);
        }

        assertThat(laps.writtenSince(athlete, "healthkit", Instant.now().minus(Duration.ofDays(30))))
                .as("tre giri recenti dal telefono: il vecchio e quelli del .FIT fuori").isEqualTo(3);
        assertThat(laps.writtenSince(UUID.randomUUID(), "HEALTHKIT", Instant.now().minus(Duration.ofDays(30))))
                .isZero();
    }

    @Test
    @DisplayName("la misura del database è quella di PostgreSQL, qualche megabyte almeno")
    void theDatabaseHasASize() {
        assertThat(size.bytes()).isGreaterThan(1024L * 1024);
    }
}
