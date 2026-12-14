package app.myono.event;

import java.util.UUID;

/** Somebody started following the athlete (14/12): the athlete's phone is told after the commit. */
public record FollowStarted(UUID followedId, UUID followerId) {
}
