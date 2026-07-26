package app.koraei.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import app.koraei.event.ActivityImportedEvent;

/**
 * Refreshes an athlete's dashboard as soon as an import finishes.
 *
 * <p>Listening to the event rather than calling the cache from the importer keeps the two sides
 * unaware of each other (spec §4.4): the importer announces what happened, whoever cares reacts.
 * Without this the athlete could upload a workout and still see yesterday's numbers for up to
 * fifteen minutes — technically correct caching, obviously broken product.
 */
@Component
public class ImportCacheInvalidator {

    private static final Logger log = LoggerFactory.getLogger(ImportCacheInvalidator.class);

    private final DashboardService dashboard;

    public ImportCacheInvalidator(DashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @EventListener
    public void onActivityImported(ActivityImportedEvent event) {
        dashboard.invalidate(event.userId());
        log.debug("Dashboard cache cleared for user {} after import", event.userId());
    }
}
