package app.myono.event;

import java.util.List;
import java.util.UUID;

/**
 * Published when a workout is removed from an athlete's history.
 *
 * <p>The counterpart of {@link ActivityImportedEvent}, and it has to be its own event rather than a
 * reuse of that one. Two listeners already react to an import: the dashboard cache, which only needs
 * to know whose figures changed, and the planned-session fulfilment, which marks a session for that
 * day as done. Announcing a deletion as an import would have that second listener tick a planned
 * session off because a workout was deleted — precisely backwards.
 *
 * <p>Reported from production, and the reason this exists: an athlete logged a gym workout, watched
 * the week go to 2 / 2, deleted it, and the tile still said 2 / 2. The row was gone from the database
 * the whole time; the cached summary was not. Adding a workout announced itself and removing one did
 * not, so the two halves of the same story disagreed for fifteen minutes.
 *
 * <p>Several at once when a whole source goes (scan, giro 4, S-196): withdrawing the consent to the
 * phone's workouts announced them one by one, and each announcement was a query of its own - a
 * thousand workouts, a thousand lookups for the sessions they had closed. One event with the list - a
 * thousand at most, the slice {@code ActivityService.deleteAllFromSource} deletes - is one lookup.
 *
 * @param userId      whose history changed — the cache key that needs evicting
 * @param activityIds the workouts that were removed, so a listener can tell whether one was the one
 *                    it had recorded against something of its own
 */
public record ActivityRemovedEvent(UUID userId, List<UUID> activityIds) {

    public ActivityRemovedEvent {
        activityIds = List.copyOf(activityIds);
    }

    /** One workout, which is every deletion but the withdrawal of a whole source. */
    public ActivityRemovedEvent(UUID userId, UUID activityId) {
        this(userId, List.of(activityId));
    }
}
