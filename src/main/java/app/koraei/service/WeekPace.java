package app.koraei.service;

/**
 * Whether a week is on track, merely unplanned, or genuinely late.
 *
 * <p>Three states, and the middle one is the whole reason this type exists. The coach used to be
 * handed a percentage and left to judge: given "0 of 25 km" it wrote <i>"sei in ritardo sulla corsa
 * e questo potrebbe costarti nel lungo periodo"</i> to an athlete who had trained that morning, on a
 * Monday. He replied: <i>"come faccio ad essere in ritardo alla corsa se è lunedì?"</i> He cannot.
 * On day one of seven nothing has happened yet by definition, and a week that has not happened is
 * not a week you are behind on.
 *
 * <p>The distinction is arithmetic, so it belongs in code rather than in a rule the model is asked
 * to remember: <b>does what is still missing fit in the days that remain?</b> If it does, the gap is
 * something to put in the agenda. If it does not, that — and only that — is being behind.
 *
 * <p>Counted in disciplines rather than in kilometres on purpose. Twenty-five kilometres owed means
 * nothing on its own; "running has nothing booked" is one thing to schedule, and it needs one of the
 * days that are left. Two disciplines with nothing booked need two.
 */
enum WeekPace {

    /** Everything the week still owes is already written down. Nothing to chase. */
    COVERED,

    /**
     * Something has nothing booked against it, and there is still room for it.
     *
     * <p>The ordinary state of a Monday, and of most days. It is not a failure and must not be
     * described as one — the useful answer is a day to do it on.
     */
    NOT_PLANNED,

    /**
     * What is left cannot fit in the days that remain.
     *
     * <p>The only state in which "in ritardo" is true. Reachable on a Saturday with three sessions
     * outstanding; unreachable on a Monday, which is the point.
     */
    BEHIND;

    /**
     * Reads the week.
     *
     * @param disciplinesNotCovered how many disciplines still owe something that is not booked
     * @param daysLeft              days remaining in the week, today included
     */
    static WeekPace of(int disciplinesNotCovered, int daysLeft) {
        if (disciplinesNotCovered <= 0) {
            return COVERED;
        }
        // Equal fits: two disciplines and two days left is one each, which is tight and possible.
        // Calling that "behind" would be the same mistake in a smaller size.
        return disciplinesNotCovered <= daysLeft ? NOT_PLANNED : BEHIND;
    }

    /** Whether the coach may use the word "behind" at all. */
    boolean isLate() {
        return this == BEHIND;
    }
}
