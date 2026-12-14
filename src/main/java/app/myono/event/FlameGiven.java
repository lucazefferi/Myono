package app.myono.event;

import java.util.UUID;

/** A follower gave a flame to one of the owner's workouts (14/12): the owner's phone is told after the commit. */
public record FlameGiven(UUID ownerId, UUID giverId, UUID activityId) {
}
