package app.hybrx.model;

import java.util.Arrays;
import java.util.Locale;

/**
 * Whether this athlete is paying, and therefore which set of AI limits applies to them.
 *
 * <p>Two states and nothing else, deliberately. The plans themselves — how many questions, how many
 * photographs, what a subscription costs — are not decided yet, and encoding a guess at them here
 * would mean an enum value per pricing idea and a migration every time one changed. What is needed
 * first is the distinction: <i>"per ora separa solo utente con abbonamento / utente senza
 * abbonamento, poi decidiamo i piani"</i>.
 *
 * <p><b>Nothing sets this yet.</b> Payments and subscriptions are placeholders in this application
 * and must not be presented as working, so {@link #PAID} is written by hand — exactly the way
 * {@link AccountStatus#ACTIVE} is written by hand while the beta is closed. When there is a payment
 * provider, the thing that changes is who writes the column, not what reads it.
 *
 * <p>An enum and a CHECK constraint rather than a boolean, for the reason {@link AccountStatus}
 * gives: the value comes back out of the database and decides what somebody is allowed to spend, so
 * an unrecognised value must fall to the closed side. {@link #FREE} is the closed side.
 */
public enum AthletePlan {

    /** No subscription. Where every account starts, and where anything unrecognised lands. */
    FREE,

    /** Paying. Written by hand until there is a payment provider to write it. */
    PAID;

    /** The value stored in {@code users.plan}, and the suffix of its message key. */
    public String id() {
        return name();
    }

    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean isPaying() {
        return this == PAID;
    }

    /**
     * Parses a value read from the database.
     *
     * <p>Falls back to {@link #FREE}, never to PAID, and the direction is the whole point: a row
     * edited by hand into something this application does not recognise must not hand out the
     * larger allowance. The same rule, and the same reason, as
     * {@link AccountStatus#fromIdOrPending}.
     */
    public static AthletePlan fromIdOrFree(String id) {
        if (id == null || id.isBlank()) {
            return FREE;
        }
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(plan -> plan.name().equals(trimmed))
                .findFirst().orElse(FREE);
    }
}
