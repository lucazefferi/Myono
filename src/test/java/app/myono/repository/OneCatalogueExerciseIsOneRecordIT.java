package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.GymRecord;

/**
 * <b>Un esercizio del catalogo è un record solo</b> (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §4.5): «Panca piana» in
 * una scheda e «Bench press» in un'altra, collegate allo stesso esercizio, sono una riga, con il nome dell'ultima
 * seduta. Un esercizio sostituito con uno più leggero tiene l'id della scheda ma non è lui, e resta per il suo nome.
 * Su PostgreSQL: il raggruppamento e le finestre li ha solo il database vero.
 */
@SpringBootTest
@RequiresDocker
class OneCatalogueExerciseIsOneRecordIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String INCLINE = "Barbell_Incline_Bench_Press_-_Medium_Grip";
    private static final String SQUAT = "Barbell_Squat";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private GymRecordRepository lifts;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = app.myono.ItUsers.insert(jdbc, "one-record");
    }

    @Test
    @DisplayName("«Panca piana» e «Bench press» collegate sono un record; un sostituto per oggi è il suo esercizio, non quello che ha sostituito")
    void oneCatalogueExerciseIsOneRecord() {
        UUID september = session(Instant.parse("2026-09-10T17:00:00Z"));
        lift(september, "Panca piana", BENCH, null, "80");
        UUID october = session(Instant.parse("2026-10-01T17:00:00Z"));
        lift(october, "Bench press", BENCH, null, "75");
        lift(october, "Squat", SQUAT, null, "100");
        // I sostituti per oggi (08/10) portano il loro id o il loro nome, mai quelli dell'esercizio di prima: un goblet
        // scritto a mano è un nome, un'inclinata scelta dall'elenco è la sua.
        lift(october, "Goblet squat", null, "Squat", "20");
        lift(october, "Panca inclinata con bilanciere", INCLINE, "Panca piana", "60");

        assertThat(lifts.bestLifts(athlete, ROME, "Nuovo esercizio"))
                .extracting(GymRecord::exercise, record -> record.weightKg().stripTrailingZeros().toPlainString())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Squat", "100"),
                        org.assertj.core.groups.Tuple.tuple("Bench press", "80"),
                        org.assertj.core.groups.Tuple.tuple("Panca inclinata con bilanciere", "60"),
                        org.assertj.core.groups.Tuple.tuple("Goblet squat", "20"));
        // E dice di quale esercizio del catalogo è il record, perché quello scritto a mano ci si accoppi (lotto 6):
        // il goblet scritto a mano è un nome.
        assertThat(lifts.bestLifts(athlete, ROME, "Nuovo esercizio")).extracting(GymRecord::catalogId)
                .containsExactly(SQUAT, BENCH, INCLINE, null);
    }

    private UUID session(Instant started) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Spinta', ?, ?)
                """, id, athlete, Timestamp.from(started), Timestamp.from(started.plusSeconds(3600)));
        return id;
    }

    private void lift(UUID session, String name, String catalogId, String replacedFrom, String kg) {
        UUID exercise = UUID.randomUUID();
        Integer position = jdbc.queryForObject(
                "SELECT count(*) + 1 FROM workout_exercise_notes WHERE session_id = ?", Integer.class, session);
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id, replaced_from)
                VALUES (?, ?, ?, ?, ?, ?)
                """, exercise, session, position, name, catalogId, replacedFrom);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '5', ?::numeric, true)
                """, UUID.randomUUID(), exercise, kg);
    }
}
