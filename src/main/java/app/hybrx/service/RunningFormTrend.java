package app.hybrx.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import app.hybrx.dto.Cadence;
import app.hybrx.repository.ActivityQueryRepository;

/**
 * The athlete's recent cadence and stride, written out for the coach.
 *
 * <p>Reported from production with two screenshots. The headline card said <i>"una cadenza di corsa
 * che è al limite inferiore"</i> and told him to keep it between 170 and 180; the chat, asked directly,
 * read the last run and answered 172 steps per minute — <i>"nella norma"</i>. Two parts of the same
 * application disagreeing about the same number, on the same evening. Davide: <i>"continua a parlarmi
 * di cadenza media bassa ma negli ultimi allenamenti era molto meglio, deve verificare a OGNI
 * allenamento TUTTI i dati disponibili e adeguarsi"</i>.
 *
 * <p>The chat was right because it had a tool that reads the workout. The card was wrong because its
 * prompt contained no cadence at all — only the athlete's stored notes, one of which said the cadence
 * was low, written back when this application halved every cadence it was given. A note is dated and
 * permanent; a measurement is current and was absent. So the card had nothing to correct itself with.
 *
 * <p>This is that correction: the last few runs, each with the figure the athlete would recognise, in
 * front of every section rather than one. A coach given both cannot claim the cadence is low while
 * four runs at 172 sit above the claim.
 *
 * <p><b>Newest first, dated, and never averaged.</b> An average is what produced the complaint — one
 * bad run from March drags a mean down for a year, and "average cadence" is exactly the phrase the
 * card used. Individual runs with their dates let the coach see a direction, which is what "negli
 * ultimi allenamenti era molto meglio" means.
 */
final class RunningFormTrend {

    /**
     * How many runs are shown.
     *
     * <p>Four, because it is enough to show a direction and short enough that the coach reads them
     * rather than summarising them. It is also about a fortnight for most people, which is the span
     * over which a cadence change is real rather than a good day.
     */
    static final int SESSIONS = 4;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;

    private RunningFormTrend() {
    }

    /**
     * Appends the block, or nothing at all when there is nothing measured.
     *
     * <p>Silence rather than "no cadence recorded": a section saying the figure is missing is an
     * invitation to talk about the missing figure, and the coach has plenty to say without it.
     *
     * @param runs the athlete's recent runs, newest first, cadence per leg as the device stored it
     * @param zone the athlete's own zone, so the dates are the ones they would name
     */
    static void appendTo(StringBuilder text, List<ActivityQueryRepository.RunningForm> runs,
            ZoneId zone) {

        if (runs == null || runs.isEmpty()) {
            return;
        }
        text.append("\nMEASURED RUNNING FORM, newest first. These are the athlete's own runs and"
                + " they are current: where a note below says something different about cadence or"
                + " stride, these figures are what is true now.\n");

        for (ActivityQueryRepository.RunningForm run : runs) {
            Integer steps = Cadence.stepsPerMinute(run.avgCadence());
            if (steps == null) {
                continue;
            }
            text.append("- ").append(DAY.format(run.startedAt().atZone(zone)))
                    .append(": ").append(steps).append(" steps per minute");

            Double stride = RunningForm.strideMetres(
                    steps, run.distanceMeters(), run.durationSeconds());
            if (stride != null) {
                text.append(", stride ").append(RunningForm.strideLabel(stride)).append(" m");
            }
            text.append('\n');
        }
        appendVerdict(text, runs);
    }

    /**
     * Where those figures stand against the range, worked out here rather than by the model.
     *
     * <p>The same reasoning as everywhere else in this prompt: a model handed four numbers and a range
     * will sometimes decide they are low, and the athlete reads a verdict the figures do not support.
     * The comparison is arithmetic, so it is done in arithmetic and the model is told the answer.
     *
     * <p>170 is the bottom of the usual target the rules already name. "At or above" it is not a
     * problem to solve, and saying so plainly is what stops the coach reaching for the old note.
     */
    private static void appendVerdict(
            StringBuilder text, List<ActivityQueryRepository.RunningForm> runs) {

        List<Integer> steps = runs.stream()
                .map(run -> Cadence.stepsPerMinute(run.avgCadence()))
                .filter(java.util.Objects::nonNull)
                .toList();
        if (steps.isEmpty()) {
            return;
        }
        int lowest = steps.stream().mapToInt(Integer::intValue).min().orElse(0);
        int newest = steps.get(0);

        if (lowest >= TARGET_FLOOR) {
            text.append("- VERDICT: every run listed is at or above ").append(TARGET_FLOOR)
                    .append(" steps per minute, which is inside the usual range. The athlete's"
                            + " cadence is NOT low and you may not say that it is.\n");
        } else if (newest >= TARGET_FLOOR) {
            text.append("- VERDICT: the most recent run is at or above ").append(TARGET_FLOOR)
                    .append(" steps per minute, inside the usual range, though an earlier one was"
                            + " below it. Cadence is improving, not a current problem.\n");
        } else {
            text.append("- VERDICT: the most recent run is below ").append(TARGET_FLOOR)
                    .append(" steps per minute, which is under the usual range.\n");
        }
    }

    /** The bottom of the 170-180 range the rules name, in one place so the two cannot drift. */
    private static final int TARGET_FLOOR = 170;
}
