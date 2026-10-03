package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * S-049: un errore del database mentre si prenota una chiamata non si porta via un posto.
 *
 * <p>Ogni funzione del coach prende il posto di concorrenza e poi prenota; se la prenotazione lanciava
 * - il pool delle connessioni esaurito per un attimo, PostgreSQL che riparte - il ramo che rilascia
 * il posto non veniva mai eseguito. Dopo venti così, ogni funzione rispondeva «occupato» a tutti fino
 * al riavvio. Qui cinque posti e trenta prenotazioni con il registro giù, fatte come le fa ogni
 * chiamante: prendi, prenota, al rifiuto rilascia.
 */
class ADatabaseHiccupDoesNotLeakASlotTest {

    private static final int SLOTS = 5;

    @Test
    @DisplayName("il registro giù: la prenotazione rifiuta, il posto torna, e dopo si continua")
    void theSlotComesBack() {
        AiCallRepository calls = mock(AiCallRepository.class);
        DataAccessResourceFailureException down =
                new DataAccessResourceFailureException("Connection is not available, request timed out");
        when(calls.countCappedFor(any(), any())).thenThrow(down);
        when(calls.countWithPrefixFor(any(), any(), anyString())).thenThrow(down);
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), mock(IdGenerator.class),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(),
                mock(UserAccountRepository.class), "", 10, 100, 10, 5, 100, 10, 5, 0, SLOTS, 0, 30);
        UUID athlete = UUID.randomUUID();

        for (int i = 0; i < 30; i++) {
            assertThat(guard.tryAcquireCallSlot(athlete)).as("posto libero al giro %d", i).isTrue();
            AiBudgetGuard.Reservation reservation = switch (i % 4) {
                case 0 -> guard.reserve(athlete, "chat");
                case 1 -> guard.reservePhoto(athlete, AiBudgetGuard.PHOTO_PREFIX + "meal");
                case 2 -> guard.reserveNoteRead(athlete, "self-report");
                default -> guard.reserveAdvice(athlete, "advice");
            };
            assertThat(reservation.refused()).as("senza registro non si spende").isTrue();
            guard.releaseCallSlot(athlete);
        }
    }

    /**
     * <b>Giro 2 (24/09), perché S-049 si era riaperta.</b> La proposta della settimana prendeva il
     * posto, prenotava, e poi leggeva la data dell'atleta fuori dal {@code try} che rilascia il posto:
     * con la cache del fuso scaduta quella lettura va al database, e con il pool esaurito lancia. Cinque
     * proposte così e i cinque posti erano persi, con cinque righe nel registro per domande mai fatte.
     */
    @Test
    @DisplayName("la proposta della settimana legge la data prima di prendere il posto")
    void theWeekProposalReadsTheDateFirst() {
        AiCallRepository calls = mock(AiCallRepository.class);
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(),
                mock(UserAccountRepository.class), "", 100, 100, 10, 5, 100, 10, 5, 0, SLOTS, 0, 30);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(any(UUID.class))).thenThrow(
                new DataAccessResourceFailureException("Connection is not available, request timed out"));
        UserService users = mock(UserService.class);
        when(users.getDisciplines(any())).thenReturn(java.util.List.of(
                new app.hybrx.dto.AthleteDiscipline(app.hybrx.model.SportType.RUNNING, null, 3)));
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(java.util.Optional.of(
                mock(org.springframework.ai.chat.client.ChatClient.class)));
        PlanProposalService proposals = new PlanProposalService(null, null, null, coach, guard,
                new AiMetrics(new SimpleMeterRegistry()), null, clock, users, null, null, null,
                new com.fasterxml.jackson.databind.ObjectMapper(), null, new CoachTopicPolicy(), SecondChecks.off(),
                org.mockito.Mockito.mock(PlanBookService.class));
        UUID athlete = UUID.randomUUID();

        for (int i = 0; i < SLOTS + 1; i++) {
            try {
                proposals.propose(athlete, "ho corso ieri");
            } catch (RuntimeException expected) {
                // The database is down: the proposal fails, and that is all it may do.
            }
        }

        assertThat(guard.availableCallSlots()).as("nessun posto perso").isEqualTo(SLOTS);
        org.mockito.Mockito.verify(calls, org.mockito.Mockito.never()).save(any());
    }
}
