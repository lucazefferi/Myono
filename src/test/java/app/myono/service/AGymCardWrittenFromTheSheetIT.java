package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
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
import app.myono.dto.ManualActivityForm;
import app.myono.RequiresDocker;

/**
 * <b>La palestra di «Registra un allenamento» è la scheda fatta, sul database vero</b> (08/12, Luca: «Registra allenamento
 * fa schifo per palestra [...] deve far scegliere la scheda fatta»).
 *
 * <p>Il giro intero che i mock non vedono: la seduta nasce finita, ieri a mezzogiorno nel fuso dell'atleta e lunga quanto
 * detto, con gli esercizi e le serie della scheda spuntate; lo storico ha il suo allenamento (dall'app, con la seduta come
 * id), e la palestra in programma ieri si chiude. Nasce finita e non aperta: una seduta aperta di ieri senza serie
 * spuntate la cancellerebbe la pulizia delle sedute dimenticate ({@code closeForgottenWorkouts}) dopo due ore.
 */
@SpringBootTest
@RequiresDocker
class AGymCardWrittenFromTheSheetIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ManualActivityService manual;
    @Autowired private AthleteClock clock;

    private UUID athlete;
    private UUID card;

    @BeforeEach
    void anAthleteWithACard() {
        athlete = ItUsers.insert(jdbc, "manual-gym-card-" + UUID.randomUUID());
        card = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", card, athlete);
        for (int position = 0; position < 2; position++) {
            UUID exercise = UUID.randomUUID();
            jdbc.update("INSERT INTO training_plan_exercises (id, plan_id, position, name) VALUES (?, ?, ?, ?)",
                    exercise, card, position, position == 0 ? "Panca piana" : "Rematore");
            for (int set = 0; set < 3; set++) {
                jdbc.update("INSERT INTO training_plan_sets (id, exercise_id, position, reps, weight_kg) VALUES (?, ?, ?, '8', 60)",
                        UUID.randomUUID(), exercise, set);
            }
        }
    }

    @Test
    @DisplayName("la scheda scritta per ieri è una seduta finita di ieri, con le sue serie fatte, e chiude la palestra in programma")
    void theCardBecomesYesterdaysWorkout() {
        LocalDate today = clock.today(athlete);
        ZoneId zone = clock.zoneOf(athlete);
        UUID planned = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'STRENGTH', ?)",
                planned, athlete, java.sql.Date.valueOf(today.minusDays(1)));

        ManualActivityService.Recorded recorded = manual.recordFromTheSheet(athlete, new ManualActivityForm("STRENGTH",
                null, null, "1", "10", "0", null, null, ManualActivityForm.YESTERDAY, null, card.toString()));

        assertThat(recorded.isSaved()).isTrue();
        var session = jdbc.queryForMap("SELECT id, plan_id, started_at, finished_at FROM workout_sessions WHERE user_id = ?",
                athlete);
        assertThat(session.get("plan_id")).isEqualTo(card);
        var start = ((java.sql.Timestamp) session.get("started_at")).toInstant();
        var end = ((java.sql.Timestamp) session.get("finished_at")).toInstant();
        assertThat(start.atZone(zone).toLocalDate()).isEqualTo(today.minusDays(1));
        assertThat(start.atZone(zone).toLocalTime()).isEqualTo(LocalTime.NOON);
        assertThat(java.time.Duration.between(start, end)).isEqualTo(java.time.Duration.ofMinutes(70));

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM workout_set_logs s JOIN workout_exercise_notes e ON e.id = s.exercise_note_id
                WHERE e.session_id = ? AND s.completed""", Integer.class, session.get("id")))
                .as("le sei serie della scheda, fatte").isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ? AND external_id = ?",
                Integer.class, athlete, session.get("id").toString()))
                .as("lo storico ha l'allenamento, e uno solo").isOne();
        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, planned))
                .isEqualTo("DONE");
        assertThat(recorded.ticked()).as("la conferma nomina la seduta chiusa").isNotNull();
        assertThat(jdbc.queryForObject("SELECT training_load FROM activities WHERE user_id = ? AND external_id = ?",
                java.math.BigDecimal.class, athlete, session.get("id").toString()))
                .as("conta nel carico, come la palestra scritta a mano").isPositive();
    }

    /**
     * <b>Un doppio tocco su «Salva» scrive una seduta sola</b> (revisione dell'08/12): il foglio non spegne il bottone
     * mentre parte, e due richieste con la stessa scheda scrivevano due sedute finite - lo storico della palestra, i record
     * e il tetto del giorno le contavano due volte.
     */
    @Test
    @DisplayName("la stessa scheda salvata due volte di seguito è una seduta sola")
    void aDoubleTapWritesOneWorkout() {
        ManualActivityForm form = new ManualActivityForm("STRENGTH", null, null, "1", "0", "0", null, null,
                ManualActivityForm.YESTERDAY, null, card.toString());

        assertThat(manual.recordFromTheSheet(athlete, form).isSaved()).isTrue();
        assertThat(manual.recordFromTheSheet(athlete, form).isSaved()).as("il secondo tocco risponde come il primo").isTrue();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_sessions WHERE user_id = ?", Integer.class, athlete))
                .isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athlete))
                .isOne();
    }

    @Test
    @DisplayName("la scheda di un altro atleta non si registra, e niente si scrive")
    void anotherAthletesCardIsNotRecorded() {
        UUID other = ItUsers.insert(jdbc, "manual-gym-other-" + UUID.randomUUID());

        ManualActivityService.Recorded recorded = manual.recordFromTheSheet(other, new ManualActivityForm("STRENGTH",
                null, null, "1", "0", "0", null, null, ManualActivityForm.TODAY, null, card.toString()));

        assertThat(recorded.isSaved()).isFalse();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workout_sessions WHERE user_id = ?", Integer.class, other))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, other)).isZero();
    }
}
