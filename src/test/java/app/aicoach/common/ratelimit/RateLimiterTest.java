package app.aicoach.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Unit tests for the shared token-bucket limiter (spec §7.9). */
class RateLimiterTest {

    private final RateLimiter limiter = new RateLimiter();

    @Test
    @DisplayName("allows exactly the configured number of requests, then blocks")
    void allowsUpToCapacity() {
        for (int attempt = 1; attempt <= 5; attempt++) {
            assertThat(limiter.tryConsume("login:test", 5, Duration.ofMinutes(1)))
                    .as("attempt %d should be allowed", attempt)
                    .isTrue();
        }

        assertThat(limiter.tryConsume("login:test", 5, Duration.ofMinutes(1))).isFalse();
    }

    @Test
    @DisplayName("keeps counters separate per key")
    void isolatesKeys() {
        // Two users (or two IPs) must not share a budget, otherwise one noisy client would lock
        // everyone else out.
        limiter.tryConsume("login:alice", 1, Duration.ofMinutes(1));

        assertThat(limiter.tryConsume("login:bob", 1, Duration.ofMinutes(1))).isTrue();
    }
}
