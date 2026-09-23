package app.hybrx.util;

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
 *
 * <p><b>Two caches, split by window.</b> They were one, bounded by a number of keys, and the
 * cheapest requests there are - a refused sign-in, a new address each time - are also the ones that
 * make new keys. Enough of them evicted an hourly bucket that was already spent, and the photos, the
 * registration or the check-in came back full at the next request (scan S-055). A per-minute limit
 * loses nothing when that happens, an hourly one loses its whole point. So the windows of an hour
 * or more keep their own cache, which the per-minute churn never touches.
 */
@Component
public class RateLimiter {

    /** From here up a limit lives in the slow cache, away from the per-minute churn. */
    static final Duration SLOW_FROM = Duration.ofHours(1);

    private final Cache<String, Bucket> quick;
    private final Cache<String, Bucket> slow;

    public RateLimiter() {
        this(100_000);
    }

    /** Each cache holds at most {@code mostKeys}; smaller in a test to show eviction cheaply. */
    RateLimiter(int mostKeys) {
        quick = cache(mostKeys);
        slow = cache(mostKeys);
    }

    private static Cache<String, Bucket> cache(int mostKeys) {
        return Caffeine.newBuilder()
                .maximumSize(mostKeys)
                .expireAfterAccess(2, TimeUnit.HOURS)
                // Eviction on the caller's thread: a handful of operations, and it keeps the
                // bound where it is said to be rather than a moment later on a pool.
                .executor(Runnable::run)
                .build();
    }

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
        Cache<String, Bucket> buckets = window.compareTo(SLOW_FROM) >= 0 ? slow : quick;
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
        quick.invalidateAll();
        slow.invalidateAll();
    }
}
