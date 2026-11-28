package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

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
        when(calls.momentsFor(any(), any())).thenThrow(down);
        when(calls.countWithPrefixFor(any(), any(), anyString())).thenThrow(down);
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), mock(IdGenerator.class),
                TestClocks.utc(),
                TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(100, 10, 5, 0), TestCaps.monthly(calls),
                10, 0, SLOTS, 0, 30);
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
      (L7); chi resta a prenotare per una scheda (dal 28/11 GymDesigner, uno solo) non legge niente dell'atleta fra
      il posto preso e il try che lo rilascia nel finally, quindi non c'era una forma da portare altrove.
    */
}
