package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import app.koraei.repository.ChatMessageRepository;
import app.koraei.util.RateLimiter;

/**
 * Tests for the AI spending limits (spec §9.9).
 *
 * <p>These limits exist for abuse and for runaway bugs, not for the average user — so what matters
 * is that each one refuses independently of the others.
 */
class AiBudgetGuardTest {

    private ChatMessageRepository messages;
    private AiBudgetGuard guard;
    private final UUID athlete = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        messages = Mockito.mock(ChatMessageRepository.class);
        when(messages.countUserMessagesSince(any(), any(), any(Instant.class))).thenReturn(0L);
        guard = new AiBudgetGuard(messages, new RateLimiter(), 3, 5, 2);
    }

    @Test
    @DisplayName("messages within the per-minute limit are allowed")
    void allowsWithinRate() {
        assertThat(guard.checkAllowance(athlete)).isNull();
        assertThat(guard.checkAllowance(athlete)).isNull();
        assertThat(guard.checkAllowance(athlete)).isNull();
    }

    @Test
    @DisplayName("one message past the per-minute limit is refused")
    void refusesBeyondRate() {
        for (int i = 0; i < 3; i++) {
            guard.checkAllowance(athlete);
        }

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.TOO_FAST);
    }

    @Test
    @DisplayName("the daily cap is counted from stored messages, not from memory")
    void refusesBeyondDailyCap() {
        // Counting in the database is what stops a restart handing out a fresh allowance.
        when(messages.countUserMessagesSince(eq(athlete), any(), any(Instant.class))).thenReturn(5L);

        assertThat(guard.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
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
