package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ExerciseKey;

/**
 * <b>The strongest set of every exercise</b> (23/12), read on PostgreSQL for the worth of a set in «Cosa hai allenato»: the
 * kg raised by the reps up to 30, the reps alone without a load, by the same key as the history and by its slot (one side at
 * a time, loaded or not); ticked sets only, of this athlete, inside the stretch asked.
 */
@SpringBootTest
@RequiresDocker
class TheBestSetsOfAnAthleteIT extends DatabaseIntegrationTestBase {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final Instant FROM = Instant.parse("2026-09-01T00:00:00Z");
    private static final Instant UNTIL = Instant.parse("2026-10-01T00:00:00Z");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private GymRecordRepository records;

    @Test
    @DisplayName("il meglio per esercizio e per modo: chili alzati dalle ripetizioni, o le ripetizioni; solo serie spuntate, solo sue, solo nel periodo")
    void theBestOfEachSlot() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "best-sets");
        UUID other = app.myono.ItUsers.insert(jdbc, "best-sets-other");

        UUID bench = exercise(athlete, BENCH, "Panca piana", null, false, "2026-09-10T17:00:00Z");
        set(bench, 1, "10", "60", true);
        set(bench, 2, "8-10", "70", true);
        set(bench, 3, "5", "100", false);
        set(bench, 4, "50", "40", true);
        UUID renamed = exercise(athlete, BENCH, "Bench press", null, false, "2026-09-17T17:00:00Z");
        set(renamed, 1, "6", "75", true);
        UUID oneArm = exercise(athlete, null, " Push Down ", null, true, "2026-09-12T17:00:00Z");
        set(oneArm, 1, "12", "10", true);
        set(oneArm, 2, "15", null, true);
        set(oneArm, 3, "20", "0", true);
        UUID variant = exercise(athlete, null, "push down", "Con Sbarra", false, "2026-09-13T17:00:00Z");
        set(variant, 1, "10", "30", true);
        set(exercise(athlete, BENCH, "Panca piana", null, false, "2026-08-20T17:00:00Z"), 1, "10", "200", true);
        set(exercise(athlete, BENCH, "Panca piana", null, false, "2025-02-20T17:00:00Z"), 1, "1", "210", true);
        set(exercise(athlete, BENCH, "Panca piana", null, false, "2026-10-01T00:00:00Z"), 1, "10", "200", true);
        set(exercise(other, BENCH, "Panca piana", null, false, "2026-09-11T17:00:00Z"), 1, "10", "300", true);

        java.util.List<app.myono.dto.SetBest> rows = records.bestSets(athlete, FROM, UNTIL);
        Map<String, Double> best = new java.util.HashMap<>();
        rows.stream().filter(row -> !row.at().isBefore(FROM)).forEach(row -> best.merge(row.slot(), row.strength(), Math::max));

        String benchKey = ExerciseKey.ofLine(BENCH, "x", null).value();
        String pushDown = ExerciseKey.ofLine(null, "Push down", null).value();
        assertThat(best).containsOnlyKeys(ExerciseKey.slot(benchKey, false, true), ExerciseKey.slot(pushDown, true, true),
                ExerciseKey.slot(pushDown, true, false),
                ExerciseKey.slot(ExerciseKey.ofLine(null, "Push down", "con sbarra").value(), false, true));
        assertThat(best.get(ExerciseKey.slot(benchKey, false, true)))
                .as("75 kg per 6 = 90; 70 per «8-10» = 88,7; 40 per 50 conta 30 ripetizioni = 80; non la serie non fatta, non agosto, non l'altro atleta")
                .isCloseTo(90, within(.001));
        assertThat(best.get(ExerciseKey.slot(pushDown, true, true))).isCloseTo(14, within(.001));
        assertThat(best.get(ExerciseKey.slot(pushDown, true, false))).as("senza carico, e a zero chili: le ripetizioni")
                .isCloseTo(20, within(.001));
        assertThat(rows).filteredOn(row -> row.slot().equals(ExerciseKey.slot(benchKey, false, true)))
                .as("una riga per allenamento, con il suo inizio: ognuno si misura su quelli prima")
                .extracting(row -> row.at() + " " + Math.round(row.strength()))
                .containsExactlyInAnyOrder("2026-09-10T17:00:00Z 89", "2026-09-17T17:00:00Z 90", "2026-08-20T17:00:00Z 267");
        assertThat(rows).filteredOn(row -> row.at().isBefore(FROM)).as("prima del periodo una riga sola per esercizio: il record di tutto lo storico")
                .singleElement().satisfies(row -> assertThat(row.top()).isEqualTo(210));
        assertThat(rows).filteredOn(row -> row.at().toString().startsWith("2026-09-17")).extracting(app.myono.dto.SetBest::top)
                .as("il record è il carico, non la forza").containsExactly(75.0);
        assertThat(records.bestSets(other, FROM, UNTIL)).hasSize(1);
    }

    /** A finished workout with one exercise row; the row, to add sets to it. */
    private UUID exercise(UUID athlete, String catalogId, String name, String variant, boolean singleLimb, String when) {
        UUID session = UUID.randomUUID();
        Instant started = Instant.parse(when);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Spinta', ?, ?)
                """, session, athlete, Timestamp.from(started), Timestamp.from(started.plusSeconds(3600)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id, variant, single_limb)
                VALUES (?, ?, 1, ?, ?, ?, ?)
                """, exercise, session, name, catalogId, variant, singleLimb);
        return exercise;
    }

    private void set(UUID exercise, int position, String reps, String kg, boolean done) {
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, ?, ?, ?::numeric, ?)
                """, UUID.randomUUID(), exercise, position, reps, kg, done);
    }
}
