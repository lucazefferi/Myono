package app.myono.dto;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * A person as another athlete sees them: never the email, the body or anything of the training. {@code photoAt} is when
 * their profile picture last changed, in seconds, or null without one: it goes in the picture's address, so a new face
 * is fetched and an old one is not asked for again. {@code followers} counts who follows them among the active accounts,
 * shown beside the name (Luca, 13/12). {@code hidesWorkouts}: they keep their workouts from whoever does not follow them
 * (V290, 14/12).
 */
public record Person(UUID id, String code, String name, boolean iFollow, boolean followsMe,
        boolean iBlocked, Instant since, Long photoAt, int followers, boolean hidesWorkouts) {

    /** A person who shows their workouts to everybody, as every person did before V290. */
    public Person(UUID id, String code, String name, boolean iFollow, boolean followsMe, boolean iBlocked, Instant since,
            Long photoAt, int followers) {
        this(id, code, name, iFollow, followsMe, iBlocked, since, photoAt, followers, false);
    }

    /** The first letter of the name, for the round face of the row: a whole character, never half of one. */
    public String initial() {
        if (name == null || name.isBlank()) {
            return "?";
        }
        String trimmed = name.strip();
        return new String(Character.toChars(trimmed.codePointAt(0))).toUpperCase(Locale.ROOT);
    }
}
