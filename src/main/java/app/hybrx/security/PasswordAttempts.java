package app.hybrx.security;

import java.time.Duration;
import java.util.UUID;

import org.springframework.stereotype.Component;

import app.hybrx.util.RateLimiter;

/**
 * How many times a signed-in athlete may type their password again, per minute.
 *
 * <p>Changing the password, erasing the data and deleting the account all ask for the current
 * password, and none of them had a limit: {@code LoginThrottleFilter} covers {@code POST /login} and
 * nothing else. So whoever held a stolen session could guess the password at leisure and make the
 * access permanent, and twenty wrong answers in parallel kept every core busy with BCrypt at cost 12
 * (scan S-027). One bucket for the three, because they are one secret.
 */
@Component
public class PasswordAttempts {

    /** Five a minute: enough to mistype twice and remember, far too few to guess. */
    static final int PER_MINUTE = 5;

    private final RateLimiter limiter;

    public PasswordAttempts(RateLimiter limiter) {
        this.limiter = limiter;
    }

    /** Whether this athlete may have their password checked now. Asked before the check, not after. */
    public boolean allow(UUID userId) {
        return limiter.tryConsume("password-recheck:user:" + userId, PER_MINUTE, Duration.ofMinutes(1));
    }
}
