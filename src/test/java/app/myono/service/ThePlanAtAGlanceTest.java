package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.PlanGlance;
import app.myono.dto.SessionTint;
import app.myono.model.CycleStatus;
import app.myono.model.MacroCycle;
import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.ProgrammeFeedbackRepository;

/**
 * «Piano in corso» under the calendar (19/12, the mock approved with «Sì, adesso»): the plan's week of today, a column per week
 * as tall as its planned minutes, what this week holds, and the colour of each kind of session.
 */
class ThePlanAtAGlanceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** A Saturday, in the plan's second week. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 19);

    private final MacroCycleRepository cycles = mock(MacroCycleRepository.class);
    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);

    private ProgrammeService service() {
        when(clock.now(ATHLETE)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), TODAY, LocalTime.of(9, 0)));
        return new ProgrammeService(new MacroCycleService(cycles, clock, true), cycles,
                mock(ProgrammeFeedbackRepository.class), sessions, mock(PlannedSessionService.class), clock);
    }

    private static PlannedSession session(UUID cycle, SportType sport, LocalDate day, int minutes, Integer km) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, km == null ? null : BigDecimal.valueOf(km), (short) minutes, null, null);
        session.writtenBy(cycle);
        return session;
    }

    @Test
    @DisplayName("la settimana di oggi su quante, una colonna per settimana alta quanto i suoi km, e cosa c'è questa settimana")
    void itReadsThePlanAtAGlance() {
        MacroCycle plan = new MacroCycle(ATHLETE, null, LocalDate.of(2026, 12, 7), LocalDate.of(2027, 1, 3));
        when(cycles.findByUserIdAndStatusOrderByRaceOnAsc(ATHLETE, CycleStatus.ACTIVE)).thenReturn(List.of(plan));
        List<PlannedSession> rows = new ArrayList<>();
        for (int week = 0; week < 4; week++) {
            LocalDate monday = LocalDate.of(2026, 12, 7).plusWeeks(week);
            rows.add(session(plan.getId(), SportType.STRENGTH, monday, 60, null));
            rows.add(session(plan.getId(), SportType.RUNNING, monday.plusDays(1), 45, 8));
            rows.add(session(plan.getId(), SportType.STRENGTH, monday.plusDays(2), 60, null));
            rows.add(session(plan.getId(), SportType.STRENGTH, monday.plusDays(4), 60, null));
            rows.add(session(plan.getId(), SportType.RUNNING, monday.plusDays(6), week == 3 ? 40 : 80,
                    new int[] {12, 14, 16, 6}[week]));
        }
        when(sessions.findByUserIdAndMacroCycleId(ATHLETE, plan.getId())).thenReturn(rows);

        PlanGlance glance = service().glance(ATHLETE).orElseThrow();

        assertThat(glance.week()).isEqualTo(2);
        assertThat(glance.weeks()).isEqualTo(4);
        assertThat(glance.daysLeft()).isEqualTo(15);
        assertThat(glance.bars()).extracting(PlanGlance.Bar::height).containsExactly(83, 91, 100, 58);
        assertThat(glance.bars()).extracting(PlanGlance.Bar::done).containsExactly(true, false, false, false);
        assertThat(glance.bars()).extracting(PlanGlance.Bar::now).containsExactly(false, true, false, false);
        assertThat(glance.gyms()).isEqualTo(3);
        assertThat(glance.runs()).isEqualTo(2);
        assertThat(glance.km()).isEqualTo(22);
        // The columns are the kilometres, the progression of the plan (19/12): 20, 22, 24, 14 of the biggest, 24.
    }

    @Test
    @DisplayName("un piano senza km cresce con i minuti")
    void aPlanWithoutKilometresGrowsInMinutes() {
        MacroCycle plan = new MacroCycle(ATHLETE, null, LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 27));
        when(cycles.findByUserIdAndStatusOrderByRaceOnAsc(ATHLETE, CycleStatus.ACTIVE)).thenReturn(List.of(plan));
        when(sessions.findByUserIdAndMacroCycleId(ATHLETE, plan.getId())).thenReturn(List.of(
                session(plan.getId(), SportType.STRENGTH, LocalDate.of(2026, 12, 7), 40, null),
                session(plan.getId(), SportType.STRENGTH, LocalDate.of(2026, 12, 14), 60, null),
                session(plan.getId(), SportType.STRENGTH, LocalDate.of(2026, 12, 21), 80, null)));

        assertThat(service().glance(ATHLETE).orElseThrow().bars()).extracting(PlanGlance.Bar::height)
                .containsExactly(50, 75, 100);
    }

    @Test
    @DisplayName("senza un piano aperto non c'è la carta")
    void noPlanNoCard() {
        when(cycles.findByUserIdAndStatusOrderByRaceOnAsc(ATHLETE, CycleStatus.ACTIVE)).thenReturn(List.of());
        assertThat(service().glance(ATHLETE)).isEmpty();
    }

    @Test
    @DisplayName("il colore di una seduta dice cos'è: palestra, lenta, lungo, qualità, circuito, gara")
    void eachKindHasItsColour() {
        assertThat(SessionTint.of("strength", SessionKind.STRENGTH)).isEqualTo("gym");
        assertThat(SessionTint.of("running", SessionKind.EASY_RUN)).isEqualTo("easy");
        assertThat(SessionTint.of("running", null)).isEqualTo("easy");
        assertThat(SessionTint.of("trail", SessionKind.LONG_RUN)).isEqualTo("long");
        assertThat(SessionTint.of("running", SessionKind.QUALITY)).isEqualTo("hard");
        assertThat(SessionTint.of("hyrox", SessionKind.METCON)).isEqualTo("metcon");
        assertThat(SessionTint.of("running", SessionKind.RACE)).isEqualTo("race");
        assertThat(SessionTint.of("swimming", null)).isEqualTo("other");
    }
}
