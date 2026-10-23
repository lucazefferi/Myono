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
                mock(UserAccountRepository.class), "", 10, 100, 10, 5, 100, 10, 5, 0, SLOTS, 0, 30, 0);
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

    /*
      Qui c'era una seconda prova (giro 2, 24/09, S-049 riaperta): la proposta della settimana prendeva il
      posto e poi leggeva la data dell'atleta fuori dal try che lo rilascia. La proposta e' andata il 09/10
      (L7); le due che restano a prenotare per una scheda (GymPlanWriter, GymPlanFromCatalog) leggono la data
      dentro al try, con il rilascio nel finally, quindi non c'era una forma da portare altrove.
    */
}
