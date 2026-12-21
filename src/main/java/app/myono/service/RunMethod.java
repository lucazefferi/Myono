package app.myono.service;

import java.util.List;

import app.myono.model.Experience;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.service.PlanWriter.Workout;

/**
 * The method a running plan follows, chosen by Java from the athlete's level, their days and the plan's purpose, as the
 * running guide's defaults say (MODULO-CORSA §6; 21/12, Luca: «Metodo nel piano», and «stessa logica deve esserci anche in
 * palestra e in futuro negli altri sport»). It decides which hard runs take turns in the weeks: the runs named in the plan's
 * box still win ({@link PlanWriter#firstHardRun}).
 *
 * <p>Not here, on purpose: the pyramidal preset is the marathon and half-marathon blocks' ({@code RaceSessions}), which keep
 * their own sessions; Pfitzinger, Hansons, Canova and the Norwegian presets need levels and race data a plan does not have.
 */
public enum RunMethod {

    /** Esordiente (L0): every run easy, under the aerobic threshold, to build the base (MAF). */
    EASY_BASE(List.of(), List.of()),

    /** Daniels: threshold, intervals and fartlek in turn - the default, and the turns of every plan before 21/12. */
    DANIELS(List.of(Workout.RUN_THRESHOLD, Workout.RUN_INTERVALS, Workout.RUN_FARTLEK),
            List.of(Workout.RUN_INTERVALS, Workout.RUN_HILLS, Workout.RUN_THRESHOLD)),

    /** Polarized 80/20: almost everything easy, the hard runs only intervals and hills, no threshold. */
    POLARIZED(List.of(Workout.RUN_INTERVALS, Workout.RUN_HILLS), List.of(Workout.RUN_HILLS, Workout.RUN_INTERVALS));

    /** The most runs a week for which an amatore (1-2 years) trains polarized: four or fewer (MODULO-CORSA §6). */
    static final int POLARIZED_UP_TO = 4;

    private final List<Workout> firstTurns;
    private final List<Workout> secondTurns;

    RunMethod(List<Workout> firstTurns, List<Workout> secondTurns) {
        this.firstTurns = firstTurns;
        this.secondTurns = secondTurns;
    }

    /** The first hard run's turn: empty when the method has no hard runs. */
    public List<Workout> firstTurns() {
        return List.copyOf(firstTurns);
    }

    /** The second hard run's turn. */
    public List<Workout> secondTurns() {
        return List.copyOf(secondTurns);
    }

    /** Whether the method has hard runs at all. */
    public boolean hasHardRuns() {
        return !firstTurns.isEmpty();
    }

    /** The message key of the line in «Cosa ho capito». */
    public String key() {
        return "trainingPlan.method.run." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * The method of this plan, or null for a plan that does not run: back from an injury polarized (the guide's preset for
     * frequent injuries), an esordiente all easy, an amatore with four runs or fewer polarized, everybody else Daniels.
     */
    public static RunMethod of(PlanWriter.Spec spec) {
        if (spec == null || (spec.discipline() != SportType.RUNNING && spec.discipline() != SportType.TRAIL)) {
            return null;
        }
        if (spec.purpose() == PlanPurpose.INJURY_RETURN) {
            return POLARIZED;
        }
        Experience band = spec.levels().running();
        if (band == Experience.JUST_STARTED) {
            return EASY_BASE;
        }
        if (band == Experience.ONE_TO_TWO && spec.sessionsPerWeek() <= POLARIZED_UP_TO) {
            return POLARIZED;
        }
        return DANIELS;
    }
}
