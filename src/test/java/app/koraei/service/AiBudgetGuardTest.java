package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.koraei.model.AiCall;
import app.koraei.repository.AiCallRepository;
import app.koraei.util.IdGenerator;
import app.koraei.util.RateLimiter;

/**
 * Tests for the AI spending limits (spec §9.9).
 *
 * <p>These limits exist for abuse and for runaway bugs, not for the average user — so what matters
 * is that each one refuses independently of the others, and that they protect the athlete's total
 * spend rather than one feature's.
 */
class AiBudgetGuardTest {

    private AiCallRepository calls;
    private AiBudgetGuard guard;
    private final UUID athlete = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        calls = Mockito.mock(AiCallRepository.class);
        when(calls.countByUserIdAndCreatedAtAfter(any(), any(Instant.class))).thenReturn(0L);
        guard = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), 3, 5, 2);
    }

    @Test
    @DisplayName("calls within the per-minute limit are allowed")
    void allowsWithinRate() {
        assertThat(guard.checkAllowance(athlete)).isNull();
        assertThat(guard.checkAllowance(athlete)).isNull();
        assertThat(guard.checkAllowance(athlete)).isNull();
    }

    @Test
    @DisplayName("one call past the per-minute limit is refused")
    void refusesBeyondRate() {
        for (int i = 0; i < 3; i++) {
            guard.checkAllowance(athlete);
        }

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.TOO_FAST);
    }

    @Test
    @DisplayName("the daily cap is counted from the shared ai_calls ledger, not from memory")
    void refusesBeyondDailyCap() {
        // Counting in the database is what stops a restart handing out a fresh allowance.
        // countCappedFor, not the plain count: embeddings are billed and recorded but do not
        // consume the athlete's allowance, so the cap has to ask the question that excludes them.
        when(calls.countCappedFor(eq(athlete), any(Instant.class), anyString())).thenReturn(5L);

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
    }

    @Test
    @DisplayName("recording a call writes to the shared ledger regardless of which feature calls it")
    void recordsCallsAcrossFeatures() {
        guard.recordCall(athlete, "chat");
        guard.recordCall(athlete, "gym-feedback");

        Mockito.verify(calls, Mockito.times(2)).save(Mockito.any(AiCall.class));
    }

    @Test
    @DisplayName("limits apply per athlete, not globally")
    void limitsArePerAthlete() {
        UUID other = UUID.randomUUID();
        for (int i = 0; i < 4; i++) {
            guard.checkAllowance(athlete);
        }

        // One athlete exhausting their allowance must not silence everyone else.
        assertThat(guard.checkAllowance(other)).isNull();
    }

    @Test
    @DisplayName("concurrent calls are capped and slots are returned")
    void capsConcurrentCalls() {
        assertThat(guard.tryAcquireCallSlot()).isTrue();
        assertThat(guard.tryAcquireCallSlot()).isTrue();

        // Third caller is refused immediately rather than queued: waiting would hold a thread and
        // a database connection, and still end in a timeout.
        assertThat(guard.tryAcquireCallSlot()).isFalse();

        guard.releaseCallSlot();
        assertThat(guard.tryAcquireCallSlot()).isTrue();
    }

    @Test
    @DisplayName("released slots are counted back")
    void releasesSlots() {
        guard.tryAcquireCallSlot();
        assertThat(guard.availableCallSlots()).isEqualTo(1);

        guard.releaseCallSlot();
        assertThat(guard.availableCallSlots()).isEqualTo(2);
    }
}
