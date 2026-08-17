package app.koraei.dto;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/**
 * One logged set: what the template said, and what actually happened.
 *
 * @param plannedReps the reps snapshotted from the template when the workout started
 * @param reps        what the athlete actually did, editable in real time on the tracker
 */
public record WorkoutSetLogView(UUID id, short position,
        String plannedReps, BigDecimal plannedWeightKg, Short plannedRestSeconds,
        String reps, BigDecimal weightKg, Short restSeconds, boolean completed) {

    /** "8 × 10 kg" for the plan column. */
    public String describePlanned() {
        return SetDescription.of(plannedReps, plannedWeightKg);
    }

    /** "8 × 10 kg" for what was actually logged. */
    public String describeActual() {
        return SetDescription.of(reps, weightKg);
    }

    /**
     * The weight as a number input should show it: "30", not "30,00".
     *
     * <p>Reported from a phone. The column is {@code NUMERIC(6,2)}, so the value arrives as 30.00,
     * and a 72px field on a 390px screen shows "30,0(" — a figure clipped mid-digit, which reads as
     * a rendering fault and makes the athlete wonder what the real value is. Two decimal places
     * exist for 17.5 kg dumbbells, not to be printed on round numbers.
     */
    public String weightForInput() {
        return weightKg == null ? null : weightKg.stripTrailingZeros().toPlainString();
    }

    /** Whether this set was actually done differently from what the template said. */
    public boolean isDeviated() {
        return !Objects.equals(reps, plannedReps)
                || !equalWeight(weightKg, plannedWeightKg)
                || !Objects.equals(restSeconds, plannedRestSeconds);
    }

    private static boolean equalWeight(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return a == b;
        }
        return a.compareTo(b) == 0;
    }
}
