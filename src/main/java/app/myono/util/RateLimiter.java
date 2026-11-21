package app.myono.util;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Ticker;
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
 * <p>Entries expire after an idle period so keys for one-off visitors do not accumulate: two hours,
 * or the window itself when it is longer. A bucket forgotten before its window has passed comes back
 * full, and the chat's 300 messages a day were 300 every two quiet hours - about 3,600 a day - for as
 * long as the idle period was two hours for everyone (scan S-089, reopened in round 3). Forgetting a
 * bucket once its window has passed loses nothing: by then it would have refilled anyway.
 *
 * <p><b>Two caches, split by window.</b> They were one, bounded by a number of keys, and the
 * cheapest requests there are - a refused sign-in, a new address each time - are also the ones that
 * make new keys. Enough of them evicted an hourly bucket that was already spent, and the photos, the
 * registration or the check-in came back full at the next request (scan S-055). A per-minute limit
 * loses nothing when that happens, an hourly one loses its whole point. So the windows of an hour
 * or more keep their own cache, which the per-minute churn never touches.
 *
 * <p><b>And two shelves, split by who.</b> The hourly churn does the same from the other side: the
 * registration made a key for every address, empty forms included, and from an IPv6 range every
 * request is a new address. Enough of them evicted the athletes' spent daily and hourly buckets, and
 * an account got its three hundred chat messages back (scan round 3, GDPR-2). An athlete's buckets
 * go through {@link #tryConsumeFor}, on a shelf of their own: there are as many athletes as
 * accounts, and no stranger can add a key there.
 */
@Component
public class RateLimiter {

    /** From here up a limit lives in the slow cache, away from the per-minute churn. */
    static final Duration SLOW_FROM = Duration.ofHours(1);

    /** How long a key is kept without a request, unless its window is longer. */
    static final Duration IDLE = Duration.ofHours(2);

    /**
     * A bucket, the window it was built for - which is how long it must be remembered - and when its last refusal
     * was told ({@link Answer#FIRST_REFUSAL}), on the caches' clock.
     */
    private record Limit(Bucket bucket, Duration window, AtomicLong toldAt) {

        Duration keep() {
            return window.compareTo(IDLE) > 0 ? window : IDLE;
        }
    }

    /** {@link Limit#toldAt} before any refusal was told. */
    private static final long NEVER_TOLD = Long.MIN_VALUE;

    /**
     * What a request got from its bucket, and whether a refusal is worth a line in the log.
     *
     * <p>Una riga {@code SECURITY} per ogni tentativo rifiutato era un modo di riempire il registro: un rifiuto non
     * costa niente a chi lo manda, e mille al secondo erano mille righe al secondo, con le righe che contano sepolte
     * sotto (14/11). Il primo rifiuto di una chiave nella sua finestra dice che il limite è scattato e per chi; quelli
     * dopo, fino a una finestra intera dalla riga scritta, non dicono niente di nuovo.
     */
    public enum Answer {
        /** Within the limit. */
        ALLOWED,
        /** Refused, and the first refusal of this key told in a whole window: the one to write down. */
        FIRST_REFUSAL,
        /** Refused again, within a window of the refusal already told. */
        REFUSED;

        public boolean allowed() {
            return this == ALLOWED;
        }
    }

    /** A cache per speed, so that per-minute churn never evicts an hourly bucket. */
    private record Shelf(Cache<String, Limit> quick, Cache<String, Limit> slow) {

        Cache<String, Limit> forWindow(Duration window) {
            return window.compareTo(SLOW_FROM) >= 0 ? slow : quick;
        }

        void clear() {
            quick.invalidateAll();
            slow.invalidateAll();
        }
    }

    /** Keys whose subject is anybody: an address, a network, an email typed in a form. */
    private final Shelf strangers;
    /** Keys whose subject is a signed-in athlete, bounded by the number of accounts. */
    private final Shelf athletes;
    /** The caches' clock, which also decides when a refusal is the first of its window. */
    private final Ticker ticker;

    public RateLimiter() {
        this(100_000);
    }

    /** Each cache holds at most {@code mostKeys}; smaller in a test to show eviction cheaply. */
    RateLimiter(int mostKeys) {
        this(mostKeys, Ticker.systemTicker());
    }

    /** With the caches' clock in the test's hands, to show hours of silence without waiting them. */
    RateLimiter(int mostKeys, Ticker ticker) {
        strangers = new Shelf(cache(mostKeys, ticker), cache(mostKeys, ticker));
        athletes = new Shelf(cache(mostKeys, ticker), cache(mostKeys, ticker));
        this.ticker = ticker;
    }

    private static Cache<String, Limit> cache(int mostKeys, Ticker ticker) {
        return Caffeine.newBuilder()
                .maximumSize(mostKeys)
                .expireAfter(Expiry.accessing((String key, Limit limit) -> limit.keep()))
                // Eviction on the caller's thread: a handful of operations, and it keeps the
                // bound where it is said to be rather than a moment later on a pool.
                .executor(Runnable::run)
                .ticker(ticker)
                .build();
    }

    /**
     * Consumes one token for a key whose subject is not a signed-in athlete.
     *
     * @param key      identifies both the protected resource and the subject, e.g. {@code
     *                 "login:203.0.113.7|a@b.com"}
     * @param capacity how many requests are allowed within {@code window}
     * @param window   the refill period; the whole capacity is restored at once when it elapses
     * @return {@code true} if the request may proceed, {@code false} if the caller is over the limit
     */
    public boolean tryConsume(String key, long capacity, Duration window) {
        return consume(strangers, key, capacity, window).allowed();
    }

    /**
     * {@link #tryConsume}, and whether a refusal is the first this key has had in its window: whoever writes a line for
     * a refusal writes it only for {@link Answer#FIRST_REFUSAL}, so the log has the ceiling the requests have.
     */
    public Answer consume(String key, long capacity, Duration window) {
        return consume(strangers, key, capacity, window);
    }

    /**
     * Gives back the token a request took, when what it was counted for did not happen: a sign-in the server was too
     * busy to check is not an attempt on the account ({@code LoginThrottleFilter}). Never past the capacity, and nothing
     * for a key that is no longer there - it would come back full anyway.
     */
    public void giveBack(String key, Duration window) {
        Limit limit = strangers.forWindow(window).getIfPresent(key);
        if (limit != null) {
            limit.bucket().addTokens(1);
        }
    }

    /**
     * How many requests a stranger's key still has in its window, without spending one: {@code capacity} for a key that
     * is not there yet. For a page that draws differently once a limit is half spent ({@code SignInCheck}, 21/11).
     */
    public long available(String key, long capacity, Duration window) {
        Limit limit = strangers.forWindow(window).getIfPresent(key);
        return limit == null ? capacity : limit.bucket().getAvailableTokens();
    }

    /**
     * Consumes one token of a signed-in athlete's own limit, on the athletes' shelf.
     *
     * @param resource what is limited, e.g. {@code "chat"}; the key is the resource and the athlete
     */
    public boolean tryConsumeFor(UUID athlete, String resource, long capacity, Duration window) {
        return tryConsumeFor(athlete, resource, capacity, window, 1);
    }

    /**
     * Prende {@code tokens} gettoni insieme dal secchio dell'atleta, o nessuno.
     *
     * <p>Per quello che arriva a pezzi ma si decide una volta: le dieci foto di una raccolta del «+» dei grafici partono
     * una per richiesta, e contate una alla volta la settima trovava il secchio vuoto e la raccolta si perdeva a meta'
     * («persa», 14/11). Prese tutte alla prima, o la raccolta parte intera o non parte.
     */
    public boolean tryConsumeFor(UUID athlete, String resource, long capacity, Duration window, long tokens) {
        return consume(athletes, resource + ":user:" + athlete, capacity, window, tokens).allowed();
    }

    private Answer consume(Shelf shelf, String key, long capacity, Duration window) {
        return consume(shelf, key, capacity, window, 1);
    }

    private Answer consume(Shelf shelf, String key, long capacity, Duration window, long tokens) {
        Limit limit = shelf.forWindow(window).get(key, k -> new Limit(Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(capacity).refillIntervally(capacity, window).build())
                .build(), window, new AtomicLong(NEVER_TOLD)));
        if (limit.bucket().tryConsume(tokens)) {
            return Answer.ALLOWED;
        }
        long now = ticker.read();
        long told = limit.toldAt().get();
        boolean aWindowSince = told == NEVER_TOLD || now - told >= window.toNanos();
        // compareAndSet: of two refusals in the same instant, one is told.
        return aWindowSince && limit.toldAt().compareAndSet(told, now) ? Answer.FIRST_REFUSAL : Answer.REFUSED;
    }

    /**
     * Drops all counters. Intended for tests, which would otherwise leak rate-limit state between
     * cases and fail in confusing ways.
     */
    public void reset() {
        strangers.clear();
        athletes.clear();
    }
}
