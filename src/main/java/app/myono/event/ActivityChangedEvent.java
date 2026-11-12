package app.myono.event;

import java.util.UUID;

/**
 * Published when an existing canonical workout is rebuilt from a changed set of providers.
 *
 * <p>This is deliberately neither an import nor a removal. Reusing the import event would make
 * {@code PlannedSessionService} mark a plan as completed merely because a provider was detached;
 * reusing the removal event would unlink a plan from an activity that still exists. Consumers that
 * cache or narrate metrics listen to this event, while lifecycle consumers do not.
 */
public record ActivityChangedEvent(UUID userId, UUID activityId) {
}

