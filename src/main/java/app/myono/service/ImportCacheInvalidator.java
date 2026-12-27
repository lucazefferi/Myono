package app.myono.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import app.myono.event.ActivityImportedEvent;
import app.myono.event.ActivityChangedEvent;
import app.myono.event.ActivityRemovedEvent;

/**
 * Refreshes an athlete's dashboard, and their year recap (27/12), whenever their history changes.
 *
 * <p>Listening to the event rather than calling the cache from the importer keeps the two sides
 * unaware of each other (spec §4.4): whoever changed the history announces it, whoever cares reacts.
 * Without this the athlete could upload a workout and still see yesterday's numbers for up to
 * fifteen minutes — technically correct caching, obviously broken product.
 *
 * <p>Both directions, and the second one was missing. Reported from production: a gym workout logged,
 * the week reading 2 / 2, the workout deleted, and the tile still reading 2 / 2. Adding a workout
 * evicted the cache and removing one did not, so a history the athlete had cleaned up went on being
 * counted. A cache is only as honest as the quietest write it hears about.
 */
@Component
public class ImportCacheInvalidator {

    private static final Logger log = LoggerFactory.getLogger(ImportCacheInvalidator.class);

    private final DashboardService dashboard;
    private final TelemetryQueryService charts;
    private final YearRecapService yearRecap;

    public ImportCacheInvalidator(DashboardService dashboard, TelemetryQueryService charts, YearRecapService yearRecap) {
        this.dashboard = dashboard;
        this.charts = charts;
        this.yearRecap = yearRecap;
    }

    @EventListener
    public void onActivityImported(ActivityImportedEvent event) {
        dashboard.invalidate(event.userId());
        yearRecap.forget(event.userId());
        log.debug("Dashboard cache cleared for user {} after import", event.userId());
    }

    @EventListener
    public void onActivityRemoved(ActivityRemovedEvent event) {
        dashboard.invalidate(event.userId());
        yearRecap.forget(event.userId());
        // And its charts, which stayed for a day after the rows had gone (scan S-137).
        event.activityIds().forEach(activityId -> charts.forget(event.userId(), activityId));
        log.debug("Dashboard cache cleared for user {} after a workout was removed", event.userId());
    }

    @EventListener
    public void onActivityChanged(ActivityChangedEvent event) {
        dashboard.invalidate(event.userId());
        yearRecap.forget(event.userId());
        log.debug("Dashboard cache cleared for user {} after activity sources changed", event.userId());
    }
}
