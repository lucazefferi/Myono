package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The concurrency ceiling has to cover the nightly work too.
 *
 * <p>The hole this closes, found in a performance audit: the weekly insights and the chat compaction
 * reserved budget and called the provider <em>holding no slot at all</em>. The class advertises "at
 * most {@code max-concurrent-calls} model calls in flight" and that was simply untrue while a batch
 * was running — it put its calls on top of the twenty, invisibly, and the only symptom would have
 * been a provider bill or a rate-limit error.
 *
 * <p>Two properties are asserted here, because the fix is only worth having if both hold: batch work
 * counts against the shared ceiling, and it can never take more than its own small share of it — so
 * a long batch cannot be the reason somebody awake is told the system is busy.
 */
class AiBatchSlotTest {

    private static final java.util.UUID ATHLETE = java.util.UUID.randomUUID();

    /** Slots the guard is built with, small so the ceiling is reachable inside a test. */
    private static final int SHARED_SLOTS = 5;

    private AiBudgetGuard guardWith(int sharedSlots) {
        return new AiBudgetGuard(
                mock(AiCallRepository.class), new RateLimiter(), mock(IdGenerator.class),
                TestClocks.utc(),
                TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(100, 10, 5, 0), TestCaps.monthly(mock(AiCallRepository.class)),
                10, 0, sharedSlots, 0, 30);
    }

    @Test
    @DisplayName("a batch call takes one of the shared slots, so the global ceiling still holds")
    void batchWorkCountsAgainstTheSharedCeiling() {
        AiBudgetGuard budget = guardWith(SHARED_SLOTS);
        assertThat(budget.availableCallSlots()).isEqualTo(SHARED_SLOTS);

        assertThat(budget.tryAcquireBatchSlot()).isTrue();

        assertThat(budget.availableCallSlots())
                .as("the batch call is visible to the interactive ceiling, not invisible to it")
                .isEqualTo(SHARED_SLOTS - 1);

        budget.releaseBatchSlot();
        assertThat(budget.availableCallSlots()).isEqualTo(SHARED_SLOTS);
    }

    @Test
    @DisplayName("batch work can never hold more than its own small share of the slots")
    void batchWorkCannotCrowdOutPeople() {
        AiBudgetGuard budget = guardWith(SHARED_SLOTS);

        // Take batch slots until the batch quota refuses, and count how many were granted.
        int granted = 0;
        while (budget.tryAcquireBatchSlot()) {
            granted++;
            if (granted > SHARED_SLOTS) {
                break; // safety net: the quota must bite before the shared pool runs dry
            }
        }

        assertThat(granted)
                .as("the batch quota is the binding limit, well below the shared pool")
                .isLessThan(SHARED_SLOTS);
        assertThat(budget.availableCallSlots())
                .as("slots are left over for somebody who is awake and waiting")
                .isPositive();

        for (int i = 0; i < granted; i++) {
            budget.releaseBatchSlot();
        }
        assertThat(budget.availableCallSlots()).isEqualTo(SHARED_SLOTS);
    }

    @Test
    @DisplayName("a refused batch call leaks no permit of either kind")
    void arefusedBatchCallLeaksNothing() {
        // One shared slot, held by an interactive call: the batch permit is free, the shared one is
        // not, which is the path where the narrow permit could be left held.
        AiBudgetGuard budget = guardWith(1);
        assertThat(budget.tryAcquireCallSlot(ATHLETE)).isTrue();

        assertThat(budget.tryAcquireBatchSlot())
                .as("no shared slot free, so the batch call is refused")
                .isFalse();

        budget.releaseCallSlot(ATHLETE);

        assertThat(budget.tryAcquireBatchSlot())
                .as("and the batch permit was handed back, so the next attempt succeeds")
                .isTrue();
        budget.releaseBatchSlot();
        assertThat(budget.availableCallSlots()).isEqualTo(1);
    }
}
