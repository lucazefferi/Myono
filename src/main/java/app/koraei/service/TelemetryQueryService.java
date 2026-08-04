package app.koraei.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.koraei.dto.TelemetrySeries;
import app.koraei.model.TelemetryMetric;
import app.koraei.repository.TelemetryQueryRepository;
import app.koraei.util.Downsampler;

/**
 * Serves the chart data for one activity (RF-08, spec §8.6).
 *
 * <p>Two things keep this fast. The series is thinned to at most {@link #MAX_POINTS} points before
 * it leaves the server, so the response stays well under the 150 KB budget however long the
 * workout was. And the result is cached: a past activity's telemetry cannot change, which makes it
 * the ideal thing to cache — expensive to produce, permanently valid, small once thinned.
 */
@Service
public class TelemetryQueryService {

    /**
     * Points per series. Roughly the pixel width of a full-screen chart, so anything beyond this
     * would be detail the screen cannot show.
     */
    public static final int MAX_POINTS = 1_200;

    private final TelemetryQueryRepository telemetry;
    private final ActivityService activities;

    public TelemetryQueryService(TelemetryQueryRepository telemetry, ActivityService activities) {
        this.telemetry = telemetry;
        this.activities = activities;
    }

    /**
     * Whether the second-by-second detail for this activity is still stored.
     *
     * <p>False for anything older than the retention window (migration V5). The page uses it to
     * explain the absence instead of drawing an empty chart card — and to point the athlete at
     * their export, where the original {@code .FIT} still holds every reading.
     *
     * <p>Deliberately not cached: it is one indexed EXISTS, and a cached "yes" that outlived the
     * retention job would promise a chart the page cannot draw.
     */
    @Transactional(readOnly = true)
    public boolean hasDetailedData(UUID activityId, UUID userId) {
        return telemetry.hasSamples(activityId, userId);
    }

    /**
     * Reads and thins one metric.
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
     * @throws app.koraei.exception.NotFoundException if the activity is not the caller's
     */
    @Cacheable(value = "activityTelemetry", key = "#userId + ':' + #activityId + ':' + #metric")
    @Transactional(readOnly = true)
    public TelemetrySeries series(UUID activityId, UUID userId, TelemetryMetric metric) {
        activities.requireOwned(activityId, userId);

        List<TelemetryQueryRepository.Sample> samples = telemetry.readSeries(activityId, userId, metric);
        List<TelemetryQueryRepository.Sample> thinned = Downsampler.largestTriangleThreeBuckets(
                samples,
                MAX_POINTS,
                TelemetryQueryRepository.Sample::offsetSeconds,
                // Gaps count as zero for the shape calculation only; the null itself is preserved
                // below so the chart draws a break rather than a dive to the axis.
                s -> s.value() == null ? 0 : s.value());

        List<Integer> offsets = new ArrayList<>(thinned.size());
        List<Double> values = new ArrayList<>(thinned.size());
        for (var sample : thinned) {
            offsets.add(sample.offsetSeconds());
            values.add(sample.value());
        }
        return new TelemetrySeries(metric.column(), metric.unit(), offsets, values);
    }
}
