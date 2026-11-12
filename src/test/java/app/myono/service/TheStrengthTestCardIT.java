package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.AthleteEventView;
import app.myono.dto.ResultView;
import app.myono.model.EventKind;
import app.myono.model.SportType;

/**
 * La scheda del test di forza sul database vero (V211, 06/11, Davide: <i>«Quando programma un test di forza deve anche
 * creare la scheda eseguibile corrispondente»</i>): una per atleta, scritta la prima volta e ritrovata dopo, con le tre
 * alzate legate al catalogo; e il risultato letto dalla seduta della scheda finita il giorno del test.
 */
@SpringBootTest
@RequiresDocker
class TheStrengthTestCardIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private StrengthTestCard testCard;
    @Autowired private WorkoutSessionService workouts;
    @Autowired private AthleteClock clock;

    @Test
    @DisplayName("una scheda per atleta: scritta la prima volta, ritrovata dopo, con le tre alzate del catalogo; un'altra no")
    void oneCardPerAthlete() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "strength-card");

        UUID card = testCard.idFor(athlete, Locale.ITALIAN).orElseThrow();
        assertThat(testCard.idFor(athlete, Locale.ITALIAN)).as("il test dopo la ritrova").contains(card);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM training_plans WHERE user_id = ? AND strength_test",
                Integer.class, athlete)).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT catalog_id FROM training_plan_exercises WHERE plan_id = ? ORDER BY position",
                String.class, card)).containsExactlyElementsOf(StrengthTestCard.CATALOG);
        assertThat(jdbc.queryForList("""
                SELECT s.reps FROM training_plan_sets s JOIN training_plan_exercises e ON e.id = s.exercise_id
                 WHERE e.plan_id = ? ORDER BY e.position, s.position""", String.class, card))
                .containsExactly("8", "5", "5", "8", "5", "5", "8", "5", "5");

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO training_plans (id, user_id, name, position, sport, strength_test, created_at, updated_at)
                VALUES (?, ?, 'Un altro test', 0, 'STRENGTH', true, now(), now())""", UUID.randomUUID(), athlete))
                .as("l'indice dice una sola").isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("il risultato del test dalle sedute finite quel giorno, qualunque scheda: la serie spuntata più pesante")
    void theResultComesFromTheSession() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "strength-card-result");
        UUID card = testCard.idFor(athlete, Locale.ITALIAN).orElseThrow();
        ZoneId zone = clock.zoneOf(athlete);
        LocalDate testDay = LocalDate.of(2026, 11, 9);

        UUID session = workouts.start(athlete, card).sessionId();
        List<Map<String, Object>> sets = jdbc.queryForList("""
                SELECT s.id, n.exercise_name FROM workout_set_logs s JOIN workout_exercise_notes n ON n.id = s.exercise_note_id
                 WHERE n.session_id = ? ORDER BY n.position, s.position""", session);
        assertThat(sets).hasSize(9);
        String[] squat = {"50", "70", "85"};
        for (int i = 0; i < 3; i++) {
            jdbc.update("UPDATE workout_set_logs SET weight_kg = ?, completed = true WHERE id = ?", new BigDecimal(squat[i]),
                    sets.get(i).get("id"));
        }
        jdbc.update("UPDATE workout_set_logs SET weight_kg = 60, completed = true WHERE id = ?", sets.get(3).get("id"));
        jdbc.update("UPDATE workout_set_logs SET weight_kg = 90, completed = false WHERE id = ?", sets.get(5).get("id"));
        jdbc.update("UPDATE workout_sessions SET started_at = ?, finished_at = ? WHERE id = ?",
                Timestamp.from(testDay.atTime(18, 0).atZone(zone).toInstant()),
                Timestamp.from(testDay.atTime(19, 0).atZone(zone).toInstant()), session);

        // E lo stacco fatto lo stesso giorno in un'altra seduta, senza la scheda del test (07/11, «Correzione 1 ok»): si legge.
        UUID other = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at) VALUES (?, ?, 'Gambe', ?, ?)",
                other, athlete, Timestamp.from(testDay.atTime(20, 0).atZone(zone).toInstant()),
                Timestamp.from(testDay.atTime(21, 0).atZone(zone).toInstant()));
        UUID deadlift = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name) VALUES (?, ?, 1, 'Stacco da terra')",
                deadlift, other);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '5', 100, true)""", UUID.randomUUID(), deadlift);

        AthleteEventView test = new AthleteEventView(UUID.randomUUID(), testDay, EventKind.TEST, "Test di forza", null,
                SportType.STRENGTH, -1, null, null, null, false);
        AthleteEventView dayAfter = new AthleteEventView(UUID.randomUUID(), testDay.plusDays(1), EventKind.TEST,
                "Test di forza", null, SportType.STRENGTH, 0, null, null, null, false);

        Map<UUID, ResultView.Test> lifts = testCard.liftsFor(athlete, List.of(test, dayAfter));

        assertThat(lifts).containsOnlyKeys(test.id());
        ResultView.Test read = lifts.get(test.id());
        assertThat(read.squatKg()).isEqualByComparingTo("85");
        assertThat(read.squatReps()).isEqualTo((short) 5);
        assertThat(read.benchKg()).as("la serie da 90 non è spuntata").isEqualByComparingTo("60");
        assertThat(read.benchReps()).isEqualTo((short) 8);
        assertThat(read.deadliftKg()).as("dall'altra seduta del giorno").isEqualByComparingTo("100");
        assertThat(read.deadliftReps()).isEqualTo((short) 5);
    }
}
