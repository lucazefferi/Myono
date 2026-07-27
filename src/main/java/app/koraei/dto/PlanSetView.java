package app.koraei.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One set as the page shows it.
 *
 * @param reps       text, not a number: "8-10", "max", "30s per side" are all real
 * @param weightKg   null when bodyweight, or when the athlete has not decided yet
 * @param completed  ticked during the workout
 */
public record PlanSetView(UUID id, short position, String reps, BigDecimal weightKg,
        Short restSeconds, boolean completed) {

    /**
     * "8 × 10 kg" — or whichever half of it exists.
     *
     * <p>Assembled here rather than in the template because the interesting part is what happens
     * when a piece is missing, and a view deciding that ends up printing a stray "×".
     */
    public String describe() {
        String weight = weightKg == null ? null : weightKg.stripTrailingZeros().toPlainString() + " kg";
        if (reps != null && weight != null) {
            return reps + " × " + weight;
        }
        return reps != null ? reps : weight;
    }
}
