package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * Le schede della creazione guidata messe in calendario («Mettile in calendario») non vanno sopra un'altra seduta (30/10).
 * Luca, con corsa e palestra negli stessi giorni: *«non voglio più allenamenti nello stesso giorno»*. Fino a qui la scheda
 * saltava solo un giorno che aveva già una palestra, e finiva sopra la corsa di un piano.
 */
class AGymCardDoesNotLandOnARunTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Lunedì 9 novembre. */
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final PlannedSessionService planned = new PlannedSessionService(sessions, mock(ActivityRepository.class),
            mock(TrainingPlanService.class), mock(AthleteClock.class), mock(DashboardService.class),
            mock(MemoryService.class));

    @Test
    @DisplayName("martedì c'è la corsa del piano: la scheda del martedì salta quel giorno, quella del sabato no")
    void theRunKeepsItsDay() {
        PlannedSession run = new PlannedSession(ATHLETE);
        run.describe(SportType.RUNNING, MONDAY.plusDays(1), null, new BigDecimal("8"), null, null, null);
        run.writtenBy(UUID.randomUUID());
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(run));
        UUID card = UUID.randomUUID();

        int written = planned.planGymCards(ATHLETE, Map.of(DayOfWeek.TUESDAY, card, DayOfWeek.SATURDAY, card), 60,
                MONDAY, 1);

        assertThat(written).isEqualTo(1);
        assertThat(saved()).extracting(PlannedSession::getPlannedOn).containsExactly(MONDAY.plusDays(5));
    }

    @SuppressWarnings("unchecked")
    private List<PlannedSession> saved() {
        ArgumentCaptor<Iterable<PlannedSession>> rows = ArgumentCaptor.forClass(Iterable.class);
        verify(sessions).saveAll(rows.capture());
        List<PlannedSession> all = new ArrayList<>();
        rows.getValue().forEach(all::add);
        return all;
    }
}
