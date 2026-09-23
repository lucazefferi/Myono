package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * Scan S-047: salvare la settimana sposta al massimo cinquanta sedute, e oltre non sposta niente.
 *
 * <p>La mappa degli spostamenti arriva dalla richiesta, e ogni voce costa due query nella stessa
 * transazione: senza un tetto, l'unico limite era il numero di parametri che Tomcat accetta.
 */
class AWeekIsMovedWithinReasonTest {

    @Test
    @DisplayName("oltre il tetto non si legge niente e non si sposta niente")
    void pastTheCeilingNothingMoves() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        PlannedSessionService planned = new PlannedSessionService(sessions,
                mock(ActivityRepository.class), mock(TrainingPlanService.class),
                mock(AthleteClock.class), mock(DashboardService.class), mock(MemoryService.class));
        Map<UUID, LocalDate> tooMany = new HashMap<>();
        for (int i = 0; i <= PlannedSessionService.MOST_MOVES_AT_ONCE; i++) {
            tooMany.put(UUID.randomUUID(), LocalDate.of(2026, 9, 24));
        }

        PlannedSessionService.Rearranged result = planned.moveAll(UUID.randomUUID(), tooMany);

        assertThat(result.errorKey()).isEqualTo("planned.move.tooMany");
        assertThat(result.movedNothing()).isTrue();
        verify(sessions, never()).findByIdAndUserId(any(), any());
    }
}
