package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.myono.model.PlannedSession;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.PlannedSessionRepository;

/**
 * <b>A test goes back in the plan in the place of a hard session, and where it clashes with nothing</b> (26/12, on the 5 km
 * test: «Il test deve sempre proporre di metterlo al posto di una seduta dura, e deve dirlo, e deve essere messo in modo da non
 * andare in conflitto con le altre sedute (esempio: test di corsa vale come ripetute e mai messo dopo a gambe pesanti in
 * palestra)», and «per qualsiasi test di qualsiasi disciplina»). The clashes are the plans' own ({@link MixedWeeks#clashes}).
 */
class ATestGoesBackInPlaceOfAHardSessionTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 28);

    private static PlanWriter.Session session(LocalDate day, SportType sport, PlanWriter.Workout workout) {
        return new PlanWriter.Session(day, sport, workout.kind(), workout, null, null, List.of(), null, null);
    }

    @Test
    @DisplayName("corsa: mai il giorno dopo una palestra pesante per le gambe; dopo una palestra leggera sì")
    void aRunTestIsNeverAfterHeavyLegs() {
        List<PlanWriter.Session> afterLegs = List.of(session(MONDAY, SportType.STRENGTH, PlanWriter.Workout.GYM_LEGS),
                session(MONDAY.plusDays(1), SportType.RUNNING, PlanWriter.Workout.RUN_INTERVALS));
        assertThat(TestPlacement.clashes(afterLegs, 1, SportType.RUNNING)).isTrue();
        List<PlanWriter.Session> afterLight = List.of(session(MONDAY, SportType.STRENGTH, PlanWriter.Workout.GYM_LIGHT),
                session(MONDAY.plusDays(1), SportType.RUNNING, PlanWriter.Workout.RUN_INTERVALS));
        assertThat(TestPlacement.clashes(afterLight, 1, SportType.RUNNING)).isFalse();
    }

    @Test
    @DisplayName("ogni disciplina: il nuoto dopo il busto pesante, la forza dopo una corsa dura, e mai un'altra dura lo stesso giorno")
    void everyDisciplineHasItsClashes() {
        assertThat(TestPlacement.clashes(List.of(session(MONDAY, SportType.STRENGTH, PlanWriter.Workout.GYM_HEAVY_UPPER),
                session(MONDAY.plusDays(1), SportType.SWIMMING, PlanWriter.Workout.SWIM_PACE)), 1, SportType.SWIMMING))
                .as("un test di nuoto dopo il busto pesante").isTrue();
        assertThat(TestPlacement.clashes(List.of(session(MONDAY, SportType.RUNNING, PlanWriter.Workout.RUN_EASY),
                session(MONDAY.plusDays(1), SportType.SWIMMING, PlanWriter.Workout.SWIM_PACE)), 1, SportType.SWIMMING))
                .as("dopo un lento di corsa, il nuoto va").isFalse();
        assertThat(TestPlacement.clashes(List.of(session(MONDAY, SportType.RUNNING, PlanWriter.Workout.RUN_THRESHOLD),
                session(MONDAY.plusDays(1), SportType.STRENGTH, PlanWriter.Workout.GYM_HEAVY)), 1, SportType.STRENGTH))
                .as("il test di forza dopo una corsa dura: due dure di fila").isTrue();
        assertThat(TestPlacement.clashes(List.of(session(MONDAY.plusDays(1), SportType.STRENGTH, PlanWriter.Workout.GYM_HEAVY),
                session(MONDAY.plusDays(2), SportType.STRENGTH, PlanWriter.Workout.GYM_LIGHT)), 0, SportType.STRENGTH))
                .as("e il giorno dopo il test conta anche lui: dopo, una leggera va").isFalse();
        assertThat(TestPlacement.clashes(List.of(session(MONDAY, SportType.RUNNING, PlanWriter.Workout.RUN_INTERVALS),
                session(MONDAY, SportType.STRENGTH, PlanWriter.Workout.GYM_HEAVY)), 0, SportType.RUNNING))
                .as("un'altra dura lo stesso giorno").isTrue();
    }

    @Test
    @DisplayName("sceglie la prima seduta dura della sua disciplina e del suo piano senza conflitti, mai una facile")
    void theFirstHardSessionWithoutAClash() {
        UUID athlete = UUID.randomUUID();
        UUID plan = UUID.randomUUID();
        PlannedSession legs = planned(athlete, plan, MONDAY, SportType.STRENGTH, SessionKind.STRENGTH);
        PlannedSession intervalsAfterLegs = planned(athlete, plan, MONDAY.plusDays(1), SportType.RUNNING, SessionKind.QUALITY);
        PlannedSession easy = planned(athlete, plan, MONDAY.plusDays(3), SportType.RUNNING, SessionKind.EASY_RUN);
        PlannedSession intervals = planned(athlete, plan, MONDAY.plusDays(4), SportType.RUNNING, SessionKind.QUALITY);
        List<PlannedSession> around = List.of(legs, intervalsAfterLegs, easy, intervals);
        PlannedSessionRepository sessions = Mockito.mock(PlannedSessionRepository.class);
        Mockito.when(sessions.between(Mockito.eq(athlete), Mockito.any(), Mockito.any())).thenReturn(around);
        PlanCalendar calendar = Mockito.mock(PlanCalendar.class);
        Mockito.when(calendar.sessionsOf(athlete, around)).thenReturn(List.of(
                session(MONDAY, SportType.STRENGTH, PlanWriter.Workout.GYM_LEGS),
                session(MONDAY.plusDays(1), SportType.RUNNING, PlanWriter.Workout.RUN_INTERVALS),
                session(MONDAY.plusDays(3), SportType.RUNNING, PlanWriter.Workout.RUN_EASY),
                session(MONDAY.plusDays(4), SportType.RUNNING, PlanWriter.Workout.RUN_INTERVALS)));

        TestPlacement.Placement chosen = new TestPlacement(sessions, calendar)
                .placeFor(athlete, SportType.RUNNING, List.of(plan), MONDAY).orElseThrow();

        assertThat(chosen.sessionId()).as("non le ripetute dopo le gambe, non il lento").isEqualTo(intervals.getId());
        assertThat(chosen.day()).isEqualTo(MONDAY.plusDays(4));
        assertThat(chosen.kind()).isEqualTo(SessionKind.QUALITY);
        assertThat(new TestPlacement(sessions, calendar).placeFor(athlete, SportType.RUNNING, List.of(UUID.randomUUID()),
                MONDAY)).as("le sedute di un altro piano non si toccano").isEmpty();
    }

    private static PlannedSession planned(UUID athlete, UUID plan, LocalDate day, SportType sport, SessionKind kind) {
        PlannedSession one = new PlannedSession(athlete);
        one.describe(sport, day, null, null, null, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(one, "sessionKind", kind);
        org.springframework.test.util.ReflectionTestUtils.setField(one, "id", UUID.randomUUID());
        org.springframework.test.util.ReflectionTestUtils.setField(one, "macroCycleId", plan);
        return one;
    }
}
