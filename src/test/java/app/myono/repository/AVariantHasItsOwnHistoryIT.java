package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ExerciseKey;
import app.myono.dto.ExerciseLoadPoint;
import app.myono.dto.GymRecord;
import app.myono.dto.UsedVariant;
import app.myono.service.ExerciseHistory;
import app.myono.service.TrainingPlanService;

/**
 * <b>A variant has a history of its own</b> (23/12, Luca: «ogni esercizio ha uno storico diverso per le varianti, tipo
 * "push down cavo, variante braccio singolo" "push down cavo" "push down cavo variante con sbarra"»; the report: half the
 * load on one arm «inquina il trend»). On PostgreSQL: the queries of the history read the exercise without its variants
 * and each variant by itself, however it was typed; the records split the same way and carry the variant in their name;
 * and the chips of «Imposta una variante» are this athlete's only.
 */
@SpringBootTest
@RequiresDocker
class AVariantHasItsOwnHistoryIT extends DatabaseIntegrationTestBase {

    private static final String PUSHDOWN = "Triceps_Pushdown";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;
    @Autowired private GymRecordRepository records;
    @Autowired private ExerciseHistory history;

    @Test
    @DisplayName("lo storico dell'esercizio non legge le sue varianti, e ogni variante legge solo se stessa")
    void theHistoryIsSplitByVariant() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "variant-history");
        UUID other = app.myono.ItUsers.insert(jdbc, "variant-history-other");
        lift(athlete, PUSHDOWN, "Push down al cavo", null, "40", "2026-09-01T17:00:00Z");
        lift(athlete, PUSHDOWN, "Push down al cavo", "braccio singolo", "20", "2026-09-08T17:00:00Z");
        lift(athlete, PUSHDOWN, "Pushdown", "Braccio Singolo", "22.5", "2026-09-15T17:00:00Z");
        lift(athlete, PUSHDOWN, "Push down al cavo", "con sbarra", "45", "2026-09-16T17:00:00Z");
        lift(athlete, null, "Curl mio", "presa larga", "12", "2026-09-17T17:00:00Z");
        lift(athlete, null, "Curl mio", null, "14", "2026-09-18T17:00:00Z");
        lift(other, PUSHDOWN, "Push down al cavo", "braccio singolo", "99", "2026-09-19T17:00:00Z");

        ExerciseKey plain = ExerciseKey.ofLine(PUSHDOWN, "x", null);
        ExerciseKey oneArm = ExerciseKey.ofLine(PUSHDOWN, "x", "braccio singolo");
        ExerciseKey freeWide = ExerciseKey.ofLine(null, "curl MIO", "Presa larga");

        assertThat(history.sets(athlete, plain, 50)).extracting(set -> set.kg().stripTrailingZeros().toPlainString())
                .as("the exercise without its variants").containsExactly("40");
        assertThat(history.sets(athlete, oneArm, 50)).extracting(set -> set.kg().stripTrailingZeros().toPlainString())
                .as("the variant, however it was typed, and not another athlete's").containsExactly("22.5", "20");
        assertThat(history.lastLoads(athlete, oneArm)).extracting(kg -> kg.stripTrailingZeros().toPlainString())
                .containsExactly("22.5");
        assertThat(history.lastLoads(athlete, plain)).extracting(kg -> kg.stripTrailingZeros().toPlainString())
                .containsExactly("40");
        assertThat(history.sets(athlete, freeWide, 50)).extracting(set -> set.kg().stripTrailingZeros().toPlainString())
                .as("a hand-written exercise has its variants too").containsExactly("12");
        assertThat(history.sets(athlete, ExerciseKey.ofLine(null, "Curl mio", null), 50))
                .extracting(set -> set.kg().stripTrailingZeros().toPlainString()).containsExactly("14");

        List<ExerciseLoadPoint> points = history.points(athlete, List.of(plain, oneArm), 50);
        assertThat(points).extracting(ExerciseLoadPoint::key).as("each point says which of the two it is")
                .containsExactlyInAnyOrder(plain, oneArm, oneArm);
        assertThat(history.finishedWith(athlete, List.of(oneArm), 10)).hasSize(2);
        assertThat(history.finishedWith(athlete, List.of(plain), 10)).hasSize(1);
    }

    @Test
    @DisplayName("i record: uno dell'esercizio e uno per variante, con la variante nel nome")
    void aVariantHasItsOwnRecord() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "variant-records");
        lift(athlete, PUSHDOWN, "Push down al cavo", null, "40", "2026-09-01T17:00:00Z");
        lift(athlete, PUSHDOWN, "Push down al cavo", "braccio singolo", "20", "2026-09-08T17:00:00Z");
        lift(athlete, PUSHDOWN, "Push down al cavo", "Braccio singolo", "22.5", "2026-09-15T17:00:00Z");

        List<GymRecord> best = records.bestLifts(athlete, ZoneId.of("Europe/Rome"), TrainingPlanService.NEW_EXERCISE_NAME);

        assertThat(best).extracting(record -> record.exercise() + " " + record.weightKg().stripTrailingZeros().toPlainString())
                .containsExactlyInAnyOrder("Push down al cavo 40", "Push down al cavo · Braccio singolo 22.5");
    }

    @Test
    @DisplayName("le varianti già usate: dell'atleta, la più recente prima, una per esercizio e scrittura")
    void theVariantsAlreadyUsed() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "variant-used");
        UUID other = app.myono.ItUsers.insert(jdbc, "variant-used-other");
        lift(athlete, PUSHDOWN, "Push down al cavo", "braccio singolo", "20", "2026-09-08T17:00:00Z");
        lift(athlete, PUSHDOWN, "Push down al cavo", "braccio singolo", "22.5", "2026-09-15T17:00:00Z");
        lift(athlete, PUSHDOWN, "Push down al cavo", "con sbarra", "45", "2026-09-16T17:00:00Z");
        lift(athlete, PUSHDOWN, "Push down al cavo", null, "40", "2026-09-17T17:00:00Z");
        lift(other, PUSHDOWN, "Push down al cavo", "di un altro", "99", "2026-09-18T17:00:00Z");

        List<UsedVariant> used = sessions.variantsUsed(athlete, PageRequest.of(0, 200));

        assertThat(used).extracting(UsedVariant::variant).containsExactly("con sbarra", "braccio singolo");
        assertThat(used.get(1).last()).as("the last workout that had it").isEqualTo(Instant.parse("2026-09-15T17:00:00Z"));
        assertThat(used).extracting(UsedVariant::exercise).containsOnly(ExerciseKey.ofLine(PUSHDOWN, "x", null));
        assertThat(sessions.variantsUsed(athlete, PageRequest.of(0, 1))).as("the window is the cap").hasSize(1);
    }

    /** A finished workout with one row, in a variant or not, and its first set ticked. */
    private void lift(UUID athlete, String catalogId, String name, String variant, String kg, String when) {
        UUID session = UUID.randomUUID();
        Instant started = Instant.parse(when);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Braccia', ?, ?)
                """, session, athlete, Timestamp.from(started), Timestamp.from(started.plusSeconds(3600)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id, variant)
                VALUES (?, ?, 1, ?, ?, ?)
                """, exercise, session, name, catalogId, variant);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '5', ?::numeric, true)
                """, UUID.randomUUID(), exercise, kg);
    }
}
