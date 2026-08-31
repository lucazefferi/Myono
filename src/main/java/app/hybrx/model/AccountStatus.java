package app.hybrx.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Whether an account may sign in.
 *
 * <p>Three states and not a boolean, and the difference is the answer each one deserves. "Has not
 * been activated yet" is somebody waiting for us; "we have suspended it" is somebody we have shut
 * out. A single {@code enabled} flag said both with one word, and the sign-in page could only ever
 * give one message to two very different people.
 *
 * <p>{@link #PENDING} is where every new account starts. While Hybrx is a closed beta somebody
 * writes ACTIVE by hand; when the confirmation email arrives, the link in that email writes it
 * instead. That is the whole difference between today and then — nothing around this has to change,
 * which is why the state is a column and not a second table of addresses.
 *
 * <p>A closed enum for the same reason as {@link Theme} and {@link Accent}: the value comes back out
 * of the database and decides whether somebody gets in. Anything unrecognised must not be a way in,
 * so it is read as {@link #PENDING} — the closed direction, not the open one.
 */
public enum AccountStatus {

    /** Registered, waiting to be activated. Cannot sign in. */
    PENDING,

    /** Activated. The only state that can sign in. */
    ACTIVE,

    /** Shut out deliberately. Cannot sign in, and it is not a mistake to be fixed by waiting. */
    SUSPENDED;

    /** The value stored in {@code users.account_status}. */
    public String id() {
        return name();
    }

    /** The message-key suffix for this state, lowercase by convention with the bundles. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean canSignIn() {
        return this == ACTIVE;
    }

    /**
     * Parses a value read from the database.
     *
     * <p>Falls back to {@link #PENDING} rather than to ACTIVE, and the direction is the whole point:
     * a row edited by hand into something this application does not recognise must leave the door
     * shut, never open it.
     */
    public static AccountStatus fromIdOrPending(String id) {
        if (id == null || id.isBlank()) {
            return PENDING;
        }
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(status -> status.name().equals(trimmed))
                .findFirst().orElse(PENDING);
    }

    /** Same parse, but saying so when the value was not one of ours. */
    public static Optional<AccountStatus> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(status -> status.name().equals(trimmed)).findFirst();
    }
}
