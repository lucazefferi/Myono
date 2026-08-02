package app.koraei.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import app.koraei.model.SportType;

/**
 * What the athlete still has to do this week, and which schedule is waiting.
 *
 * <p>The dashboard could say what happened, how the month went and what was eaten. It could not say
 * what to do next, which is the question people open a training app to ask — so the athlete read
 * four cards of figures and then decided for themselves, which is the one thing a coach is for.
 *
 * <p><b>Facts, not advice.</b> Everything here is arithmetic over what the athlete declared and what
 * they have actually recorded: three sessions promised, one done, two left. That distinction is
 * deliberate and it is what makes this card safe. Advice has to know about the dislocated collarbone
 * in their notes; "you have two of your three sessions left" is true either way, and the coach's own
 * sentence — which does read the notes — sits under the cards below as it already did.
 *
 * <p>No model call. "Which session is missing this week" is arithmetic, not an opinion, and paying a
 * provider to do subtraction would be both slower and less reliable than doing it.
 *
 * @param gaps        one per discipline the athlete declared a target for and has not yet met
 * @param plan        the gym schedule longest untouched, or null when there are none
 * @param restAdvised true when the week's load is well above the athlete's usual, in which case the
 *                    honest next session is none
 */
public record NextWorkout(List<Gap> gaps, PlanDue plan, boolean restAdvised) {

    /** Nothing to say: no targets set, everything already done, and no schedule waiting. */
    public boolean isEmpty() {
        return gaps.isEmpty() && plan == null && !restAdvised;
    }

    /**
     * How far short of one week's declared target the athlete is.
     *
     * <p>Exactly one of the two numbers is meaningful, decided by the sport: a runner's week is
     * kilometres, an evening in the gym is a session. Which one is not asked here — it is the same
     * rule {@link SportType#isDistanceBased()} applies everywhere else, so a swimmer cannot end up
     * being counted in sessions on this card and in kilometres on the next.
     *
     * @param sport        the discipline, for its own name and icon
     * @param kmLeft       kilometres still to run, for distance sports; null otherwise
     * @param sessionsLeft sessions still to do, for the others; null otherwise
     */
    public record Gap(SportType sport, BigDecimal kmLeft, Integer sessionsLeft) {

        /** The message-key suffix, so the template names no sport of its own. */
        public String messageSuffix() {
            return sport.name().toLowerCase(java.util.Locale.ROOT);
        }

        public boolean isDistance() {
            return kmLeft != null;
        }
    }

    /**
     * The schedule that has gone longest without being run.
     *
     * <p>Only one, and only the oldest. An athlete with four schedules does not want a list of four
     * on the dashboard — they want the one they are avoiding.
     *
     * @param id       so the card can carry the button that starts it
     * @param name     as the athlete named it
     * @param daysIdle days since it was last executed, or null when it never has been
     */
    public record PlanDue(UUID id, String name, Integer daysIdle) {

        /** Never run at all, which reads differently from "not for six days". */
        public boolean isUntouched() {
            return daysIdle == null;
        }
    }
}
