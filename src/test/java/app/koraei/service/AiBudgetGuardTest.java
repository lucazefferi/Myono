package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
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
    private SimpleMeterRegistry registry;
    private final UUID athlete = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        calls = Mockito.mock(AiCallRepository.class);
        when(calls.countByUserIdAndCreatedAtAfter(any(), any(Instant.class))).thenReturn(0L);
        registry = new SimpleMeterRegistry();
        // 3 a minute, 5 a day each, 50 across the platform, 2 at once.
        guard = new AiBudgetGuard(
                calls, new RateLimiter(), new IdGenerator(), new AiMetrics(registry), 3, 5, 50, 2);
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

    /**
     * The counter has to exist for the limits to be observable, and it did not: {@code ai.refusals}
     * was declared in {@code AiMetrics} and never incremented by anybody, so the one number that
     * says "the cap is biting" read zero forever. Each reason is checked separately because they
     * mean different things operationally — a script, a full day, a busy process.
     */
    @Test
    @DisplayName("every refusal is counted, by reason")
    void countsRefusalsByReason() {
        for (int i = 0; i < 4; i++) {
            guard.checkAllowance(athlete);
        }
        assertThat(counter("too_fast")).isEqualTo(1);

        // A different athlete, because this one's per-minute limit is already spent and would be
        // refused for the wrong reason.
        UUID atTheCap = UUID.randomUUID();
        when(calls.countCappedFor(eq(atTheCap), any(Instant.class), anyString())).thenReturn(5L);
        guard.checkAllowance(atTheCap);
        assertThat(counter("daily_cap")).isEqualTo(1);

        guard.tryAcquireCallSlot();
        guard.tryAcquireCallSlot();
        guard.tryAcquireCallSlot();
        assertThat(counter("system_busy")).isEqualTo(1);
    }

    /** How many refusals the registry has recorded for one reason; 0 when the counter is absent. */
    private double counter(String reason) {
        Counter counter = registry.find("ai.refusals").tag("reason", reason).counter();
        return counter == null ? 0 : counter.count();
    }

    /**
     * The limit the class documented for months and nothing implemented. The per-athlete cap bounds
     * one person and says nothing about a hundred of them, or about a job that walks every athlete
     * calling the model for each - so this is the one that cannot be exceeded however many accounts
     * exist.
     */
    @Test
    @DisplayName("the platform ceiling refuses an athlete who is well inside their own allowance")
    void refusesBeyondThePlatformCap() {
        when(calls.countCappedFor(any(), any(Instant.class), anyString())).thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(50L);

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        // Distinguishable from a personal cap where it matters: in the metric, not in the message.
        assertThat(counter("platform_cap")).isEqualTo(1);
        assertThat(counter("daily_cap")).isZero();
    }

    @Test
    @DisplayName("below the platform ceiling nothing is refused")
    void allowsBelowThePlatformCap() {
        when(calls.countCappedFor(any(), any(Instant.class), anyString())).thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(49L);

        assertThat(guard.checkAllowance(athlete)).isNull();
    }

    /** Zero switches it off, for a deployment that would rather rely on the per-athlete cap alone. */
    @Test
    @DisplayName("a platform cap of zero means no platform cap")
    void zeroDisablesThePlatformCap() {
        var unlimited = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(),
                new AiMetrics(new SimpleMeterRegistry()), 3, 5, 0, 2);
        when(calls.countCappedFor(any(), any(Instant.class), anyString())).thenReturn(0L);
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(999_999L);

        assertThat(unlimited.checkAllowance(athlete)).isNull();
        Mockito.verify(calls, Mockito.never())
                .countCappedAcrossAllUsers(any(Instant.class), anyString());
    }
}
