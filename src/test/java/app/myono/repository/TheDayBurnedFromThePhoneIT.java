package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.HealthStepsUpload;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Le calorie del giorno dal telefono (V168, 20/10), sul database vero: le tre query nuove che un mock non esegue.
 *
 * <p>Il salvataggio che non cancella le calorie quando una lettura arriva senza (un'app di prima: {@code COALESCE}), la
 * lettura della giornata, e la colonna che dice se un allenamento è arrivato dal telefono - quello è già dentro alle
 * attive del giorno, e contato due volte gonfiava quello che il monitor dei pasti toglie.
 */
@SpringBootTest
@RequiresDocker
class TheDayBurnedFromThePhoneIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private HealthStepsRepository steps;
    @Autowired private ActivityQueryRepository activities;

    private final LocalDate today = LocalDate.of(2026, 10, 20);
    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        jdbc.update("DELETE FROM users");
        athlete = app.myono.ItUsers.insert(jdbc, "calorie");
    }

    @Test
    @DisplayName("la giornata si legge, e una lettura senza calorie non cancella quelle di prima")
    void aReadWithoutCaloriesKeepsThem() {
        Instant first = Instant.parse("2026-10-20T10:00:00Z");
        steps.save(athlete, "HEALTHKIT", "Europe/Rome", first,
                List.of(new HealthStepsUpload.Day(today, 6000, 420, 1350)));

        assertThat(steps.energyOf(athlete, today)).contains(new HealthStepsRepository.DayEnergy(420, 1350));
        assertThat(steps.sendsEnergySince(athlete, today.minusDays(7))).isTrue();

        steps.save(athlete, "HEALTHKIT", "Europe/Rome", first.plusSeconds(3600),
                List.of(new HealthStepsUpload.Day(today, 7000)));

        assertThat(jdbc.queryForObject("SELECT steps FROM health_daily_steps WHERE user_id = ?", Integer.class, athlete))
                .isEqualTo(7000);
        assertThat(steps.energyOf(athlete, today)).contains(new HealthStepsRepository.DayEnergy(420, 1350));

        steps.save(athlete, "HEALTHKIT", "Europe/Rome", first.plusSeconds(7200),
                List.of(new HealthStepsUpload.Day(today, 8000, 610, null)));

        assertThat(steps.energyOf(athlete, today)).as("le attive nuove, il riposo di prima")
                .contains(new HealthStepsRepository.DayEnergy(610, 1350));
    }

    @Test
    @DisplayName("un giorno di riposo porta il riposo senza le attive (14/12)")
    void aRestDayCarriesTheBasalAlone() {
        steps.save(athlete, "HEALTHKIT", "Europe/Rome", Instant.parse("2026-10-20T11:30:00Z"),
                List.of(new HealthStepsUpload.Day(today, 3100, null, 947)));

        assertThat(steps.energyOf(athlete, today)).isEmpty();
        assertThat(steps.basalOf(athlete, today)).contains(947);
        assertThat(steps.basalOf(athlete, today.minusDays(1))).isEmpty();
    }

    @Test
    @DisplayName("i passi di un giorno sono la lettura più recente di quel giorno, mai una somma fra due telefoni")
    void theStepsOfOneDay() {
        steps.save(athlete, "HEALTHKIT", "Europe/Rome", Instant.parse("2026-10-21T07:00:00Z"),
                List.of(new HealthStepsUpload.Day(today, 1200)));
        steps.save(athlete, "HEALTH_CONNECT", "Europe/Rome", Instant.parse("2026-10-21T08:00:00Z"),
                List.of(new HealthStepsUpload.Day(today, 900), new HealthStepsUpload.Day(today.minusDays(1), 7000)));

        assertThat(steps.ofDay(athlete, today)).map(app.myono.dto.HealthStepsView::steps).contains(900);
        assertThat(steps.ofDay(athlete, today.minusDays(1))).map(app.myono.dto.HealthStepsView::steps).contains(7000);
        assertThat(steps.ofDay(athlete, today.plusDays(1))).isEmpty();
    }

    @Test
    @DisplayName("senza calorie il giorno non c'è, e il telefono non risulta mandarle")
    void stepsAloneAreNoDay() {
        steps.save(athlete, "HEALTH_CONNECT", "Europe/Rome", Instant.now(),
                List.of(new HealthStepsUpload.Day(today, 6000)));

        assertThat(steps.energyOf(athlete, today)).isEmpty();
        assertThat(steps.sendsEnergySince(athlete, today.minusDays(7))).isFalse();
    }

    @Test
    @DisplayName("un allenamento arrivato dal telefono, per origine o per fonte unita, si riconosce")
    void aWorkoutFromThePhoneIsKnown() {
        workout("HEALTHKIT");
        UUID merged = workout("FIT_UPLOAD");
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, start_time, sport_type, data_quality)
                VALUES (?, ?, ?, 'HEALTH_CONNECT', now(), 'RUNNING', 50)
                """, UUID.randomUUID(), athlete, merged);
        workout("MANUAL");

        var rows = activities.energyBetween(athlete, Instant.now().minusSeconds(86_400), Instant.now().plusSeconds(60));

        assertThat(rows).hasSize(3);
        assertThat(rows.stream().filter(ActivityQueryRepository.TrainedEnergy::fromPhone).count()).isEqualTo(2);
    }

    /**
     * Davide, 27/11: la palestra fatta con «Esegui» resta della fonte di Myono anche quando le si unisce l'allenamento del
     * Garmin arrivato da Salute, che le porta le sue calorie. Letta come stimata non contava più nelle attive del giorno.
     */
    @Test
    @DisplayName("una seduta di Myono a cui un dispositivo ha portato le calorie è misurata; senza le calorie no")
    void aSessionJoinedByADeviceWithCaloriesIsMeasured() {
        UUID joined = workout("IN_APP");
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, start_time, sport_type, data_quality, calories)
                VALUES (?, ?, ?, 'HEALTHKIT', now(), 'STRENGTH', 50, 415)
                """, UUID.randomUUID(), athlete, joined);
        UUID withoutCalories = workout("IN_APP");
        jdbc.update("""
                INSERT INTO activity_sources (id, user_id, activity_id, provider, start_time, sport_type, data_quality)
                VALUES (?, ?, ?, 'HEALTHKIT', now(), 'STRENGTH', 50)
                """, UUID.randomUUID(), athlete, withoutCalories);
        workout("IN_APP");

        var rows = activities.energyBetween(athlete, Instant.now().minusSeconds(86_400), Instant.now().plusSeconds(60));

        assertThat(rows).hasSize(3);
        assertThat(rows.stream().filter(ActivityQueryRepository.TrainedEnergy::isMeasured).count())
                .as("solo quella con le calorie del dispositivo").isEqualTo(1);
        assertThat(rows.stream().filter(ActivityQueryRepository.TrainedEnergy::fromPhone).count()).isEqualTo(2);
    }

    private UUID workout(String source) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, calories)
                VALUES (?, ?, ?, ?, ?, 'RUNNING', 1800, 300)
                """, id, athlete, source, UUID.randomUUID().toString(), Timestamp.from(Instant.now().minusSeconds(600)));
        return id;
    }
}
