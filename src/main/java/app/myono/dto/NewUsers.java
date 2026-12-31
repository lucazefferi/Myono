package app.myono.dto;

import java.time.Instant;

/**
 * The accounts an admin has not said «OK, li ho visti» to (31/12): how many, and the latest one. Drawn as the dot of the side
 * menu and the notice in the chat; never stored as a message, so the coach never reads another person's name.
 *
 * @param phone the phone said at sign-up, {@code IPHONE} or {@code ANDROID}, or null
 */
public record NewUsers(long count, String name, String phone, Instant at) {

    public static final NewUsers NONE = new NewUsers(0, null, null, null);

    public boolean any() {
        return count > 0;
    }
}
