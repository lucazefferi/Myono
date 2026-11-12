package app.myono.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import app.myono.dto.TelemetrySeries;
import app.myono.model.TelemetryMetric;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.TelemetryQueryService;

/**
 * Chart data for one activity (RF-08).
 *
 * <p>JSON from the start, even though only our own page calls it today: the dynamic parts of the
 * app are born as REST endpoints so a separate frontend later starts from a contract already
 * proven in production (spec §4.6).
 */
@RestController
@RequestMapping("/api/activities")
public class TelemetryRestController {

    /**
     * Metrics per request, to keep one call from asking for everything at once. The workout page asks
     * for all its charts in one call, and a seventh would be dropped without a word:
     * {@code EveryChartOnTheWorkoutPageIsServedTest} keeps the page under it. Nine since 14/10: the page has eight
     * charts, with the three of the running dynamics.
     */
    public static final int MAX_METRICS = 9;

    private final TelemetryQueryService telemetry;
    private final CurrentUserProvider currentUserProvider;

    public TelemetryRestController(TelemetryQueryService telemetry, CurrentUserProvider currentUserProvider) {
        this.telemetry = telemetry;
        this.currentUserProvider = currentUserProvider;
    }

    /**
     * @param metrics comma-separated column names, e.g. {@code hr,pace_s_km}
     * @return one series per requested metric, each already thinned for display
     */
    @GetMapping("/{id}/telemetry")
    public ResponseEntity<List<TelemetrySeries>> telemetry(
            @PathVariable UUID id, @RequestParam(defaultValue = "hr") String metrics) {

        CurrentUser user = currentUserProvider.get();

        // Unknown names are dropped rather than rejected: a future frontend asking for a metric
        // this version does not have should get the rest, not an error page. Anything that
        // survives this filter is on the repository's allow-list, so no caller-supplied text ever
        // reaches the SQL.
        List<TelemetryMetric> requested = java.util.Arrays.stream(metrics.split(","))
                .map(TelemetryMetric::fromCode)
                .flatMap(java.util.Optional::stream)
                .distinct()
                .limit(MAX_METRICS)
                .toList();

        if (requested.isEmpty()) {
            return ResponseEntity.badRequest().build();
        }

        List<TelemetrySeries> series = new ArrayList<>(requested.size());
        for (TelemetryMetric metric : requested) {
            series.add(telemetry.series(id, user.id(), metric));
        }
        return ResponseEntity.ok(series);
    }
}
