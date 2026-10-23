package app.hybrx.service;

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

import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.AthleteAiSpend;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * Cambiare fuso non azzera la corsia dei consigli, e la barra conta come il tetto.
 *
 * <p><b>Scan S-051 e S-075.</b> La corsia dei consigli contava dalla mezzanotte nel fuso di adesso:
 * scegliendo ogni ora il fuso in cui mezzanotte era appena passata, i consigli di un giorno
 * diventavano centinaia. E la barra «le tue domande» contava dalla mezzanotte mentre il tetto contava
 * dalla finestra dell'atleta. Qui la mezzanotte di adesso è appena passata e la finestra è aperta da
 * ore, con i consigli già finiti.
 */
class ChangingTheZoneResetsNothingTest {

    private final UUID athlete = UUID.randomUUID();
    private final Instant windowOpened = Instant.parse("2026-09-23T06:00:00Z");
    private final Instant midnightJustPassed = Instant.parse("2026-09-23T15:01:00Z");

    private AiBudgetGuard guardWith(AiCallRepository calls) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.startOfToday(any(UUID.class))).thenReturn(midnightJustPassed);
        when(clock.activeWindowStart(any(UUID.class))).thenReturn(windowOpened);
        when(clock.allowanceWindowStart(any(UUID.class))).thenReturn(windowOpened);
        // 5 al giorno, 4 consigli, 50 in piattaforma: i numeri di AiBudgetGuardTest.
        return new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), clock, mock(UserAccountRepository.class),
                "", 3, 5, 4, 5, 5, 4, 5, 50, 2, 0, 30, 0);
    }

    @Test
    @DisplayName("i consigli finiti nella finestra restano finiti anche se la mezzanotte è appena passata")
    void theAdviceLaneCountsFromTheWindow() {
        AiCallRepository calls = mock(AiCallRepository.class);
        when(calls.countWithPrefixFor(eq(athlete), eq(windowOpened), anyString())).thenReturn(4L);
        when(calls.countWithPrefixFor(eq(athlete), eq(midnightJustPassed), anyString())).thenReturn(0L);
        AiBudgetGuard guard = guardWith(calls);

        assertThat(guard.adviceAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(guard.reserveAdvice(athlete, "advice:test").refusal())
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    @Test
    @DisplayName("la barra conta dalla stessa finestra del tetto")
    void theBarCountsLikeTheCap() {
        AiCallRepository calls = mock(AiCallRepository.class);
        when(calls.spentFor(eq(athlete), eq(windowOpened), anyString()))
                .thenReturn(new AthleteAiSpend(5L, 0L, 0L));
        when(calls.spentFor(eq(athlete), eq(midnightJustPassed), anyString()))
                .thenReturn(new AthleteAiSpend(0L, 0L, 0L));
        AiBudgetGuard guard = guardWith(calls);

        assertThat(guard.allowance(athlete).left()).isZero();
    }
}
