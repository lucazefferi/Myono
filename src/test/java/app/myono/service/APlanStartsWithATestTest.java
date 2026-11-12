package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.DisciplineMix;
import app.myono.dto.ProgrammeSetup;
import app.myono.model.PlanPurpose;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;

/**
 * Il primo allenamento di un piano è un test (05/11, Luca: <i>«il primo allenamento nei piani deve sempre essere un
 * test»</i>), anche quando i giorni rimasti della prima settimana sono già di un altro piano. Sul banco, una mezza creata
 * giovedì 05/11 con venerdì, sabato e domenica di un altro piano non aveva il test: cadeva su un giorno occupato, non trovava
 * posto e se ne andava, e il piano cominciava il lunedì con le ripetute.
 */
class APlanStartsWithATestTest {

    private static final LocalDate THURSDAY = LocalDate.of(2026, 11, 5);
    private static final LocalDate NEXT_MONDAY = LocalDate.of(2026, 11, 9);
    private static final Set<LocalDate> TAKEN = Set.of(THURSDAY, THURSDAY.plusDays(1), THURSDAY.plusDays(2),
            THURSDAY.plusDays(3));

    @Test
    @DisplayName("la mezza creata giovedì con il resto della settimana occupato: il test è la prima seduta della settimana dopo")
    void theRaceBlockCarriesItsTest() {
        RaceGoal goal = RaceGoal.HALF_MARATHON;
        LocalDate race = LocalDate.of(2026, 12, 18);
        var weeks = ProgrammeWriter.write(goal, Periodisation.of(goal, THURSDAY, race), race,
                new ProgrammeSetup((short) 4, new BigDecimal("30"), 330, BigDecimal.ONE, Set.of()));

        PlanCalendar.StartTest start = PlanCalendar.StartTest.of(goal, weeks, THURSDAY, new BigDecimal("30"), Map.of(),
                TAKEN);

        assertThat(start.testOn()).as("il test c'è, e non su un giorno occupato").isNotNull().isAfterOrEqualTo(NEXT_MONDAY);
        LocalDate firstFree = weeks.stream().flatMap(week -> week.days().stream())
                .filter(day -> !day.isRest() && day.kind() != app.myono.model.SessionKind.RACE
                        && !day.day().isBefore(THURSDAY) && !TAKEN.contains(day.day()))
                .map(app.myono.dto.PlannedDay::day).min(Comparator.naturalOrder()).orElseThrow();
        assertThat(start.testOn()).as("la prima seduta che il piano scrive davvero").isEqualTo(firstFree);
    }

    @Test
    @DisplayName("corsa e palestra create giovedì con il resto della settimana occupato: i due test aprono la settimana dopo")
    void theMixedPlanCarriesItsTests() {
        PlanWriter.Spec spec = new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, THURSDAY, THURSDAY,
                THURSDAY.plusWeeks(8), null, 4, EnumSet.noneOf(DayOfWeek.class), TAKEN, new BigDecimal("30"), 330, false);

        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec, DisciplineMix.read("RUNNING:2,STRENGTH:2"));

        List<PlanWriter.Session> all = weeks.stream().flatMap(week -> week.sessions().stream())
                .map(MixedWeeks.Placed::session).sorted(Comparator.comparing(PlanWriter.Session::day)).toList();
        for (SportType sport : List.of(SportType.RUNNING, SportType.STRENGTH)) {
            PlanWriter.Session first = all.stream().filter(one -> one.sport() == sport).findFirst().orElseThrow();
            assertThat(PlanTests.Test.is(first.workout())).as(sport + ": la prima seduta, " + first.workout() + " il "
                    + first.day()).isTrue();
        }
        assertThat(all.get(0).day()).as("niente sui giorni occupati").isAfterOrEqualTo(NEXT_MONDAY);
    }
}
