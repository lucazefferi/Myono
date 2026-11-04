package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;

/**
 * Le sedute aperte di un atleta sono al più {@value PlannedSessionService#MOST_OPEN_SESSIONS}, anche quelle che aggiunge il
 * coach (04/11, DA-FARE §54). «Programma una seduta» si fermava al tetto ({@code schedule}), e «aggiungi una corsa sabato»
 * confermato in chat ({@code adopt}) no: il tetto è quello che tiene corta ogni lettura della settimana.
 */
class TheCoachAddsNoSessionPastTheCapTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
    private final PlannedSessionService planned = new PlannedSessionService(sessions, mock(ActivityRepository.class),
            mock(TrainingPlanService.class), clock(), mock(DashboardService.class),
            mock(MemoryService.class));

    /** Mercoledì 4 novembre, il giorno dell'atleta: la seduta di sabato non è ancora fatta. */
    private static AthleteClock clock() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 11, 4));
        when(clock.zoneOf(ATHLETE)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        return clock;
    }

    @Test
    @DisplayName("con il tetto pieno la seduta del coach non si scrive, e lo dice con la frase della pagina")
    void theCapHoldsForTheCoach() {
        when(sessions.countByUserIdAndStatus(ATHLETE, PlannedStatus.PLANNED))
                .thenReturn((long) PlannedSessionService.MOST_OPEN_SESSIONS);

        assertThat(planned.adopt(ATHLETE, SportType.RUNNING, LocalDate.of(2026, 11, 7), null, new BigDecimal("8"),
                null, null)).isEqualTo("planned.error.tooMany");
        verify(sessions, never()).save(any());
    }

    @Test
    @DisplayName("sotto il tetto si scrive")
    void belowTheCapItIsWritten() {
        when(sessions.countByUserIdAndStatus(ATHLETE, PlannedStatus.PLANNED))
                .thenReturn((long) PlannedSessionService.MOST_OPEN_SESSIONS - 1);

        assertThat(planned.adopt(ATHLETE, SportType.RUNNING, LocalDate.of(2026, 11, 7), null, new BigDecimal("8"),
                null, null)).isNull();
        verify(sessions).save(any());
    }
}
