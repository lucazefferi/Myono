package app.myono.config;

import java.time.Duration;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * In-process caches (spec §8.5).
 *
 * <p>Caffeine keeps entries on the JVM heap, so every cache here declares <b>both</b> a maximum
 * size and an expiry. Without those an in-memory cache is just a slow memory leak: it grows with
 * the number of athletes until the heap runs out.
 *
 * <p>Only recomputable results are cached, never entities. Losing the whole cache costs some
 * milliseconds and nothing else — which is also what makes moving to a shared cache (Redis) a
 * configuration change rather than a redesign, if a second instance ever appears.
 */
@Configuration
public class CacheConfig {

    /** Dashboard figures: cheap to recompute, refreshed on every import anyway. */
    public static final String DASHBOARD_SUMMARY = "dashboardSummary";

    /** Decimated chart series: expensive to build, and immutable once an activity exists. */
    public static final String ACTIVITY_TELEMETRY = "activityTelemetry";

    /**
     * Six months of the athlete, month by month, as every coach reads them ({@code SixMonths}): six
     * reads and a count in Java, worth doing once in a while rather than on every question. Six hours,
     * so a workout finished this afternoon is in the block by the evening; the block says it is counted
     * «as of today» and nothing in it is a figure the model must quote to the minute.
     */
    public static final String SIX_MONTHS = "sixMonths";

    /** Whether an athlete has enough workouts for «Il tuo 2026» (27/12): one count, but the Home asks it at every opening. */
    public static final String YEAR_RECAP_DUE = "yearRecapDue";

    /** The year of an athlete as its page tells it (27/12): it reads a year of heart series, which takes seconds. */
    public static final String YEAR_RECAP = "yearRecap";

    @Bean
    CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager();
        manager.registerCustomCache(DASHBOARD_SUMMARY, Caffeine.newBuilder()
                .maximumSize(5_000)
                .expireAfterWrite(Duration.ofMinutes(15))
                .recordStats()
                .build());
        manager.registerCustomCache(SIX_MONTHS, Caffeine.newBuilder()
                .maximumSize(5_000)
                .expireAfterWrite(Duration.ofHours(6))
                .recordStats()
                .build());
        manager.registerCustomCache(YEAR_RECAP_DUE, Caffeine.newBuilder()
                .maximumSize(5_000)
                .expireAfterWrite(Duration.ofMinutes(15))
                .recordStats()
                .build());
        manager.registerCustomCache(YEAR_RECAP, Caffeine.newBuilder()
                .maximumSize(1_000)
                .expireAfterWrite(Duration.ofMinutes(15))
                .recordStats()
                .build());
        manager.registerCustomCache(ACTIVITY_TELEMETRY, Caffeine.newBuilder()
                // Bounded by count rather than age-only: a past workout's chart never changes, so
                // the sole reason to evict is to stop the heap growing without limit.
                .maximumSize(2_000)
                .expireAfterAccess(Duration.ofHours(24))
                .recordStats()
                .build());
        // Anything not registered above gets no cache rather than an unbounded one.
        manager.setAllowNullValues(false);
        return manager;
    }
}
