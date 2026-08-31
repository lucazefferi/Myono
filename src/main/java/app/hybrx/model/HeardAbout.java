package app.hybrx.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * How somebody asking for access came to hear about Hybrx.
 *
 * <p>A closed set and not a free-text box, and that is a security decision as much as a product one.
 * Free text typed by anonymous visitors is text that has to be escaped everywhere it is ever shown,
 * that can start with {@code =} and become a formula the day the table is exported to a spreadsheet,
 * and that can carry a newline into an email header if the notification is ever assembled carelessly.
 * Six values validated against this enum carry none of those risks and answer the question just as
 * well. Anyone who wants to say more has the optional free line beside it, which is stored and shown
 * to nobody but us.
 *
 * <p>{@link #UNSPECIFIED} is what an absent or unrecognised answer becomes. Not being told is a
 * normal outcome for an optional question — it is not an error and it does not refuse a request.
 */
public enum HeardAbout {

    /** Not answered, or answered with something that is not one of these. */
    UNSPECIFIED,

    /** Somebody told them: the answer we most want to be able to count. */
    WORD_OF_MOUTH,

    INSTAGRAM,

    STRAVA,

    /** Found it by searching. */
    SEARCH,

    /** At a race or an event. */
    EVENT,

    /** Somewhere else, usually with a line in the note beside it. */
    OTHER;

    /** The message-key suffix for this answer's label, lowercase by convention with the bundles. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Parses a value arriving from the form; anything unrecognised becomes {@link #UNSPECIFIED}.
     *
     * <p>Falling back rather than refusing, unlike {@link BetaAccessStatus}: this answer decides
     * nothing about access, so a request must never be lost over it.
     */
    public static HeardAbout fromIdOrUnspecified(String id) {
        if (id == null || id.isBlank()) {
            return UNSPECIFIED;
        }
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(value -> value.name().equals(trimmed))
                .findFirst().orElse(UNSPECIFIED);
    }
}
