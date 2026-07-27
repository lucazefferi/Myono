package app.koraei.model;

import java.util.Locale;

/**
 * The one vocabulary of sports the application stores and translates.
 *
 * <p>Two importers feed the same column with names from two different worlds. The Garmin SDK
 * spells them {@code RUNNING}, {@code E_BIKING}, {@code FITNESS_EQUIPMENT} and about ninety more;
 * Strava spells them {@code Run}, {@code TrailRun}, {@code WeightTraining}, {@code VirtualRide}.
 * Both used to be written to the database verbatim, and the templates build a message key from
 * whatever is there — so anything outside the seven translated keys rendered literally as
 * {@code ??sport.weighttraining_it??} on the athlete's screen.
 *
 * <p>Strava made that visible, but the flaw was older: a rowing session from a Garmin watch would
 * have done the same. Normalising at both boundaries fixes the cause rather than the symptom, and
 * it matters beyond labels — the activity filter is built from the distinct values actually stored,
 * so two vocabularies would offer "Run" and "Running" as separate choices for the same thing.
 *
 * <p>An enum, not a string, so {@code SportTypeTest} can walk every value and fail the build if one
 * ever lacks a translation. That guarantee is worth more than a fallback that would quietly print
 * "Other" and let the gap live on unnoticed.
 */
public enum SportType {

    RUNNING,
    CYCLING,
    SWIMMING,
    WALKING,
    HIKING,
    /** Weights, and the gym work that goes with them. */
    STRENGTH,
    /** Structured training that is none of the above: classes, machines, generic workouts. */
    TRAINING,
    OTHER;

    /** The value written to {@code activities.sport_type}, and the suffix of its message key. */
    public String id() {
        return name();
    }

    /**
     * Maps whatever a provider called it onto our vocabulary.
     *
     * <p>Matching is on a stripped, upper-cased form, so {@code E_BIKING}, {@code EBikeRide} and
     * {@code e-bike ride} all land in the same place. Unknown values return {@link #OTHER} rather
     * than throwing: a new sport in someone's watch firmware must never fail an import.
     *
     * <p><b>Order matters.</b> {@code WeightTraining} contains "TRAINING", so the strength rules
     * have to be tested before the generic training one, or every gym session becomes "Training".
     */
    public static SportType normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return OTHER;
        }
        String token = raw.toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");

        if (token.contains("WEIGHT") || token.contains("STRENGTH") || token.contains("CROSSFIT")) {
            return STRENGTH;
        }
        if (token.contains("RUN")) {
            return RUNNING;
        }
        if (token.contains("RIDE") || token.contains("BIKING") || token.contains("BIKE")
                || token.contains("CYCL")) {
            return CYCLING;
        }
        if (token.contains("SWIM")) {
            return SWIMMING;
        }
        if (token.contains("WALK")) {
            return WALKING;
        }
        // "HIK" rather than "HIKING": Strava sends "Hike".
        if (token.contains("HIK")) {
            return HIKING;
        }
        if (token.contains("TRAINING") || token.contains("WORKOUT") || token.contains("FITNESS")) {
            return TRAINING;
        }
        return OTHER;
    }
}
