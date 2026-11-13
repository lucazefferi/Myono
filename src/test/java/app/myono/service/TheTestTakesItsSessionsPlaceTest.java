package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteEventView;
import app.myono.dto.DayPlan;
import app.myono.dto.PlannedSessionView;
import app.myono.model.EventKind;
import app.myono.model.PlannedSession;
import app.myono.model.PlannedStatus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.repository.PlannedSessionRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * Il riquadro della Home del 13/11, sabato con il «Test dei 5 km»: <i>«Nel piano di domani compaiono sia il test dei 5 km sia il
 * lungo da 7 km»</i>, e Luca: <i>«Vorrei capire da dove prende anche il lungo domani che non risulta da nessuna altra parte»</i>.
 * Il lungo era una seduta del piano, quel sabato: la Home mostra la carta del test al posto delle sedute della sua disciplina
 * ({@code DayPlan#withoutTests}), e il modello le leggeva tutte e due. Ora la seduta si dice come il test, nella scheda di
 * oggi e domani e nelle righe della settimana, con la stessa regola della Home.
 */
class TheTestTakesItsSessionsPlaceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 13);
    private static final LocalDate SATURDAY = TODAY.plusDays(1);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static MarkedDates.Race test(SportType sport) {
        return new MarkedDates.Race(EventKind.TEST, sport, "Test dei 5 km", SATURDAY, false);
    }

    @Test
    @DisplayName("domani il lungo e il test della corsa: la seduta è il test, e il lungo non si dice; la palestra resta com'è")
    void theLongRunIsTheTest() {
        PlannedSessionRepository planned = mock(PlannedSessionRepository.class);
        SessionLoads loads = mock(SessionLoads.class);
        when(loads.ofPlans(eq(ATHLETE), anyCollection())).thenReturn(Map.of());
        ScheduledSessions scheduled = new ScheduledSessions(planned, mock(TrainingPlanService.class), loads,
                mock(ExerciseTrends.class), mock(WorkoutSessionRepository.class),
                mock(app.myono.repository.TrainingPlanRepository.class));
        PlannedSession longRun = new PlannedSession(ATHLETE);
        longRun.describe(SportType.RUNNING, SATURDAY, null, new BigDecimal("7"), null, null, "Lungo 7 km facile");
        longRun.classify(SessionKind.LONG_RUN);
        PlannedSession gym = new PlannedSession(ATHLETE);
        gym.describe(SportType.STRENGTH, SATURDAY, null, null, (short) 45, null, "Busto");
        gym.classify(SessionKind.STRENGTH);
        when(planned.between(ATHLETE, TODAY, SATURDAY)).thenReturn(List.of(longRun, gym));

        StringBuilder text = new StringBuilder();
        scheduled.appendTo(text, ATHLETE, TODAY, ROME, List.of(test(SportType.RUNNING)));

        assertThat(text.toString())
                .contains("(tomorrow) RUNNING: THIS SESSION IS THE TEST \"Test dei 5 km\"")
                .doesNotContain("long run, planned")
                .doesNotContain("Lungo 7 km")
                .contains("(tomorrow) STRENGTH strength, planned");
    }

    @Test
    @DisplayName("la regola del modello è quella della Home: la stessa seduta, per un test con e senza disciplina")
    void theSameRuleAsTheHome() {
        PlannedSessionView run = new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, SATURDAY, null,
                new BigDecimal("7"), null, null, null, "Lungo", PlannedStatus.PLANNED, null, null);
        PlannedSessionView gym = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH, SATURDAY, null, null,
                (short) 45, null, null, "Busto", PlannedStatus.PLANNED, null, null);
        DayPlan day = new DayPlan(SATURDAY, List.of(run, gym));
        for (SportType sport : new SportType[] {SportType.RUNNING, SportType.STRENGTH, null}) {
            AthleteEventView onThePage = new AthleteEventView(UUID.randomUUID(), SATURDAY, EventKind.TEST, "Test dei 5 km",
                    "Test", sport, 1, null, (short) 40, null, false);
            List<PlannedSessionView> shown = day.withoutTests(List.of(onThePage)).sessions();
            for (PlannedSessionView session : day.sessions()) {
                assertThat(MarkedDates.testOn(List.of(test(sport)), SATURDAY, session.sport()).isPresent())
                        .as("test di %s, seduta di %s", sport, session.sport())
                        .isEqualTo(!shown.contains(session));
            }
        }
        assertThat(MarkedDates.testOn(List.of(new MarkedDates.Race(EventKind.RACE, SportType.RUNNING, "Gara", SATURDAY,
                false)), SATURDAY, SportType.RUNNING)).as("una gara non è un test").isEmpty();
    }
}
