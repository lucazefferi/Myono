package app.koraei.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import app.koraei.event.ActivityImportedEvent;
import app.koraei.model.DashboardBox;

/**
 * Tells the dashboard's advice that the thing it is about has changed.
 *
 * <p>A workout landing is the event that matters most: the athlete finishes a run, opens the
 * application, and the coach should be talking about that run rather than about the one before it.
 * Everything else on the page already updates itself from the database; only the advice is written
 * text that has to be told.
 *
 * <p>It marks rather than rewrites. The completion is spent by the page, on the next visit — same
 * result for anybody who looks, nothing at all for a workout that is synced while its owner is
 * asleep. See {@link DashboardCommentService}.
 *
 * <p>Its own class rather than another method on the import services, so that "which boxes does a
 * workout invalidate" is written down in one place instead of being a line somebody has to
 * remember to copy into the next importer.
 */
@Component
public class BoxAdviceFreshness {

    private static final Logger log = LoggerFactory.getLogger(BoxAdviceFreshness.class);

    /**
     * What a new workout makes out of date.
     *
     * <p>The last session, obviously. The schedules too, because "workouts logged in the app" is
     * one of the figures that card's advice is built on.
     *
     * <p>Not the load tiles and not the volume chart, on purpose. Those are a seven-day average and
     * an eight-week shape: one run barely moves either, and rewriting them per workout would spend
     * two more completions to say the same sentence. They refresh on their own clock — daily and
     * weekly — which is what {@link DashboardBox.Refresh} is for.
     */
    private static final DashboardBox[] INVALIDATED_BY_A_WORKOUT = {
        DashboardBox.LAST_SESSION, DashboardBox.PLANS
    };

    private final DashboardCommentService advice;

    public BoxAdviceFreshness(DashboardCommentService advice) {
        this.advice = advice;
    }

    @EventListener
    public void onActivityImported(ActivityImportedEvent event) {
        advice.markStale(event.userId(), INVALIDATED_BY_A_WORKOUT);
        log.debug("Box advice marked stale for user {} after activity {}",
                event.userId(), event.activityId());
    }
}
