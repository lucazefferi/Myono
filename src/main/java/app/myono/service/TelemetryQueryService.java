package app.myono.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.config.CacheConfig;
import app.myono.dto.Cadence;
import app.myono.dto.TelemetrySeries;
import app.myono.model.TelemetryMetric;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.util.Downsampler;

/**
 * Serves the chart data for one activity (RF-08, spec §8.6).
 *
 * <p>Two things keep this fast. The series is thinned to at most {@link #MAX_POINTS} points before
 * it leaves the server, so the response stays well under the 150 KB budget however long the
 * workout was. And the result is cached: a past activity's telemetry does not change, which makes it
 * a good thing to cache — expensive to produce, small once thinned. It can only go away, and when it
 * does the cache is told ({@link #forget(UUID, UUID)}, {@link #forget(UUID)}).
 */
@Service
public class TelemetryQueryService {

    /**
     * Points per series. Roughly the pixel width of a full-screen chart, so anything beyond this
     * would be detail the screen cannot show.
     */
    public static final int MAX_POINTS = 1_200;

    /**
     * The slowest pace a chart draws, 15 min/km: slower is standing, not moving - <i>«range del
     * passo da 0 min/km a 15 min/km»</i> (25/09).
     */
    static final double SLOWEST_PACE_S_KM = 15 * 60;

    private final TelemetryQueryRepository telemetry;
    private final ActivityService activities;
    private final CacheManager caches;

    public TelemetryQueryService(TelemetryQueryRepository telemetry, ActivityService activities,
            CacheManager caches) {
        this.telemetry = telemetry;
        this.activities = activities;
        this.caches = caches;
    }

    /**
     * Drops the charts of one activity from the cache, once the activity has gone.
     *
     * <p>Nothing did: a series stayed for twenty-four hours after its last reading, and every
     * reading moved that forward - after "azzera i dati", with the activity still open, the same
     * request returned twelve hundred points over no rows at all (scan S-137). The key is
     * {@code athlete:activity:metric}, so a prefix names every metric of it.
     */
    public void forget(UUID userId, UUID activityId) {
        forgetKeysStartingWith(userId + ":" + activityId + ":");
    }

    /** Drops every chart of one athlete: after the data are reset, or the account deleted. */
    public void forget(UUID userId) {
        forgetKeysStartingWith(userId + ":");
    }

    private void forgetKeysStartingWith(String prefix) {
        Cache cache = caches.getCache(CacheConfig.ACTIVITY_TELEMETRY);
        if (cache != null && cache.getNativeCache() instanceof com.github.benmanes.caffeine.cache.Cache<?, ?> charts) {
            charts.asMap().keySet().removeIf(key -> key.toString().startsWith(prefix));
        }
    }

    /**
     * Whether the second-by-second detail for this activity is still stored.
     *
     * <p>False for anything older than the retention window (migration V5), and for anything that
     * never had samples: a {@code .FIT} upload, a screenshot of the watch's charts and, since 05/12, the heart rate the phone
     * reads from Health or Health Connect write them ({@link TelemetryIntake}, {@code HealthSeriesService}). A phone workout
     * still has none when the app that recorded it wrote no heart rate, or the phone is an app installed before 05/12, which
     * sends the summary alone. The page uses it to explain the absence instead of
     * drawing an empty chart card. (It used to say "and to point the athlete at their export, where the original .FIT
     * still holds every reading": there is no export, and the .FIT is thrown away once imported.)
     *
     * <p>Deliberately not cached: it is one indexed EXISTS, and a cached "yes" that outlived the
     * retention job would promise a chart the page cannot draw.
     */
    @Transactional(readOnly = true)
    public boolean hasDetailedData(UUID activityId, UUID userId) {
        return telemetry.hasSamples(activityId, userId);
    }

    /**
     * Whether the series of this workout is the phone's and nothing else (21/12): no screenshot's lines, no {@code .FIT},
     * no live recording. What a watch writes to the phone in blocks of minutes is no chart, so the page asks for the watch's
     * screenshots; and a speed, cadence or power drawn from blocks before 21/12 is not served ({@link #series}).
     */
    @Transactional(readOnly = true)
    public boolean isThePhonesAlone(UUID activityId, UUID userId) {
        return telemetry.isPhoneAlone(activityId, userId);
    }

    /**
     * Whether the series of this workout was rebuilt from a screenshot's charts (14/10): the page says the shapes
     * and the values are approximate.
     */
    @Transactional(readOnly = true)
    public boolean isEstimate(UUID activityId, UUID userId) {
        return telemetry.isEstimate(activityId, userId);
    }

    /**
     * Reads and thins one metric. A cadence goes out as the sport reads it, with its unit: a run
     * stored per leg is drawn in steps a minute, like the figure above the chart ({@code Cadence}).
     *
     * <p>Ownership is checked first: an athlete asking for someone else's activity id gets the same
     * "not found" as for one that does not exist (spec §7.6).
     *
     * <p><b>The athlete is part of the cache key, and that is the whole of the isolation on a cache
     * hit.</b> The key used to be the activity and the metric, with a comment claiming that naming
     * the activity was enough to keep one athlete's series away from another. It is not, and the
     * mistake is worth spelling out because it looks reasonable: a cache hit does not run the method,
     * so {@code requireOwned} above never executes. Once the owner had drawn their chart, anybody
     * presenting that activity id was served the series straight out of the cache — the guard
     * bypassed, and the "not found" that is supposed to be indistinguishable from "not yours"
     * replaced by the data itself.
     *
     * <p>Exploiting it needed somebody else's activity id, which is a UUIDv7 and is never shown
     * across accounts, so this was a bypassed check rather than an open door. It is still the exact
     * hole {@code ActivityIsolationIT.telemetryRefusesOtherAthletes} exists to catch, and that test
     * has been reporting it for as long as the integration suite has been able to run.
     *
     * <p>With the athlete in the key the cache still does its job — the same person coming back to
     * the same chart — and a request for a series that is not theirs misses the cache, runs the
     * method, and is refused.
     *
     * @throws app.myono.exception.NotFoundException if the activity is not the caller's
     */
    @Cacheable(value = "activityTelemetry", key = "#userId + ':' + #activityId + ':' + #metric")
    @Transactional(readOnly = true)
    public TelemetrySeries series(UUID activityId, UUID userId, TelemetryMetric metric) {
        var activity = activities.requireOwned(activityId, userId);

        List<TelemetryQueryRepository.Sample> samples = metric == TelemetryMetric.GRADE
                ? Grade.of(telemetry.readSeries(activityId, userId, TelemetryMetric.ALTITUDE),
                        telemetry.readSeries(activityId, userId, TelemetryMetric.DISTANCE),
                        telemetry.readSeries(activityId, userId, TelemetryMetric.SPEED))
                : telemetry.readSeries(activityId, userId, metric);
        if (metric == TelemetryMetric.PACE) {
            samples = withoutStandingPaces(samples);
        }
        if (FROM_BLOCKS.contains(metric) && sparse(samples) && isThePhonesAlone(activityId, userId)) {
            samples = List.of();
        }
        samples = onlyReadingsWhenSparse(samples);
        List<TelemetryQueryRepository.Sample> thinned = Downsampler.largestTriangleThreeBuckets(
                samples,
                MAX_POINTS,
                TelemetryQueryRepository.Sample::offsetSeconds,
                // Gaps count as zero for the shape calculation only; the null itself is preserved
                // below so the chart draws a break rather than a dive to the axis.
                s -> s.value() == null ? 0 : s.value());

        // La cadenza come la legge chi fa lo sport, la stessa dei numeri sopra al grafico: una corsa
        // salvata per gamba si disegna in passi al minuto (Cadence). Il resto com'e' registrato.
        String sport = metric == TelemetryMetric.CADENCE ? activity.getSportType() : null;
        List<Integer> offsets = new ArrayList<>(thinned.size());
        List<Double> values = new ArrayList<>(thinned.size());
        for (var sample : thinned) {
            offsets.add(sample.offsetSeconds());
            values.add(sport == null ? sample.value() : Cadence.asRead(sport, sample.value()));
        }
        String unit = sport == null ? metric.unit() : Cadence.unitFor(sport).code();
        return new TelemetrySeries(metric.column(), unit, offsets, values);
    }

    /**
     * The series a watch writes to the phone in blocks of minutes. Kept from 17/12 to 21/12 as one point per block: sparse,
     * where a sensor read through the phone fills most rows.
     */
    private static final java.util.Set<TelemetryMetric> FROM_BLOCKS = java.util.EnumSet.of(TelemetryMetric.SPEED,
            TelemetryMetric.PACE, TelemetryMetric.CADENCE, TelemetryMetric.POWER);

    /** Whether fewer than half of the rows hold a reading. */
    static boolean sparse(List<TelemetryQueryRepository.Sample> samples) {
        long read = samples.stream().filter(sample -> sample.value() != null).count();
        return read * 2 < samples.size();
    }

    /**
     * A series read on fewer than half of the workout's rows keeps only its readings (13/12): a watch's heart rate in the
     * phone's store comes now and then, between the rows of the distance, and drawn with the gaps it was dots nobody
     * could see - the thinning took the gaps as zeros and kept them over the readings. A series read on most rows keeps
     * its gaps, which are a pause or a sensor that dropped out. A series with one reading is no line and comes back empty,
     * so the page drops its box (17/12: Garmin writes a run's distance to the phone's store as one block, and the pace
     * chart was an empty frame).
     */
    static List<TelemetryQueryRepository.Sample> onlyReadingsWhenSparse(List<TelemetryQueryRepository.Sample> samples) {
        List<TelemetryQueryRepository.Sample> read = samples.stream().filter(sample -> sample.value() != null).toList();
        if (read.size() < 2) {
            return List.of();
        }
        return read.size() * 2 < samples.size() ? read : samples;
    }

    /**
     * The pace with every second slower than {@link #SLOWEST_PACE_S_KM} turned into a gap, the way a
     * second standing still already is.
     *
     * <p>A run with repeats, 25/09: in one recovery the line climbed to 60:00 and the run was
     * flattened at the foot of the chart - <i>«i picchi di questo tipo che incasinano il grafico vanno
     * ignorati, non so da dove esca visto che garmin non lo ha rilevato»</i>. Standing, the watch had
     * written about three tenths of a metre a second instead of zero, and a pace is a thousand divided
     * by the speed: 59:31. Under a tenth no pace is computed (the gap of the other recoveries); over it
     * one is, and the check on impossible values lets through up to an hour a kilometre.
     *
     * <p>Here and not when the samples are written: the runs already stored have their spikes too,
     * and nothing but the chart reads the pace second by second. Before the thinning, which would
     * otherwise keep the spike as the most striking point of its stretch.
     */
    static List<TelemetryQueryRepository.Sample> withoutStandingPaces(List<TelemetryQueryRepository.Sample> samples) {
        return samples.stream()
                .map(sample -> sample.value() != null && sample.value() > SLOWEST_PACE_S_KM
                        ? new TelemetryQueryRepository.Sample(sample.offsetSeconds(), null)
                        : sample)
                .toList();
    }
}
