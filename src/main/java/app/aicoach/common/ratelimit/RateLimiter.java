package app.aicoach.common.ratelimit;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.springframework.stereotype.Component;

/**
 * Token-bucket rate limiter shared by every throttled resource (spec §7.9).
 *
 * <p>Buckets live in a Caffeine cache keyed by "resource + subject" (an IP, an email, a user id).
 * In-memory state is the right fit for a single-instance deployment: no Redis to operate, and the
 * counters reset on restart, which is acceptable for abuse protection. When the app scales to
 * several instances this class is the one place to swap for a distributed backend.
 *
 * <p>Entries expire after an idle period so keys for one-off visitors do not accumulate.
 */
@Component
public class RateLimiter {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterAccess(2, TimeUnit.HOURS)
            .build();

    /**
     * Consumes one token for the given key.
     *
     * @param key      identifies both the protected resource and the subject, e.g. {@code
     *                 "login:203.0.113.7|a@b.com"}
     * @param capacity how many requests are allowed within {@code window}
     * @param window   the refill period; the whole capacity is restored at once when it elapses
     * @return {@code true} if the request may proceed, {@code false} if the caller is over the limit
     */
    public boolean tryConsume(String key, long capacity, Duration window) {
        Bucket bucket = buckets.get(key, k -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(capacity).refillIntervally(capacity, window).build())
                .build());
        return bucket.tryConsume(1);
    }

    /**
     * Drops all counters. Intended for tests, which would otherwise leak rate-limit state between
     * cases and fail in confusing ways.
     */
    public void reset() {
        buckets.invalidateAll();
    }
}
