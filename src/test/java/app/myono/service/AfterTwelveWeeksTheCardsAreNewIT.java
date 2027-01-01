package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.AthleteNow;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** «Ogni 12 settimane le schede vanno rifatte anche in base ai progressi dell'utente» (Davide, 01/01), on PostgreSQL: {@link FinishedPlans}. */
@SpringBootTest
@RequiresDocker
class AfterTwelveWeeksTheCardsAreNewIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate START = LocalDate.of(2026, 10, 5);
    private static final LocalDate END = START.plusWeeks(12).minusDays(1);
    private static final AthleteNow AFTER = new AthleteNow(ROME, END.plusDays(1), LocalTime.of(9, 0));

    @Autowired private JdbcTemplate jdbc;
    @Autowired private FinishedPlans finished;
    @Autowired private PlanNudge nudge;

    private UUID plan(UUID athlete, LocalDate start, LocalDate end, String status) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO macro_cycles (id, user_id, race_on, started_on, status, purposes, discipline, discipline_mix, days_per_week,
                                          unavailable_days, gym_asked, created_at)
                VALUES (?, ?, ?, ?, ?, 'IMPROVE_SPORT', 'STRENGTH', 'STRENGTH:3,RUNNING:2', 5, 'SUNDAY',
                        'STRENGTH|45|UPPER_LOWER|FULL_GYM|CHEST,LATS', ?)
                """, id, athlete, Date.valueOf(end), Date.valueOf(start), status, Timestamp.valueOf(start.atStartOfDay()));
        return id;
    }

    private void lifted(UUID athlete, LocalDate on, String exercise, String kg, boolean done, boolean lighter) {
        UUID session = UUID.randomUUID();
        Timestamp at = Timestamp.from(on.atTime(18, 0).atZone(ROME).toInstant());
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at, lighter) VALUES (?, ?, 'Spinta', ?, ?, ?)",
                session, athlete, at, at, lighter);
        UUID note = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name) VALUES (?, ?, 1, ?)", note, session, exercise);
        jdbc.update("INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed) VALUES (?, ?, 1, '8', ?::numeric, ?)",
                UUID.randomUUID(), note, kg, done);
    }

    private void ran(UUID athlete, LocalDate on, int metres, int seconds) {
        jdbc.update("""
                INSERT INTO athlete_results (id, user_id, happened_on, sport, distance_m, duration_s, created_at)
                VALUES (?, ?, ?, 'RUNNING', ?, ?, now())""", UUID.randomUUID(), athlete, Date.valueOf(on), metres, seconds);
    }

    @Test
    @DisplayName("finite le settimane la Home chiede delle schede nuove, con i progressi di quelle settimane e le risposte di quel piano")
    void theProgressAndTheAnswers() {
        UUID athlete = ItUsers.insert(jdbc, "dodici-settimane");
        UUID other = ItUsers.insert(jdbc, "dodici-settimane-altro");
        UUID plan = plan(athlete, START, END, "ACTIVE");
        for (int i = 0; i < 3; i++) {
            jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, macro_cycle_id) VALUES (?, ?, 'RUNNING', ?, ?, ?)",
                    UUID.randomUUID(), athlete, Date.valueOf(START.plusDays(i)), i == 0 ? "PLANNED" : "DONE", plan);
        }
        lifted(athlete, START, "Panca", "70", true, false);
        lifted(athlete, START.plusWeeks(5), "Panca", "77.5", true, false);
        lifted(athlete, START.plusWeeks(6), "Panca", "90", false, false);
        lifted(athlete, START.plusWeeks(7), "Panca", "50", true, true);
        lifted(athlete, END, "Panca", "75", true, false);
        lifted(athlete, END.plusDays(1), "Panca", "80", true, false);
        lifted(athlete, START, "Curl", "12", true, false);
        lifted(other, START, "Panca", "20", true, false);
        ran(athlete, START.plusDays(1), 5000, 1570);
        ran(athlete, END, 5000, 1490);

        assertThat(nudge.asksFor(athlete, new AthleteNow(ROME, END, LocalTime.of(9, 0))).shown()).as("l'ultimo giorno").isFalse();
        assertThat(nudge.asksFor(athlete, AFTER)).isEqualTo(new PlanNudge.Ask(true, plan, 12));

        var said = finished.of(athlete, plan, AFTER, Locale.ITALIAN).orElseThrow();
        assertThat(said).extracting("weeks", "due", "done", "gym").containsExactly(12, 3, 2, true);
        assertThat(said.progress()).containsExactly(new FinishedPlans.Progress("Panca", null, "70 kg", "77,5 kg", "+7,5 kg"),
                new FinishedPlans.Progress(null, "5k", "26:10", "24:50", "\u22121:20"));
        assertThat(finished.of(other, plan, AFTER, Locale.ITALIAN)).as("il piano di un altro").isEmpty();
        assertThat(finished.answersAfter(other, plan, AFTER)).isEmpty();

        var answers = finished.answersAfter(athlete, plan, AFTER).orElseThrow();
        assertThat(answers.reason()).isEqualTo(PlanReason.STRONGER);
        assertThat(answers.sports()).containsExactly(SportType.STRENGTH, SportType.RUNNING);
        assertThat(answers.trainable()).hasSize(6).doesNotContain(java.time.DayOfWeek.SUNDAY);
        assertThat(answers.shape()).extracting("sessions", "minutes").containsExactly(5, 45);
        assertThat(answers.shape().muscles()).hasSize(2);

        UUID next = plan(athlete, END.plusDays(1), END.plusWeeks(12), "ABANDONED");
        assertThat(nudge.asksFor(athlete, AFTER).finished()).as("un piano lasciato non risponde").isEqualTo(plan);
        jdbc.update("UPDATE macro_cycles SET status = 'ACTIVE' WHERE id = ?", next);
        assertThat(nudge.asksFor(athlete, AFTER).shown()).as("partito quello dopo").isFalse();
        assertThat(finished.of(athlete, next, AFTER, Locale.ITALIAN)).as("ancora in corso").isEmpty();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }
}
