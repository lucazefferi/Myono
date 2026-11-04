package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.AvailableWeek;
import app.hybrx.dto.DayAvailability;
import app.hybrx.model.SportType;
import app.hybrx.service.WeekAvailabilityService;

/**
 * I sette giorni di «Stile di vita e orari» (V180) su PostgreSQL: la settimana in vigore è l'ultima scritta fino a quel
 * lunedì, un atleta non vede quelle di un altro, e il database rifiuta quello che il server non manderebbe mai.
 */
@SpringBootTest
@RequiresDocker
class WeekAvailabilityRepositoryIT extends DatabaseIntegrationTestBase {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WeekAvailabilityRepository repository;
    @Autowired private WeekAvailabilityService service;

    private static List<DayAvailability> eveningsAndRest() {
        return java.util.Arrays.stream(DayOfWeek.values())
                .map(day -> day == DayOfWeek.SUNDAY ? DayAvailability.rest(day)
                        : new DayAvailability(day, 90,
                                day == DayOfWeek.TUESDAY ? SportType.STRENGTH : null))
                .toList();
    }

    /** V201 (04/11): un riposo toccato nel foglio «Riorganizza» ricorda le ore, e il database non le accetta su un giorno con le ore. */
    @Test
    @DisplayName("un giorno di riposo ricorda le ore che aveva, e solo un giorno di riposo")
    void aRestDayKeepsItsHours() {
        UUID athlete = ItUsers.insert(jdbc, "settimana-ricorda");
        List<DayAvailability> week = java.util.Arrays.stream(DayOfWeek.values())
                .map(day -> day == DayOfWeek.MONDAY ? new DayAvailability(day, 120, null).touched(60)
                        : DayAvailability.rest(day))
                .toList();
        repository.save(athlete, MONDAY, week, false);

        DayAvailability monday = repository.inForce(athlete, MONDAY).orElseThrow().days().get(0);
        assertThat(monday.trains()).isFalse();
        assertThat(monday.kept()).isEqualTo(120);
        assertThat(monday.touched(60)).isEqualTo(new DayAvailability(DayOfWeek.MONDAY, 120, null));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "UPDATE athlete_week_days SET minutes = 60, moments = 31, kept_minutes = 120 WHERE user_id = ?", athlete))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("la settimana scritta vale per sé e per le settimane dopo, non per quelle prima; un altro atleta non la vede")
    void theWeekInForceIsTheLastWritten() {
        UUID athlete = ItUsers.insert(jdbc, "settimana-vigore");
        UUID other = ItUsers.insert(jdbc, "settimana-altro");
        repository.save(athlete, MONDAY, eveningsAndRest(), false);

        var same = repository.inForce(athlete, MONDAY).orElseThrow();
        assertThat(same.monday()).isEqualTo(MONDAY);
        assertThat(same.days()).isEqualTo(eveningsAndRest());
        assertThat(repository.inForce(athlete, MONDAY.plusWeeks(3))).get()
                .extracting(WeekAvailabilityRepository.Stored::monday).isEqualTo(MONDAY);
        assertThat(repository.inForce(athlete, MONDAY.minusWeeks(1))).isEmpty();
        assertThat(repository.inForce(other, MONDAY)).isEmpty();
    }

    @Test
    @DisplayName("una settimana non confermata vale come copiata; confermarla la fa sua; cambiare un giorno toglie la conferma")
    void copiedOwnConfirmed() {
        UUID athlete = ItUsers.insert(jdbc, "settimana-stati");
        LocalDate today = LocalDate.now().with(DayOfWeek.MONDAY);
        repository.save(athlete, today, eveningsAndRest(), true);

        AvailableWeek next = service.week(athlete, today.plusWeeks(1));
        assertThat(next.state()).isEqualTo(AvailableWeek.State.COPIED);
        assertThat(next.copiedFromLastWeek()).isTrue();
        assertThat(next.days()).isEqualTo(eveningsAndRest());

        assertThat(service.confirm(athlete, today, today.plusWeeks(1))).get()
                .extracting(AvailableWeek::state).isEqualTo(AvailableWeek.State.CONFIRMED);
        service.saveDay(athlete, today, today.plusWeeks(1), DayAvailability.rest(DayOfWeek.MONDAY));
        AvailableWeek changed = service.week(athlete, today.plusWeeks(1));
        assertThat(changed.state()).isEqualTo(AvailableWeek.State.OWN);
        assertThat(changed.day(DayOfWeek.MONDAY).trains()).isFalse();
        assertThat(service.week(athlete, today).day(DayOfWeek.MONDAY).trains())
                .as("la settimana prima resta com'era").isTrue();
    }

    @Test
    @DisplayName("il database rifiuta minuti fuori scala, un giorno con i minuti senza momenti, un riposo con la disciplina")
    void theDatabaseRefusesWhatTheServerNeverSends() {
        UUID athlete = ItUsers.insert(jdbc, "settimana-rifiuti");
        jdbc.update("INSERT INTO athlete_weeks (user_id, week_start) VALUES (?, ?)", athlete, java.sql.Date.valueOf(MONDAY));
        String day = "INSERT INTO athlete_week_days (user_id, week_start, weekday, minutes, moments, sport) VALUES (?, ?, 1, ?, ?, ?)";
        assertThatThrownBy(() -> jdbc.update(day, athlete, java.sql.Date.valueOf(MONDAY), 45, 1, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(day, athlete, java.sql.Date.valueOf(MONDAY), 95, 1, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(day, athlete, java.sql.Date.valueOf(MONDAY), 90, 0, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(day, athlete, java.sql.Date.valueOf(MONDAY), null, 0, "RUNNING"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO athlete_weeks (user_id, week_start) VALUES (?, ?)", athlete,
                java.sql.Date.valueOf(MONDAY.plusDays(1)))).isInstanceOf(DataIntegrityViolationException.class);
    }
}
