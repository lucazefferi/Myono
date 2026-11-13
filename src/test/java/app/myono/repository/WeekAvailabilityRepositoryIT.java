package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.service.WeekAvailabilityService;

/**
 * I giorni di una settimana su PostgreSQL (V227, 13/11): un tocco di «Riorganizza la settimana» vale per la sua settimana sola,
 * i giorni «no» dei piani in corso valgono per tutte, e un atleta non vede quelli di un altro. Fino al 13/11 qui si provava la
 * settimana tipo di «Stile di vita e orari», con le ore, copiata in avanti: non c'è più.
 */
@SpringBootTest
@RequiresDocker
class WeekAvailabilityRepositoryIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WeekAvailabilityRepository repository;
    @Autowired private WeekAvailabilityService service;

    private void aPlan(UUID athlete, String status, String daysOff, LocalDate from, LocalDate to) {
        jdbc.update("INSERT INTO macro_cycles (id, user_id, race_on, started_on, status, unavailable_days)"
                + " VALUES (?, ?, ?, ?, ?, ?)", UUID.randomUUID(), athlete, Date.valueOf(to), Date.valueOf(from), status,
                daysOff);
    }

    @Test
    @DisplayName("un tocco vale per la sua settimana sola, torna a «decidono i piani» con null, e un altro atleta non lo vede")
    void aTapIsForItsWeekOnly() {
        UUID athlete = ItUsers.insert(jdbc, "giorni-tocco");
        UUID other = ItUsers.insert(jdbc, "giorni-altro");
        repository.setDay(athlete, MONDAY, DayOfWeek.WEDNESDAY, false);
        repository.setDay(athlete, MONDAY, DayOfWeek.SUNDAY, true);

        assertThat(repository.read(athlete, MONDAY)).get().extracting(WeekAvailabilityRepository.Stored::touched)
                .isEqualTo(Map.of(DayOfWeek.WEDNESDAY, false, DayOfWeek.SUNDAY, true));
        assertThat(repository.read(athlete, MONDAY.plusWeeks(1))).as("la settimana dopo non lo eredita").isEmpty();
        assertThat(repository.read(other, MONDAY)).isEmpty();

        repository.setDay(athlete, MONDAY, DayOfWeek.WEDNESDAY, null);
        assertThat(repository.read(athlete, MONDAY).orElseThrow().touched()).containsOnlyKeys(DayOfWeek.SUNDAY);
    }

    @Test
    @DisplayName("«Applica» sistema la settimana; un tocco dopo la riapre")
    void applyConfirmsAndATapReopens() {
        UUID athlete = ItUsers.insert(jdbc, "giorni-conferma");
        repository.confirm(athlete, MONDAY);
        assertThat(repository.read(athlete, MONDAY).orElseThrow().confirmed()).isTrue();

        repository.setDay(athlete, MONDAY, DayOfWeek.FRIDAY, false);
        assertThat(repository.read(athlete, MONDAY).orElseThrow().confirmed()).isFalse();
    }

    @Test
    @DisplayName("i giorni «no» dei piani in corso in quella settimana, non di quelli chiusi, finiti prima o che partono dopo")
    void thePlansDaysOff() {
        UUID athlete = ItUsers.insert(jdbc, "giorni-piani");
        aPlan(athlete, "ACTIVE", "SATURDAY,SUNDAY", MONDAY.minusWeeks(2), MONDAY.plusWeeks(4));
        aPlan(athlete, "ACTIVE", "WEDNESDAY", MONDAY.plusDays(3), MONDAY.plusWeeks(6));
        aPlan(athlete, "ABANDONED", "MONDAY", MONDAY.minusWeeks(2), MONDAY.plusWeeks(4));
        aPlan(athlete, "ACTIVE", "TUESDAY", MONDAY.minusWeeks(6), MONDAY.minusDays(1));
        aPlan(athlete, "ACTIVE", "THURSDAY", MONDAY.plusWeeks(1), MONDAY.plusWeeks(6));
        aPlan(athlete, "ACTIVE", null, MONDAY.minusWeeks(2), MONDAY.plusWeeks(4));

        assertThat(repository.planDaysOff(athlete, MONDAY)).containsExactlyInAnyOrder("SATURDAY,SUNDAY", "WEDNESDAY");
        assertThat(repository.planDaysOff(ItUsers.insert(jdbc, "giorni-senza-piani"), MONDAY)).isEmpty();
    }

    @Test
    @DisplayName("la settimana: prima i tocchi, poi i giorni «no» dei piani")
    void touchesFirstThenThePlans() {
        UUID athlete = ItUsers.insert(jdbc, "giorni-settimana");
        aPlan(athlete, "ACTIVE", "SATURDAY,SUNDAY", MONDAY.minusWeeks(2), MONDAY.plusWeeks(4));
        repository.setDay(athlete, MONDAY, DayOfWeek.SUNDAY, true);
        repository.setDay(athlete, MONDAY, DayOfWeek.TUESDAY, false);

        assertThat(service.week(athlete, MONDAY).restDays()).containsExactlyInAnyOrder(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);
        assertThat(service.week(athlete, MONDAY.plusWeeks(1)).restDays())
                .containsExactlyInAnyOrder(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
    }

    @Test
    @DisplayName("una riga di prima, con le ore e senza trains, non conta; una riga nuova regge i vincoli di V180 e V201")
    void theRowsOfBeforeDoNotCount() {
        UUID athlete = ItUsers.insert(jdbc, "giorni-prima");
        jdbc.update("INSERT INTO athlete_weeks (user_id, week_start) VALUES (?, ?)", athlete, Date.valueOf(MONDAY));
        jdbc.update("INSERT INTO athlete_week_days (user_id, week_start, weekday, minutes, moments) VALUES (?, ?, 1, 120, 31)",
                athlete, Date.valueOf(MONDAY));
        jdbc.update("INSERT INTO athlete_week_days (user_id, week_start, weekday) VALUES (?, ?, 2)", athlete,
                Date.valueOf(MONDAY));

        assertThat(repository.read(athlete, MONDAY).orElseThrow().touched()).isEmpty();

        repository.setDay(athlete, MONDAY, DayOfWeek.WEDNESDAY, true);
        repository.setDay(athlete, MONDAY, DayOfWeek.MONDAY, false);
        assertThat(repository.read(athlete, MONDAY).orElseThrow().touched())
                .isEqualTo(Map.of(DayOfWeek.WEDNESDAY, true, DayOfWeek.MONDAY, false));
    }
}
