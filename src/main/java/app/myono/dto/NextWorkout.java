package app.myono.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import app.myono.model.SportType;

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
 * <p><b>And it is the only reading of the week on the page.</b> There were two, one under the seven
 * columns and one on this card, computed from different things and therefore free to disagree — as
 * they did, on screen, in the same card: <i>"hai saltato qualcosa, ma sei ancora in tempo"</i> above
 * <i>"la settimana e' completa"</i>. The one counting calendar rows was the wrong one, because a
 * week is not a set of rows that must each be ticked: it is a set of targets the athlete gave
 * themselves, and a run done on Wednesday instead of Tuesday met the target. So the verdict is
 * computed here, from these gaps, and printed once.
 *
 * @param gaps        one per discipline the athlete declared a target for and has not yet met
 * @param hasTargets  whether they declared any target at all. Without it an empty gap list would
 *                    mean two opposite things — the week is met, or there is no week to measure
 * @param plan        the gym schedule longest untouched, or null when there are none
 * @param restAdvised true when the week's load is well above the athlete's usual, in which case the
 *                    honest next session is none
 */
public record NextWorkout(List<Gap> gaps, boolean hasTargets, PlanDue plan, boolean restAdvised) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public NextWorkout {
        gaps = gaps == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(gaps));
    }

    /** Nothing to say: no targets set, everything already done, and no schedule waiting. */
    public boolean isEmpty() {
        return gaps.isEmpty() && plan == null && !restAdvised;
    }

    /**
     * Whether the page may say that nothing is planned this week: no target declared, and nothing on this week's seven days,
     * neither a session nor a marked date. The targets alone said it under a week full of sessions written by hand (23/12).
     *
     * @param shown the weeks on the page; when this one is not among them nothing is said
     */
    public boolean saysNothingPlanned(List<WeekAtAGlance> shown, LocalDate today) {
        return !hasTargets && shown != null && shown.stream().anyMatch(week -> week.weeksFrom(today) == 0
                && week.isEmpty() && week.days().stream().noneMatch(WeekAtAGlance.Day::hasEvent));
    }

    /**
     * The week's targets are all met.
     *
     * <p>Recomputed on every render from what has actually been recorded, which is what the athlete
     * asked for — <i>"che sia quella corretta, fornita dopo ogni allenamento"</i>. A workout that
     * lands closes the gap it fills, and this turns true the next time the page is drawn.
     */
    public boolean isWeekMet() {
        return hasTargets && gaps.isEmpty();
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
     * @param name     as the athlete named it
     * @param daysIdle days since it was last executed, or null when it never has been
     */
    public record PlanDue(String name, Integer daysIdle) {

        /** Never run at all, which reads differently from "not for six days". */
        public boolean isUntouched() {
            return daysIdle == null;
        }
    }
}
