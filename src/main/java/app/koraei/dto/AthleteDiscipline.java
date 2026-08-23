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
 * <p>It may also carry the discipline it shares a day with. "Faccio palestra e poi camminata sempre
 * nello stesso giorno": that is not a fact about one week, it is how somebody trains, so it belongs
 * beside the discipline rather than on the form that asks for a week. One arrow per row, and at most
 * one partner: the athlete declares "the walk goes on the gym day", and a table of pairs would let
 * the same statement be made twice in opposite directions.
 *
 * @param sport          which sport, from the one vocabulary the whole application uses
 * @param weeklyKm       weekly distance target, for distance sports only
 * @param weeklySessions weekly session target, for the others
 * @param sameDayAs      the discipline this one shares a day with, or null
 */
public record AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions,
        SportType sameDayAs) {

    /** Without a partner, which is every caller that has nothing to say about pairing. */
    public AthleteDiscipline(SportType sport, BigDecimal weeklyKm, Integer weeklySessions) {
        this(sport, weeklyKm, weeklySessions, null);
    }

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
