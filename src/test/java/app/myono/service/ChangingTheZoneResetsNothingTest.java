package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * Cambiare fuso non azzera niente, e la barra conta come il tetto.
 *
 * <p><b>Scan S-051 e S-075.</b> La corsia dei consigli contava dalla mezzanotte nel fuso di adesso: scegliendo ogni ora il
 * fuso in cui mezzanotte era appena passata, i consigli di un giorno diventavano centinaia. E la barra «le tue domande»
 * contava dalla mezzanotte mentre il tetto contava dalla finestra dell'atleta. Dal 04/11 ogni corsia è un secchio sulle
 * ventiquattro ore del registro ({@link AllowanceBucket}): non ha una mezzanotte, e qui la mezzanotte di adesso è appena
 * passata con i consigli già finiti un minuto fa.
 */
class ChangingTheZoneResetsNothingTest {

    private final UUID athlete = UUID.randomUUID();
    private final Instant midnightJustPassed = Instant.now().minusSeconds(30);

    private AiBudgetGuard guardWith(AiCallRepository calls) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.startOfToday(any(UUID.class))).thenReturn(midnightJustPassed);
        when(clock.allowanceWindowStart(any(UUID.class))).thenReturn(midnightJustPassed);
        // 5 al giorno, 4 consigli, 50 in piattaforma: i numeri di AiBudgetGuardTest.
        return new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                clock, TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(5, 4, 5, 0), TestCaps.monthly(calls),
                3, 50, 2, 0, 30);
    }

    @Test
    @DisplayName("i consigli finiti restano finiti anche se la mezzanotte è appena passata")
    void theAdviceLaneHasNoMidnight() {
        AiCallRepository calls = mock(AiCallRepository.class);
        TestLedger.on(calls).called(athlete, "advice:box-load", 4);
        AiBudgetGuard guard = guardWith(calls);

        assertThat(guard.adviceAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard.reserveAdvice(athlete, "advice:test").refusal())
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    @Test
    @DisplayName("la barra legge lo stesso secchio del tetto")
    void theBarCountsLikeTheCap() {
        AiCallRepository calls = mock(AiCallRepository.class);
        TestLedger.on(calls).called(athlete, "chat", 5);
        AiBudgetGuard guard = guardWith(calls);

        assertThat(guard.allowance(athlete).left()).isZero();
        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }
}
