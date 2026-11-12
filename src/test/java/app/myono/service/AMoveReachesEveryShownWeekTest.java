package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;

/**
 * S-062: una seduta si sposta su ogni settimana che l'agenda fa sfogliare, non solo fino a fine mese.
 *
 * <p>Il 23/09, su {@code /planned?settimana=3}, trascinare una seduta e salvare rispondeva «Puoi
 * spostare una seduta solo nei sette giorni mostrati» - su un giorno che era fra quelli mostrati. Il
 * limite era la domenica dopo la fine del mese corrente, rimasto da quando l'agenda non si sfogliava;
 * da {@code 812f7ba} si sfoglia fino a un anno avanti. A fine mese il rifiuto arrivava già dalla
 * settimana dopo.
 */
class AMoveReachesEveryShownWeekTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Mercoledì 23 settembre: la fine del mese è una settimana avanti. */
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final PlannedSessionService planned = new PlannedSessionService(sessions,
            mock(ActivityRepository.class), mock(TrainingPlanService.class), clock,
            mock(DashboardService.class), mock(MemoryService.class));

    private PlannedSession aRun() {
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, TODAY.plusDays(1), null, null, null, null, null);
        when(sessions.findByIdAndUserId(run.getId(), ATHLETE)).thenReturn(Optional.of(run));
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        return run;
    }

    @Test
    @DisplayName("tre settimane avanti, dopo la fine del mese: si sposta")
    void threeWeeksAheadMoves() {
        PlannedSession run = aRun();
        LocalDate thursdayInThreeWeeks = TODAY.plusWeeks(3).plusDays(1);

        assertThat(planned.moveTo(ATHLETE, run.getId(), thursdayInThreeWeeks)).isNull();
        assertThat(run.getPlannedOn()).isEqualTo(thursdayInThreeWeeks);
    }

    @Test
    @DisplayName("ieri e oltre l'anno dell'agenda: rifiutato, con un messaggio che dice il limite vero")
    void theEdgesStillRefuse() {
        PlannedSession run = aRun();
        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY.minusDays(1)))
                .isEqualTo("planned.error.dayOutOfRange");
        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY.plusWeeks(60)))
                .isEqualTo("planned.error.dayOutOfRange");
    }

    @Test
    @DisplayName("l'agenda sposta a mano, il coach no: «Applica» chiede solo delle prime (V185)")
    void theAgendaMovesByHand() {
        PlannedSession run = aRun();
        planned.moveAll(ATHLETE, java.util.Map.of(run.getId(), TODAY.plusDays(2)));
        assertThat(run.isMovedByHand()).as("trascinata, o «Sposta»").isTrue();

        assertThat(planned.moveTo(ATHLETE, run.getId(), TODAY.plusDays(3))).isNull();
        assertThat(run.isMovedByHand()).as("il coach la sposta per lui: il giorno non è delle sue mani").isFalse();
    }
}
