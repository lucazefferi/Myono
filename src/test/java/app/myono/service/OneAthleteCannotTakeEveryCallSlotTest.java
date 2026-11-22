package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * Un atleta solo non prende tutti i posti delle chiamate al modello.
 *
 * <p><b>Scan S-216.</b> {@code tryAcquireCallSlot()} non sapeva di chi fosse la chiamata: dieci
 * messaggi in chat insieme, più le letture delle note che partono con ognuno, prendevano i venti
 * posti del processo, e per qualche decina di secondi il coach era «occupato» per tutti gli altri.
 * Adesso il posto si prende a nome di un atleta, e un atleta ne tiene al massimo
 * {@link AiBudgetGuard#SLOTS_PER_ATHLETE}: abbastanza per la home che apre i suoi cinque riquadri a
 * un secondo e mezzo l'uno dall'altro, con la chat e la nota che parte con il messaggio.
 */
class OneAthleteCannotTakeEveryCallSlotTest {

    private final AiBudgetGuard guard = new AiBudgetGuard(Mockito.mock(AiCallRepository.class),
            new RateLimiter(), new IdGenerator(), TestClocks.utc(), TestPlans.of(Mockito.mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(Mockito.mock(AiCallRepository.class)),
                3, 50, 20, 0, 30);

    @Test
    @DisplayName("un atleta arriva al suo tetto, e gli altri trovano ancora posto")
    void oneAthleteStopsAtTheirShare() {
        UUID greedy = UUID.randomUUID();
        for (int i = 0; i < AiBudgetGuard.SLOTS_PER_ATHLETE; i++) {
            assertThat(guard.tryAcquireCallSlot(greedy)).as("posto %d", i + 1).isTrue();
        }
        assertThat(guard.tryAcquireCallSlot(greedy)).as("oltre il suo tetto").isFalse();

        UUID another = UUID.randomUUID();
        assertThat(guard.tryAcquireCallSlot(another)).as("un altro atleta").isTrue();
        assertThat(guard.availableCallSlots())
                .isEqualTo(20 - AiBudgetGuard.SLOTS_PER_ATHLETE - 1);
    }

    @Test
    @DisplayName("un posto restituito torna a lui, e chi non ne tiene più nessuno non resta in memoria")
    void aReturnedSlotIsHisAgain() {
        UUID athlete = UUID.randomUUID();
        for (int i = 0; i < AiBudgetGuard.SLOTS_PER_ATHLETE; i++) {
            guard.tryAcquireCallSlot(athlete);
        }
        guard.releaseCallSlot(athlete);
        assertThat(guard.tryAcquireCallSlot(athlete)).isTrue();

        for (int i = 0; i < AiBudgetGuard.SLOTS_PER_ATHLETE; i++) {
            guard.releaseCallSlot(athlete);
        }
        assertThat(guard.availableCallSlots()).isEqualTo(20);
        assertThat(guard.athletesHoldingSlots()).isZero();
    }

    @Test
    @DisplayName("restituire un posto mai preso non ne crea uno in più")
    void aSlotNeverTakenIsNotGivenBack() {
        guard.releaseCallSlot(UUID.randomUUID());

        assertThat(guard.availableCallSlots()).isEqualTo(20);
    }

    @Test
    @DisplayName("il tetto del processo resta: venti posti in tutto, fra tutti gli atleti")
    void theProcessCeilingStays() {
        int taken = 0;
        while (taken < 20) {
            UUID athlete = UUID.randomUUID();
            for (int i = 0; i < 2 && taken < 20; i++, taken++) {
                assertThat(guard.tryAcquireCallSlot(athlete)).isTrue();
            }
        }
        assertThat(guard.tryAcquireCallSlot(UUID.randomUUID())).isFalse();
    }
}
