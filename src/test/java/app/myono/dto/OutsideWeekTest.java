package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.EventKind;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;

/**
 * «Le prossime settimane» (11/12): the sessions outside the grid, by week. A week to come has a rest row for every empty
 * day up to the end of the list's window, a week gone by shows only what was left behind; the first week to come and
 * the week of the session asked for arrive open; a race of the session's discipline gives its row the flag.
 */
class OutsideWeekTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 11);
    private static final LocalDate REACHES = TODAY.plusDays(31);

    private static PlannedSessionView session(LocalDate day, SportType sport, String km, Integer minutes, LocalTime at) {
        return new PlannedSessionView(UUID.randomUUID(), sport, day, at, km == null ? null : new BigDecimal(km),
                minutes == null ? null : minutes.shortValue(), null, null, null, PlannedStatus.PLANNED, null, null);
    }

    @Test
    @DisplayName("una settimana che viene: una riga per giorno, il riposo dove non c'è niente, i totali e la prima aperta")
    void aWeekToComeHasItsSevenDays() {
        PlannedSessionView run = session(LocalDate.of(2026, 12, 15), SportType.RUNNING, "11.5", 65, LocalTime.of(7, 0));
        PlannedSessionView gym = session(LocalDate.of(2026, 12, 17), SportType.STRENGTH, null, 55, null);
        PlannedSessionView later = session(LocalDate.of(2026, 12, 22), SportType.RUNNING, "10", 50, null);

        List<OutsideWeek> weeks = OutsideWeek.group(List.of(later, gym, run), TODAY, REACHES, List.of(), null);

        assertThat(weeks).hasSize(2);
        OutsideWeek next = weeks.get(0);
        assertThat(next.monday()).isEqualTo(LocalDate.of(2026, 12, 14));
        assertThat(next.offset()).isEqualTo(1);
        assertThat(next.kickerKey()).isEqualTo("planned.weeks.next");
        assertThat(next.rows()).hasSize(7);
        assertThat(next.rows().stream().filter(OutsideWeek.Row::isRest).count()).isEqualTo(5);
        assertThat(next.sessions()).containsExactly(run, gym);
        assertThat(next.timeLabel()).isEqualTo("2h 00m");
        assertThat(next.kmLabel(Locale.ITALIAN)).isEqualTo("11,5");
        assertThat(next.rangeLabel(Locale.ITALIAN)).isEqualTo("14 – 20 dicembre");
        assertThat(next.open()).as("la prima settimana che viene arriva aperta").isTrue();
        assertThat(weeks.get(1).open()).isFalse();
        assertThat(weeks.get(1).kickerKey()).isEqualTo("planned.weeks.ahead");
        assertThat(weeks.get(1).distance()).isEqualTo(2);
    }

    @Test
    @DisplayName("una settimana passata mostra solo quello che è rimasto indietro, e il riposo si ferma alla fine della finestra")
    void theEdgesOfTheWindow() {
        PlannedSessionView missed = session(LocalDate.of(2026, 12, 2), SportType.RUNNING, "8", null, null);
        PlannedSessionView last = session(REACHES, SportType.RUNNING, "8", null, null);

        List<OutsideWeek> weeks = OutsideWeek.group(List.of(missed, last), TODAY, REACHES, List.of(), null);

        assertThat(weeks.get(0).offset()).isEqualTo(-1);
        assertThat(weeks.get(0).kickerKey()).isEqualTo("planned.weeks.last");
        assertThat(weeks.get(0).rows()).as("nessun giorno di riposo inventato in una settimana passata").hasSize(1);
        OutsideWeek end = weeks.get(1);
        assertThat(end.rows()).allMatch(row -> !row.day().isAfter(REACHES))
                .as("un giorno dopo la finestra non si sa se è riposo").hasSizeLessThan(7);
    }

    @Test
    @DisplayName("la gara della sua disciplina mette la bandiera sulla riga; la settimana della seduta chiesta arriva aperta")
    void aRaceMarksItsRowAndTheAskedWeekOpens() {
        PlannedSessionView race = session(LocalDate.of(2026, 12, 20), SportType.RUNNING, "10", 50, LocalTime.of(9, 30));
        PlannedSessionView asked = session(LocalDate.of(2026, 12, 29), SportType.STRENGTH, null, 60, null);
        AthleteEventView genova = new AthleteEventView(UUID.randomUUID(), race.plannedOn(), EventKind.RACE, "10 km di Genova",
                null, SportType.RUNNING, 9, null, null, null, false);

        List<OutsideWeek> weeks = OutsideWeek.group(List.of(race, asked), TODAY, REACHES, List.of(genova), asked.id());

        OutsideWeek.Row raced = weeks.get(0).rows().stream().filter(row -> race.equals(row.session())).findFirst().orElseThrow();
        assertThat(raced.sign()).isEqualTo("race");
        assertThat(raced.eventTitle()).isEqualTo("10 km di Genova");
        assertThat(weeks.get(1).open()).as("la settimana della seduta chiesta").isTrue();
        assertThat(OutsideWeek.clock(45)).isEqualTo("45m");
        assertThat(OutsideWeek.clock(65)).isEqualTo("1h 05m");
    }
}
