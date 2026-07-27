package app.koraei.dto;

import java.math.BigDecimal;

/**
 * "8 × 10 kg" — or whichever half of it exists.
 *
 * <p>Shared by every view that shows a set's reps and weight together — the template's own sets,
 * and a workout log's planned and actual columns — because the interesting part is what happens
 * when a piece is missing, and each view deciding that separately is how one of them ends up
 * printing a stray "×".
 */
final class SetDescription {

    private SetDescription() {
    }

    static String of(String reps, BigDecimal weightKg) {
        String weight = weightKg == null ? null : weightKg.stripTrailingZeros().toPlainString() + " kg";
        if (reps != null && weight != null) {
            return reps + " × " + weight;
        }
        return reps != null ? reps : weight;
    }
}
