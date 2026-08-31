package app.hybrx.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Where an address stands with the closed beta.
 *
 * <p>Three answers and no fourth: has asked, may register, was turned down. An address with no row
 * at all is the fourth case and it does not need a name — it is simply not known, and it is what
 * every address is before somebody types it.
 *
 * <p>A closed enum for the same reason as {@link Theme} and {@link Accent}: the value comes back out
 * of the database and decides whether an account can be created. Validated against a fixed set, a
 * row edited by hand into something unexpected can only fall back to "not allowed" — the safe
 * direction, and the one that cannot be reached by writing a clever string into the column.
 */
public enum BetaAccessStatus {

    /** Asked for access and is waiting for an answer. */
    REQUESTED,

    /** May open an account. The only value the gate lets through. */
    ALLOWED,

    /** Asked and was turned down. Kept rather than deleted so the same address is not asked twice. */
    REFUSED;

    /**
     * Parses a value read from the database; empty when unrecognised.
     *
     * <p>Never falls back to a default, unlike the appearance enums. There is no safe default here:
     * guessing ALLOWED would open the door on a typo, and guessing REQUESTED would silently lose a
     * decision somebody made. The caller treats "unreadable" as "not allowed" and says so in the log.
     */
    public static Optional<BetaAccessStatus> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(status -> status.name().equals(trimmed)).findFirst();
    }
}
