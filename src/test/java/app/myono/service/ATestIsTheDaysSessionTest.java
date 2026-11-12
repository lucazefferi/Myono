package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.service.WeekRearranger.Broken;

/**
 * Un test vale come la seduta del suo giorno (05/11, Luca: «non esiste che nel calendario lui mi metta allo stesso giorno un
 * allenamento e un test. Il test vale come allenamento e in più si riportano i risultati. Quindi non può assolutamente stare
 * assieme a una seduta dura»). Il riorganizzatore non porta niente sul giorno di un test, e toglie da lì una seduta di
 * un'altra disciplina; la seduta del test resta, e va con il test quando il test si sposta.
 */
class ATestIsTheDaysSessionTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);
    private static final LocalDate WEDNESDAY = MONDAY.plusDays(2);
    private static final LocalDate SUNDAY = MONDAY.plusDays(6);

    private static WeekRearranger.Session session(SportType sport, SessionKind kind, LocalDate day) {
        return new WeekRearranger.Session(UUID.randomUUID(), sport, kind, day, new BigDecimal("8"), true, false, null, false);
    }

    private static Map<LocalDate, SportType> runTestOn(LocalDate day) {
        Map<LocalDate, SportType> tests = new HashMap<>();
        tests.put(day, SportType.RUNNING);
        return tests;
    }

    /** Il giorno dove il riorganizzatore la mette: quello di prima se non cambia, null se salta. */
    private static LocalDate dayOf(WeekRearranger.Plan plan, WeekRearranger.Session session) {
        for (WeekRearranger.Change change : plan.changes()) {
            if (change.session().id().equals(session.id())) {
                return change.to();
            }
        }
        return session.day();
    }

    @Test
    @DisplayName("una seduta che non può stare nel suo giorno non va sul giorno del test, nemmeno con due sedute al giorno")
    void nothingArrivesOnATest() {
        WeekRearranger.Session gym = session(SportType.STRENGTH, SessionKind.STRENGTH, MONDAY.plusDays(1));
        List<WeekRearranger.Session> week = List.of(gym);
        // Libero solo il mercoledì del test: la palestra di martedì non ci va, salta.
        Set<LocalDate> cannot = Set.of(MONDAY, MONDAY.plusDays(1), MONDAY.plusDays(3), MONDAY.plusDays(4),
                MONDAY.plusDays(5), SUNDAY);
        WeekRearranger.Ask ask = new WeekRearranger.Ask(MONDAY, SUNDAY, cannot, Map.of(), Map.of(), Map.of())
                .withTests(runTestOn(WEDNESDAY)).withDoubles(true);
        WeekRearranger.Plan plan = WeekRearranger.rearrange(week, List.of(), WeekRearranger.Habits.none(), ask);
        assertThat(dayOf(plan, gym)).isNotEqualTo(WEDNESDAY);
    }

    @Test
    @DisplayName("le ripetute del piano scritte sul giorno di un test di nuoto se ne vanno; la corsa del test resta")
    void anotherDisciplineLeaves() {
        WeekRearranger.Session intervals = session(SportType.RUNNING, SessionKind.QUALITY, WEDNESDAY);
        WeekRearranger.Ask swimTest = new WeekRearranger.Ask(MONDAY, SUNDAY, Set.of(), Map.of(), Map.of(), Map.of())
                .withTests(Map.of(WEDNESDAY, SportType.SWIMMING));
        WeekRearranger.Plan plan = WeekRearranger.rearrange(List.of(intervals), List.of(), WeekRearranger.Habits.none(),
                swimTest);
        assertThat(dayOf(plan, intervals)).isNotEqualTo(WEDNESDAY);

        WeekRearranger.Ask runTest = new WeekRearranger.Ask(MONDAY, SUNDAY, Set.of(), Map.of(), Map.of(), Map.of())
                .withTests(runTestOn(WEDNESDAY));
        WeekRearranger.Plan stays = WeekRearranger.rearrange(List.of(intervals), List.of(), WeekRearranger.Habits.none(),
                runTest);
        assertThat(dayOf(stays, intervals)).as("è la seduta del test").isEqualTo(WEDNESDAY);
    }

    @Test
    @DisplayName("il test è un giorno duro per i vicini, e la palestra spostata a mano sul suo giorno lo dice")
    void aHardNeighbour() {
        WeekRearranger.Session longRun = session(SportType.RUNNING, SessionKind.LONG_RUN, MONDAY.plusDays(3));
        WeekRearranger.Ask quiet = new WeekRearranger.Ask(MONDAY, SUNDAY, Set.of(), Map.of(), Map.of(), Map.of())
                .withTests(runTestOn(WEDNESDAY));
        assertThat(WeekRearranger.breaks(longRun, MONDAY.plusDays(3), List.of(), WeekRearranger.Habits.none(), quiet))
                .containsExactly(Broken.HARD_BACK_TO_BACK);
        WeekRearranger.Session gym = session(SportType.STRENGTH, SessionKind.STRENGTH, WEDNESDAY);
        assertThat(WeekRearranger.breaks(gym, WEDNESDAY, List.of(), WeekRearranger.Habits.none(), quiet))
                .contains(Broken.TEST_DAY);
    }
}
