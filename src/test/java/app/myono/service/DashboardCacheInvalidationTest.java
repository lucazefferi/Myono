package app.myono.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.rememberme.PersistentTokenRepository;

import app.myono.dto.AthleteDiscipline;
import app.myono.model.SportType;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.util.IdGenerator;

/**
 * Changing the weekly targets drops the dashboard's cached figures.
 *
 * <p>This is a bug that had already shipped, and it is worth writing down what it looked like from
 * the outside: <em>"dove è finito il cerchio in alto con x/100"</em>. Nothing had been lost and
 * nothing was broken on the page — the figures on the home screen are cached for fifteen minutes per
 * athlete, and the weekly targets are their denominator. Set a target and the ring is drawn against
 * it; change the targets and the cache still holds the summary computed before, so for a quarter of
 * an hour the home screen answers a question the athlete no longer asked.
 *
 * <p>The worst case is not a stale number, it is silence: with no targets and no history there is no
 * ratio to draw, the ring is not rendered at all, and the main figure of the application vanishes
 * from the page with no explanation. Which is exactly what was reported.
 *
 * <p>The eviction lives in the service and not in the controller on purpose: there were two ways in
 * — the goals page and the request for a week on the agenda — and a rule that has to be remembered
 * at each entry point is a rule that gets forgotten at the third one. The request for a week left on
 * 09/10 (L7); the goals page and the setup's sports step both save through {@code updateGoals}.
 */
class DashboardCacheInvalidationTest {

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final UserDisciplineRepository disciplines = mock(UserDisciplineRepository.class);
    private final UserGoalRepository goals = mock(UserGoalRepository.class);
    private final DashboardService dashboard = mock(DashboardService.class);

    private final AthleteClock clock = mock(AthleteClock.class);

    private final UserService service = new UserService(users, disciplines, goals,
            new WeightGuardrail(), mock(PasswordEncoder.class), mock(IdGenerator.class),
            mock(PersistentTokenRepository.class), dashboard, mock(WeightLogService.class), clock,
            mock(org.springframework.transaction.PlatformTransactionManager.class));

    @Test
    @DisplayName("declaring what you train drops the cached figures it is the denominator of")
    void updatingDisciplinesEvictsTheSummary() {
        UUID athlete = UUID.randomUUID();
        when(users.findById(athlete)).thenReturn(Optional.of(mock(UserAccount.class)));
        when(clock.today(athlete)).thenReturn(java.time.LocalDate.of(2026, 9, 12));
        var running = new AthleteDiscipline(SportType.RUNNING, null, 3);

        org.assertj.core.api.Assertions.assertThat(service.updateGoals(athlete,
                app.myono.dto.GoalsForm.of(List.of(), null, List.of(running)), AthleteDiscipline.Asked.NOTHING))
                .as("saved").isNull();

        verify(disciplines).replaceAll(eq(athlete), any(), any(), eq(AthleteDiscipline.Asked.NOTHING));
        verify(dashboard).invalidate(athlete);
    }
}
