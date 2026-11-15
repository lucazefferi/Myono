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
import app.myono.RequiresDocker;
import app.myono.dto.ManualActivityForm;

/**
 * <b>«Registra un allenamento» per ieri, sul database vero</b> (14/11). Un tester: «ieri sera mi sono allenato e l'ho
 * scritto sta mattina ma non capisco come inserirlo nella giornata di ieri».
 *
 * <p>Il giro intero che le prove con i mock non vedono: l'allenamento nasce ieri a mezzogiorno nel fuso dell'atleta, la
 * seduta di corsa in programma ieri si chiude ({@code PlannedSessionService.onWorkoutRecorded}, che ascolta l'evento
 * nella stessa transazione), e la conferma la nomina - perché la legge dopo l'evento, e l'evento è sincrono. Quella di
 * oggi resta da fare.
 */
@SpringBootTest
@RequiresDocker
class AWorkoutWrittenForYesterdayClosesYesterdayIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ManualActivityService manual;
    @Autowired private AthleteClock clock;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = ItUsers.insert(jdbc, "manual-yesterday-" + UUID.randomUUID());
    }

    private UUID aRunPlannedOn(LocalDate day) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', ?)",
                id, athlete, java.sql.Date.valueOf(day));
        return id;
    }

    @Test
    @DisplayName("una corsa scritta per ieri sta ieri, chiude la corsa in programma ieri e la conferma lo dice")
    void yesterdaysRunClosesYesterdaysSession() {
        LocalDate today = clock.today(athlete);
        ZoneId zone = clock.zoneOf(athlete);
        UUID yesterdays = aRunPlannedOn(today.minusDays(1));
        UUID todays = aRunPlannedOn(today);

        ManualActivityService.Recorded recorded = manual.record(athlete, new ManualActivityForm(
                "RUNNING", "6", "0", null, "35", null, null, null, ManualActivityForm.YESTERDAY, null));

        assertThat(recorded.isSaved()).isTrue();
        var start = jdbc.queryForObject("SELECT start_time FROM activities WHERE user_id = ?",
                java.sql.Timestamp.class, athlete).toInstant().atZone(zone);
        assertThat(start.toLocalDate()).isEqualTo(today.minusDays(1));
        assertThat(start.toLocalTime()).isEqualTo(LocalTime.NOON);

        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, yesterdays))
                .isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, todays))
                .as("la corsa di oggi resta da fare").isEqualTo("PLANNED");
        assertThat(recorded.ticked()).as("la conferma nomina la seduta chiusa").isNotNull();
        assertThat(recorded.ticked().daysAgo()).isEqualTo(1);
        assertThat(recorded.ticked().day()).isEqualTo(today.minusDays(1));
    }

    /**
     * <b>Dal coach, sette giorni fa</b> (Luca, 15/11: <i>«Il coach deve poter registrare allenamenti fino a 7 giorni
     * passati»</i>). La stessa strada del foglio: l'allenamento a mezzogiorno di quel giorno, con le calorie e il carico
     * calcolati come per oggi, e la corsa in programma quel giorno chiusa anche se per la pagina è già definitiva (più di
     * tre giorni): la chiude l'evento dell'import, come farebbe un orologio. E la conferma sa che è la settimana scorsa.
     */
    @Test
    @DisplayName("una corsa scritta dal coach sette giorni fa sta quel giorno, chiude la sua seduta e va nella settimana scorsa")
    void aRunFromTheCoachSevenDaysBack() {
        jdbc.update("UPDATE users SET weight_kg = 70, height_cm = 175, max_hr = 190, sex = 'female' WHERE id = ?", athlete);
        LocalDate today = clock.today(athlete);
        LocalDate day = today.minusDays(ManualActivityService.DAYS_BACK_FROM_THE_COACH);
        ZoneId zone = clock.zoneOf(athlete);
        UUID thatDays = aRunPlannedOn(day);

        ManualActivityService.Recorded recorded = manual.recordFromTheCoach(athlete, new ManualActivityForm(
                "RUNNING", "6", "0", null, "35", null, null, null, ManualActivityForm.ANOTHER_DAY, day.toString()));

        assertThat(recorded.isSaved()).isTrue();
        assertThat(recorded.lastWeek()).as("sette giorni fa è sempre la settimana prima").isTrue();
        var row = jdbc.queryForMap("SELECT start_time, calories, training_load FROM activities WHERE user_id = ?", athlete);
        var start = ((java.sql.Timestamp) row.get("start_time")).toInstant().atZone(zone);
        assertThat(start.toLocalDate()).isEqualTo(day);
        assertThat(start.toLocalTime()).isEqualTo(LocalTime.NOON);
        assertThat(row.get("calories")).as("le calorie, come per oggi").isNotNull();
        assertThat(row.get("training_load")).as("il carico, che la condizione legge per giorno").isNotNull();
        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, thatDays))
                .isEqualTo("DONE");
        assertThat(recorded.ticked().day()).isEqualTo(day);

        assertThat(manual.recordFromTheCoach(athlete, new ManualActivityForm("RUNNING", "6", "0", null, "35", null, null,
                null, ManualActivityForm.ANOTHER_DAY, day.minusDays(1).toString())).errorKey())
                .as("l'ottavo giorno no").isEqualTo("manual.error.day");
    }
}
