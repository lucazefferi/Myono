package app.myono.dto;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * A person as another athlete sees them: never the email, the body or anything of the training. {@code photoAt} is when
 * their profile picture last changed, in seconds, or null without one: it goes in the picture's address, so a new face
 * is fetched and an old one is not asked for again.
 */
public record Person(UUID id, String code, String name, String handle, boolean iFollow, boolean followsMe,
        boolean iBlocked, Instant since, Long photoAt) {

    /** The first letter of the name, for the round face of the row: a whole character, never half of one. */
    public String initial() {
        if (name == null || name.isBlank()) {
            return handle == null ? "?" : handle.substring(0, 1).toUpperCase(Locale.ROOT);
        }
        String trimmed = name.strip();
        return new String(Character.toChars(trimmed.codePointAt(0))).toUpperCase(Locale.ROOT);
    }
}
