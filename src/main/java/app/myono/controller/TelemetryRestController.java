package app.myono.controller;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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
import app.myono.util.RateLimiter;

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
     * charts, with the three of the running dynamics; ten since 13/12, with the slope.
     */
    public static final int MAX_METRICS = 10;

    /**
     * Letture dei grafici al minuto, per atleta (14/11). Una lettura sono fino a {@value #MAX_METRICS} query sulla tabella
     * dei campioni, la più grande del database, e senza un tetto uno script con la sessione la teneva occupata per tutti.
     * La pagina di un allenamento ne chiede una all'apertura: sessanta sono un allenamento aperto ogni secondo.
     */
    static final int READS_PER_MINUTE = 60;

    private final TelemetryQueryService telemetry;
    private final CurrentUserProvider currentUserProvider;
    private final RateLimiter rateLimiter;

    public TelemetryRestController(TelemetryQueryService telemetry, CurrentUserProvider currentUserProvider,
            RateLimiter rateLimiter) {
        this.telemetry = telemetry;
        this.currentUserProvider = currentUserProvider;
        this.rateLimiter = rateLimiter;
    }

    /**
     * @param metrics comma-separated column names, e.g. {@code hr,pace_s_km}
     * @return one series per requested metric, each already thinned for display
     */
    @GetMapping("/{id}/telemetry")
    public ResponseEntity<List<TelemetrySeries>> telemetry(
            @PathVariable UUID id, @RequestParam(defaultValue = "hr") String metrics) {

        CurrentUser user = currentUserProvider.get();
        if (!rateLimiter.tryConsumeFor(user.id(), "telemetry", READS_PER_MINUTE, Duration.ofMinutes(1))) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "60").build();
        }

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
