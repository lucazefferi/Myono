package app.myono.service;

import app.myono.dto.PlanWishes.HardRun;
import app.myono.model.CyclePhase;
import app.myono.model.RaceGoal;
import app.myono.model.RunSession;
import java.util.List;

/**
 * Which running sessions a marathon or half week holds, and how each one grows from week to week: the session library
 * of the running guide (20/12). Until then {@link ProgrammeWriter} had one quality session per phase - the same
 * 6x1000 m for every week of the build - and an easy long run every Sunday. Luca: «piani troppo uguali e ripetitivi,
 * non c'è progressione né variazione, non sembra un piano di un coach vero».
 *
 * <p>Three rules, all from the guide (§6.4). <b>A ladder per session</b>: each kind climbs one rung each loading week
 * it is run. <b>A rotation per phase</b>: hills and fartlek in the base, threshold and intervals taking turns in the
 * build and the peak, a short reminder in the taper. <b>A deload holds the rung</b>: the last session again, with two
 * reps fewer. This class never reads the week's kilometres, so «less volume» changes the kilometres and nothing else.
 */
final class RaceSessions {

    private RaceSessions() {
    }

    /** Threshold, reps x minutes (the guide's cruise intervals, 20' to 40' of work). */
    private static final int[][] THRESHOLD = {{4, 5}, {3, 8}, {4, 7}, {3, 10}, {2, 15}, {3, 12}, {2, 20}};

    /**
     * Intervals at 5 km pace, reps x metres: the guide's 5 km ladder, longer reps rung after rung, with the work never
     * falling (3.2 to 6.4 km; the guide's 4x1200 and 3x1600 would take work off).
     */
    private static final int[][] INTERVALS = {{8, 400}, {6, 800}, {5, 1000}, {5, 1200}, {4, 1600}};

    /** Hills, 60" each. */
    private static final int[] HILLS = {6, 8, 8, 10, 10, 12};

    /** Fartlek, 1' fast and 1' easy. */
    private static final int[] FARTLEK = {6, 8, 10, 12};

    /** Strides after an easy run, 20" each. */
    private static final int[] STRIDES = {4, 6, 6, 8};

    /** The race-pace finish of a long run, in km: the guide's L3 ladder, and about 70% of it below 40 km a week. */
    private static final int[] FINISH_MARATHON = {6, 8, 10, 12, 14};
    private static final int[] FINISH_MARATHON_LIGHT = {4, 6, 7, 8, 10};
    private static final int[] FINISH_HALF = {3, 4, 5, 6, 8};
    private static final int[] FINISH_HALF_LIGHT = {2, 3, 4, 5, 6};

    /** Below this many kilometres a week the athlete gets the lighter finishes, the guide's L2 (about 70%). */
    static final int L3_KM_PER_WEEK = 40;

    /** Seconds per kilometre over the flat kilometre, like {@link ProgrammeWriter}'s paces. */
    static final int THRESHOLD_OVER_FLAT = 25;
    static final int INTERVALS_OVER_FLAT = 15;
    static final int FARTLEK_OVER_FLAT = 20;
    static final int HILLS_OVER_FLAT = 25;

    /** The rungs reached so far: each kind climbs its own, so a rotation does not reset it. */
    static final class Climb {
        private int threshold;
        private int intervals;
        private int hills;
        private int fartlek;
        private int strides;
        private int finish;
    }

    /** A quality session: the guide's kind, its reps and their pace, with the easy pace of a fartlek's easy minute. */
    record Quality(RunSession session, int reps, int metres, int pace, int recovery, int easyPace) {

        /** The whole session: 2 km of warm-up and 2 of cool-down, the work, and the easy minutes of a fartlek. */
        double km() {
            double work = switch (session) {
                case FARTLEK -> reps * (metres + 60_000d / easyPace);
                case HILLS -> reps * 400d;
                default -> reps * (double) metres;
            };
            return 4 + work / 1000;
        }

        /** The kilometres at the session's pace, which the guide caps as a share of the week. */
        double workKm() {
            return reps * metres / 1000d;
        }

        /** Two reps fewer, never under two: a deload takes work off and keeps the pace. */
        Quality eased() {
            return withReps(Math.max(2, reps - 2));
        }

        Quality withReps(int count) {
            return new Quality(session, count, metres, pace, recovery, easyPace);
        }

        /** The fewest reps the session keeps when a cap takes some off. */
        int fewestReps() {
            return switch (session) {
                case THRESHOLD -> 2;
                case INTERVALS -> 3;
                default -> 4;
            };
        }
    }

    /** The same, with the turn of the guide: hills and fartlek in the base, threshold and intervals after it. */
    static Quality quality(CyclePhase phase, boolean deload, int loads, Climb climb, int flat, int easyPace) {
        return quality(phase, deload, loads, climb, flat, easyPace, List.of());
    }

    /**
     * The main quality session of the week. {@code loads} is how many loading weeks of the phase came before it.
     *
     * @param turn the hard runs the coach chose for this race, in their order, for the build and the peak (29/12: a hilly half
     *             keeps its hills); empty for the guide's. The base and the taper are the same for every race.
     */
    static Quality quality(CyclePhase phase, boolean deload, int loads, Climb climb, int flat, int easyPace, List<HardRun> turn) {
        // A deload repeats the last loading week's kind at its rung; a loading week takes turns.
        int week = Math.max(0, deload ? loads - 1 : loads);
        boolean first = week % 2 == 0;
        if (!turn.isEmpty() && (phase == CyclePhase.BUILD || phase == CyclePhase.PEAK)) {
            Quality chosen = switch (turn.get(week % turn.size())) {
                case THRESHOLD -> threshold(climb, climb.threshold - (deload ? 1 : 0), flat, easyPace, !deload);
                case INTERVALS -> intervals(climb, climb.intervals - (deload ? 1 : 0), flat, easyPace, !deload);
                case HILLS -> hills(climb, !deload, flat, easyPace);
                case FARTLEK -> fartlek(climb, !deload, flat, easyPace);
            };
            return deload ? chosen.eased() : chosen;
        }
        Quality quality = switch (phase) {
            case BASE -> first ? hills(climb, !deload, flat, easyPace) : fartlek(climb, !deload, flat, easyPace);
            case BUILD, PEAK -> first ? threshold(climb, climb.threshold - (deload ? 1 : 0), flat, easyPace, !deload)
                    : intervals(climb, climb.intervals - (deload ? 1 : 0), flat, easyPace, !deload);
            // Short reminders two rungs below the last: in a taper nothing is built, the legs are kept awake.
            case TAPER -> (first ? threshold(climb, climb.threshold - 3, flat, easyPace, false)
                    : intervals(climb, climb.intervals - 3, flat, easyPace, false)).eased();
        };
        return deload ? quality.eased() : quality;
    }

    /**
     * The race-pace kilometres at the end of the week's long run, or 0 for a steady long run: every other loading week
     * of the build and the peak, from the second loading week of the build (the guide: the marathon pace inside the
     * long run, 6 to 14 km for an L3). Never more than half the long run.
     */
    static int finishKm(RaceGoal goal, CyclePhase phase, boolean deload, int loads, Climb climb, int kmPerWeek,
            int longKm) {
        boolean due = !deload && switch (phase) {
            case BUILD -> loads % 2 != 0;
            case PEAK -> loads % 2 == 0;
            case BASE, TAPER -> false;
        };
        if (!due || goal == RaceGoal.HYROX) {
            return 0;
        }
        boolean light = kmPerWeek < L3_KM_PER_WEEK;
        int[] ladder = goal == RaceGoal.MARATHON ? (light ? FINISH_MARATHON_LIGHT : FINISH_MARATHON)
                : (light ? FINISH_HALF_LIGHT : FINISH_HALF);
        int finish = Math.min(ladder[clamp(climb.finish, ladder.length)], longKm / 2);
        climb.finish++;
        return finish;
    }

    /** How many strides the week's easy run with strides closes with; one rung each loading week that has them. */
    static int strides(boolean deload, Climb climb) {
        int count = stridesAt(deload ? climb.strides - 1 : climb.strides);
        climb.strides += deload ? 0 : 1;
        return count;
    }

    // The ladders read by rung (20/12): PlanWriter climbs them for the general plans, on its own paces.

    /** The strides at a rung of the ladder. */
    static int stridesAt(int rung) {
        return STRIDES[clamp(rung, STRIDES.length)];
    }

    /** The minutes of each threshold rep at a rung. */
    static int thresholdMinutes(int rung) {
        return THRESHOLD[clamp(rung, THRESHOLD.length)][1];
    }

    /** The threshold session at a rung: minutes become metres at the pace, to the nearest 10 m. */
    static Quality thresholdAt(int rung, int pace, int easyPace) {
        int[] step = THRESHOLD[clamp(rung, THRESHOLD.length)];
        int metres = (int) Math.round(step[1] * 60_000d / pace / 10) * 10;
        int recovery = step[1] <= 5 ? 60 : step[1] <= 8 ? 90 : step[1] <= 12 ? 120 : 150;
        return new Quality(RunSession.THRESHOLD, step[0], metres, pace, recovery, easyPace);
    }

    /** The intervals at a rung, with a longer recovery for longer reps. */
    static Quality intervalsAt(int rung, int pace, int easyPace) {
        int[] step = INTERVALS[clamp(rung, INTERVALS.length)];
        int recovery = step[1] <= 400 ? 90 : step[1] <= 800 ? 120 : step[1] <= 1200 ? 150 : 180;
        return new Quality(RunSession.INTERVALS, step[0], step[1], pace, recovery, easyPace);
    }

    /** The hills at a rung: 60" uphill, about 200 m of work each. */
    static Quality hillsAt(int rung, int pace, int easyPace) {
        return new Quality(RunSession.HILLS, HILLS[clamp(rung, HILLS.length)], 200, pace, 90, easyPace);
    }

    /** The fartlek at a rung: the fast minute in metres at its pace. */
    static Quality fartlekAt(int rung, int pace, int easyPace) {
        return new Quality(RunSession.FARTLEK, FARTLEK[clamp(rung, FARTLEK.length)], (int) Math.round(60_000d / pace),
                pace, 60, easyPace);
    }

    private static Quality threshold(Climb climb, int rung, int flat, int easyPace, boolean climbs) {
        climb.threshold += climbs ? 1 : 0;
        return thresholdAt(rung, flat + THRESHOLD_OVER_FLAT, easyPace);
    }

    private static Quality intervals(Climb climb, int rung, int flat, int easyPace, boolean climbs) {
        climb.intervals += climbs ? 1 : 0;
        return intervalsAt(rung, flat + INTERVALS_OVER_FLAT, easyPace);
    }

    private static Quality hills(Climb climb, boolean climbs, int flat, int easyPace) {
        Quality hills = hillsAt(climbs ? climb.hills : climb.hills - 1, flat + HILLS_OVER_FLAT, easyPace);
        climb.hills += climbs ? 1 : 0;
        return hills;
    }

    private static Quality fartlek(Climb climb, boolean climbs, int flat, int easyPace) {
        Quality fartlek = fartlekAt(climbs ? climb.fartlek : climb.fartlek - 1, flat + FARTLEK_OVER_FLAT, easyPace);
        climb.fartlek += climbs ? 1 : 0;
        return fartlek;
    }

    /** A rung inside its ladder: the first before any was climbed, the last once all are. */
    private static int clamp(int rung, int length) {
        return Math.max(0, Math.min(rung, length - 1));
    }
}
