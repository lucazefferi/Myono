package app.hybrx.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import app.hybrx.dto.WeightTrend;

/**
 * What the coach is told about the scales, in one place because more than one surface says it.
 *
 * <p>Davide asked for the weight to be tracked over time and for the coach and the nutrition card
 * both to take it into account. The second half is the point: "78 kg" is a fact the athlete already
 * has, and "78 kg, down 1,2 in a month, target 74" is what changes the advice about a heavy training
 * week or about the size of dinner.
 *
 * <p>The rule underneath it is written before it is needed, because the failure is predictable: a
 * model handed a loss and a target will congratulate or chase, and a week's noise is not a trend to
 * act on. Body weight moves a kilo with salt, water and the hour of the measurement.
 *
 * <p>Shared with {@link TrainingWeekPosition} in shape and in reasoning: an arithmetic fact this
 * application can state exactly, stated once, rather than left to be inferred separately by each
 * prompt that needs it.
 */
final class WeightTrendPrompt {

    private WeightTrendPrompt() {
    }

    static void appendTo(StringBuilder text, WeightTrend trend) {
        if (!trend.exists()) {
            text.append("- Weight over time: never weighed in here, so you cannot say whether it is")
                    .append(" moving. If a recommendation would depend on that, say what recording")
                    .append(" a weekly weight would let you tell them.\n");
            return;
        }
        text.append("- Weight on ").append(trend.on()).append(": ").append(trend.weightKg())
                .append(" kg, from ").append(trend.readings()).append(" reading(s) on file\n");
        if (trend.overWeek() != null) {
            text.append("  - over the last 7 days: ").append(signed(trend.overWeek()))
                    .append(" kg\n");
        }
        if (trend.overMonth() != null) {
            text.append("  - over the last 30 days: ").append(signed(trend.overMonth()))
                    .append(" kg\n");
        }
        if (trend.overSixMonths() != null) {
            text.append("  - over the last ").append(LongMemory.DAYS).append(" days: ")
                    .append(signed(trend.overSixMonths())).append(" kg\n");
        }
        if (trend.hasTarget()) {
            // La distanza la scrive il server, con il verso (04/10): «sei a soli 0,5 kg dal tuo obiettivo di 78
            // kg» a chi pesava 80, perche' la sottrazione la faceva il modello e l'unico «0.5 kg» vicino era la
            // soglia del rumore qui sotto (TheCoachIsToldHowFarTheTargetIsTest).
            text.append("  - their own target: ").append(trend.targetKg()).append(" kg, ")
                    .append(distanceTo(trend)).append("\n");
        }
        text.append("  - READ THE MONTH, NOT THE DAY. Body weight swings a kilo with salt, water and")
                .append(" the hour it was measured, so a change of less than half a kilo over a week is noise")
                .append(" and must not be called progress or a problem. Every figure here is computed by the")
                .append(" server: quote the distance to the target as written here, never work it out. Never")
                .append(" tell them to weigh themselves more often, never comment on their body, and if they")
                .append(" are moving away from a target say what to change, not that they have failed.\n");
    }

    /**
     * How far the target is and which way, as the coach should say it: within a tenth of a kilo it is reached,
     * which is the scales' own resolution ({@link WeightTrend#directionOf}).
     */
    private static String distanceTo(WeightTrend trend) {
        BigDecimal distance = trend.toTarget().setScale(1, RoundingMode.HALF_UP);
        if (distance.compareTo(new BigDecimal("0.1")) <= 0) {
            return "already reached";
        }
        String way = trend.weightKg().compareTo(trend.targetKg()) > 0 ? "to lose" : "to gain";
        return distance.toPlainString() + " kg " + way + " to reach it";
    }

    /** A change with its sign, so "+0.4" and "-1.2" read as directions rather than as amounts. */
    private static String signed(BigDecimal change) {
        BigDecimal rounded = change.setScale(1, RoundingMode.HALF_UP);
        return rounded.signum() > 0 ? "+" + rounded.toPlainString() : rounded.toPlainString();
    }
}
