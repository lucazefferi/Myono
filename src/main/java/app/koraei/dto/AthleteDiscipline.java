package app.koraei.dto;

import app.koraei.model.SportType;
import java.math.BigDecimal;

/**
 * One sport the athlete trains, with what they mean to do in a week.
 *
 * <p>Exactly one of the two targets is ever set, and which one is not a choice made here — it comes
 * from {@link SportType#isDistanceBased()}. A swimmer's target is a distance, someone lifting counts
 * evenings, and a single number would have meant storing "3" without recording whether it was
 * kilometres or sessions.
 *
 * <p>Both may also be null: saying "I run" without committing to a number is a perfectly ordinary
 * thing to want, and forcing a target would push people into inventing one.
 *
 * @param sport          which sport, from the one vocabulary the whole application uses
 * @param weeklyKm       weekly distance target, for distance sports only
 * @param weeklySessions weekly session target, for the others
 */
public record AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions) {

    /** True when the athlete set a target at all, in whichever unit fits this sport. */
    public boolean hasTarget() {
        return weeklyKm != null || weeklySessions != null;
    }

    /**
     * The target as one short string for the coach's prompt, or {@code null} when there is none.
     *
     * <p>The unit is spelled out rather than implied: a bare number in a prompt is exactly the kind
     * of thing a model will confidently misread as the wrong quantity.
     */
    public String describeTarget() {
        if (weeklyKm != null) {
            return weeklyKm.stripTrailingZeros().toPlainString() + " km/week";
        }
        if (weeklySessions != null) {
            return weeklySessions + " sessions/week";
        }
        return null;
    }
}
