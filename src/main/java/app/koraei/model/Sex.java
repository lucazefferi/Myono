package app.koraei.model;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Biological sex, asked because the arithmetic needs it.
 *
 * <p>Not a demographic field and not identity: it is an input to two formulas that give visibly wrong
 * answers without it. Resting metabolism differs by 166 kcal a day between the male and female
 * Mifflin-St Jeor constants — larger than the meal an athlete would skip to hit a target — and the
 * Navy body-fat estimate uses a different equation for each, not a different constant.
 *
 * <p>Two values, because those are the two the formulas have. An athlete for whom neither is right
 * can leave it unset: the estimates then fall back to the sex-neutral midpoint, which is what this
 * application did for everybody until now, and no number that cannot be computed honestly is shown.
 */
public enum Sex {

    MALE("male"),
    FEMALE("female");

    private final String id;

    Sex(String id) {
        this.id = id;
    }

    /** The value stored in the database and posted by the form. */
    public String id() {
        return id;
    }

    /** The message key suffix, derived rather than typed twice. */
    public String messageSuffix() {
        return id;
    }

    /** Parses untrusted input; empty when unrecognised, including when nothing was chosen. */
    public static Optional<Sex> fromId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        String trimmed = id.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(sex -> sex.id.equals(trimmed)).findFirst();
    }
}
