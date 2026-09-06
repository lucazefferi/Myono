package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.AthletePlan;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * Who is paying, and what that is allowed to change.
 *
 * <p>Asked for in one line: <i>"per ora separa solo utente con abbonamento / utente senza
 * abbonamento, poi decidiamo i piani"</i>. So what is pinned here is the distinction and the two
 * properties that keep it honest — not the numbers, which are not decided and are deliberately
 * equal in the shipped configuration.
 */
class AthletePlanCapsTest {

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final UUID athlete = UUID.randomUUID();

    /** @param free the free plan's daily call cap; the paid one is fixed at ten */
    private AiBudgetGuard guardWhereFreeGets(long free) {
        return new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), accounts, "",
                100, 10, 10, free, free, 1000, 20);
    }

    private void onPlan(AthletePlan plan) {
        UserAccount account = mock(UserAccount.class);
        when(account.getPlan()).thenReturn(plan);
        when(accounts.findById(athlete)).thenReturn(Optional.of(account));
    }

    private void alreadySpent(long spent) {
        when(calls.countCappedFor(any(), any(Instant.class), any(), any())).thenReturn(spent);
    }

    @Test
    @DisplayName("the same athlete is refused on the free plan and served on the paid one")
    void theplanDecidesTheCeiling() {
        AiBudgetGuard guard = guardWhereFreeGets(3);
        alreadySpent(4);

        onPlan(AthletePlan.FREE);
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        onPlan(AthletePlan.PAID);
        assertThat(guard.checkAllowance(athlete))
                .as("four calls is inside the paid ten")
                .isNull();
    }

    /**
     * Anything that is not plainly a subscription gets the smaller allowance.
     *
     * <p>The closed direction, and the same rule as {@code AccountStatus}: a row edited by hand into
     * something this application does not recognise, or an account that is not there at all, must
     * not be handed the larger budget. Getting this backwards would make an unknown value the way
     * to spend without paying.
     */
    @Test
    @DisplayName("an unknown plan, or no account at all, is treated as not paying")
    void theUnknownIsNeverPaying() {
        AiBudgetGuard guard = guardWhereFreeGets(3);
        alreadySpent(4);

        when(accounts.findById(athlete)).thenReturn(Optional.empty());
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        UserAccount unreadable = mock(UserAccount.class);
        when(unreadable.getPlan()).thenReturn(null);
        when(accounts.findById(athlete)).thenReturn(Optional.of(unreadable));
        assertThat(guard.checkAllowance(athlete))
                .isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    /**
     * And while the two plans have the same numbers, nothing is read at all.
     *
     * <p>The shipped configuration has them equal, so this distinction costs nothing until somebody
     * decides the plans. It also keeps a promise that predates it — the guard used to make no
     * lookup whatsoever without configuration, and adding a read to every AI call for a question
     * with one answer would have quietly taken that away.
     */
    @Test
    @DisplayName("identical plans ask the database nothing")
    void noSeparationNoLookup() {
        AiBudgetGuard guard = new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), accounts, "",
                100, 10, 10, 10, 10, 1000, 20);
        alreadySpent(0);

        guard.checkAllowance(athlete);

        verify(accounts, never()).findById(any(UUID.class));
    }
}
