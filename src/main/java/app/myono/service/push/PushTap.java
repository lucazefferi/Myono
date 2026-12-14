package app.myono.service.push;

import java.util.UUID;

/**
 * What a tap on a notification opens (14/12): the chat, a workout of the athlete's, or «Notifiche». Only a word and a
 * workout's id travel with the notification; the app builds the address on its own trusted origin and checks the id is a
 * UUID, so a notification never carries an address.
 */
public record PushTap(String kind, String target) {

    public static final PushTap CHAT = new PushTap("chat", "");

    /** A flame: the tap opens the workout that received it. */
    public static PushTap flame(UUID activityId) {
        return new PushTap("flame", activityId.toString());
    }

    /** A new follower: the tap opens «Notifiche». */
    public static final PushTap FOLLOW = new PushTap("follow", "");
}
