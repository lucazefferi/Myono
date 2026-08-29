package app.hybrx.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

import org.springframework.stereotype.Component;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.model.Sex;
import app.hybrx.model.SportType;

/**
 * What a session the athlete typed in actually cost.
 *
 * <p>Three figures out of what the manual form collects — a discipline, a distance, a duration and a
 * body — and each of them is a figure the athlete asked to see: the pace, the calories, and a
 * training load so the session moves the readiness ring like any other. <i>"Se faccio 10 km di corsa
 * a 5 min/km mi aspetto di abbassarsi il punteggio di condizione; se elimino un allenamento deve
 * tornare come prima."</i>
 *
 * <h2>Why the intensity is measured rather than assumed</h2>
 *
 * <p>Every other estimate in this application prices a discipline at one MET, moderate. That is the
 * honest answer when all we know is "an hour of running" — but a manual run comes with a distance
 * <em>and</em> a time, which is a pace, which is a real measurement of how hard it was. Ten
 * kilometres in fifty minutes and ten kilometres in ninety are not the same session, and pricing
 * them the same would make the readiness ring blind to exactly the difference it exists to show.
 * The ACSM metabolic equations turn a speed into an oxygen cost; that is where the MET comes from
 * here for running and walking. Everything else falls back to the discipline's table entry.
 *
 * <h2>Why the calories use the whole profile</h2>
 *
 * <p>{@code MET × 3.5 × kg / 200} charges everybody the same resting rate per kilo. A MET is by
 * definition a multiple of resting metabolism, so multiplying the athlete's own — Mifflin-St Jeor
 * over weight, height, age and sex, see {@link RestingMetabolism} — is the same equation with the
 * population average taken out of it. Asked for in those words: <i>"calcolare il dispendio calorico
 * anche in base a età altezza peso e sesso"</i>.
 *
 * <h2>Why there is a training load at all</h2>
 *
 * <p>This is the delicate one. The load a workout contributes is Banister's TRIMP, which weights
 * minutes by how close the heart rate sat to its maximum — and a typed session has no heart rate.
 * Refusing to guess is why manual entries used to leave the ring untouched, which is defensible
 * right up until the athlete runs ten kilometres and the application says nothing happened.
 *
 * <p>So the heart rate is not guessed: the <em>intensity</em> is derived from the effort itself.
 * ACSM's relationship between oxygen uptake and heart-rate reserve is close to one to one, so a
 * session at a given fraction of the athlete's maximal aerobic capacity sits at roughly that
 * fraction of their heart-rate reserve. The maximum is age- and sex-predicted, which is the same
 * class of estimate the application already makes for maximum heart rate when none is declared. The
 * result is fed through {@link TrainingLoadCalculator}, so an estimated session and a measured one
 * are the same formula on the same scale — the acute and chronic totals add them together, and two
 * scales in one ratio would be worse than no number.
 *
 * <p>It is an estimate, and the row says so: its source is MANUAL, which is the difference between
 * a figure a person typed and one a device recorded.
 */
@Component
public class ManualEffort {

    /** ACSM: the oxygen cost of one MET, in millilitres per kilogram per minute. */
    private static final double ML_OXYGEN_PER_MET = 3.5;

    /**
     * ACSM walking and running equations, as oxygen cost per metre per minute of horizontal speed.
     *
     * <p>Walking is 0.1 ml/kg/min per m/min, running 0.2 — running costs about twice as much per
     * metre because of the flight phase. Both add one resting MET on top. No gradient term: the form
     * does not ask for one, and inventing a hill is worse than assuming flat ground.
     */
    private static final double WALKING_OXYGEN_PER_METRE_MINUTE = 0.1;
    private static final double RUNNING_OXYGEN_PER_METRE_MINUTE = 0.2;

    /**
     * Where walking stops being walking, in metres per minute — about 7.2 km/h.
     *
     * <p>The walking equation is calibrated for 50–100 m/min and understates the cost above it; the
     * running one overstates it below. Somebody who logs a fast walk uphill at 8 km/h is doing
     * something the running equation describes better, whatever the form's dropdown said.
     */
    private static final double WALK_TO_RUN_METRES_PER_MINUTE = 120;

    /**
     * Age-predicted maximal aerobic capacity, in METs: the denominator of the intensity fraction.
     *
     * <p>Roughly the FRIEND-registry regressions for an untrained-to-recreational adult, in METs
     * rather than ml/kg/min so it can be divided by the session's own MET directly. Deliberately not
     * flattering: a maximum set too high makes every session look easy and the ring never moves.
     */
    private static final double MAX_METS_AT_BIRTH_MALE = 14.7;
    private static final double MAX_METS_AT_BIRTH_FEMALE = 13.0;
    private static final double MAX_METS_LOST_PER_YEAR = 0.11;

    /** Nobody's aerobic ceiling is below this, and dividing by a small number invents intensity. */
    private static final double LOWEST_CREDIBLE_MAX_METS = 6.0;

    private final TrainingLoadCalculator load;

    public ManualEffort(TrainingLoadCalculator load) {
        this.load = load;
    }

    /**
     * Everything the manual form can say about one session.
     *
     * @param distanceMeters what was covered, or null for a session that is not measured in distance
     * @param durationSeconds how long it took; the one figure every estimate here needs
     * @param profile the athlete, or null when there is no profile to read
     * @param describedMet the MET of an activity the athlete described in words, or null
     */
    public Effort of(SportType sport, BigDecimal distanceMeters, Integer durationSeconds,
            AthleteProfile profile, BigDecimal describedMet) {

        if (durationSeconds == null || durationSeconds <= 0) {
            return Effort.nothing();
        }
        double minutes = durationSeconds / 60.0;
        double mets = metsFor(sport, distanceMeters, minutes, describedMet);

        return new Effort(paceSecondsPerKm(distanceMeters, durationSeconds),
                kcal(mets, minutes, profile),
                trainingLoad(mets, durationSeconds, profile));
    }

    /**
     * How hard it was, as a multiple of resting metabolism.
     *
     * <p>From the pace when there is one, because a pace is a measurement; from the discipline's
     * table entry when there is not.
     */
    private double metsFor(SportType sport, BigDecimal distanceMeters, double minutes,
            BigDecimal describedMet) {

        if (distanceMeters != null && (sport == SportType.RUNNING || sport == SportType.WALKING)) {
            double metresPerMinute = distanceMeters.doubleValue() / minutes;
            if (metresPerMinute > 0) {
                double perMetre = metresPerMinute >= WALK_TO_RUN_METRES_PER_MINUTE
                        || sport == SportType.RUNNING
                        ? RUNNING_OXYGEN_PER_METRE_MINUTE : WALKING_OXYGEN_PER_METRE_MINUTE;
                return (perMetre * metresPerMinute + ML_OXYGEN_PER_MET) / ML_OXYGEN_PER_MET;
            }
        }
        if (describedMet != null) {
            return describedMet.doubleValue();
        }
        return WorkoutEnergyEstimate.metFor(sport).doubleValue();
    }

    /**
     * Seconds per kilometre, which is how a runner reads a pace — or null without a distance.
     *
     * <p>The stored column is exactly this, so a manual run's pace lives in the same field as an
     * imported one and every page that already prints a pace prints this one too.
     */
    private static BigDecimal paceSecondsPerKm(BigDecimal distanceMeters, Integer durationSeconds) {
        if (distanceMeters == null || distanceMeters.signum() <= 0) {
            return null;
        }
        double km = distanceMeters.doubleValue() / 1000.0;
        return BigDecimal.valueOf(durationSeconds / km).setScale(1, RoundingMode.HALF_UP);
    }

    /** MET-minutes against the athlete's own resting rate; null when there is no weight to read. */
    private static Integer kcal(double mets, double minutes, AthleteProfile profile) {
        Double restingPerMinute = RestingMetabolism.kcalPerMinute(profile);
        if (restingPerMinute == null) {
            return null;
        }
        double credited = Math.min(minutes, WorkoutEnergyEstimate.MAX_CREDITED_MINUTES);
        return (int) Math.round(mets * restingPerMinute * credited);
    }

    /**
     * The session's load on the same scale as a measured one, or null when the profile cannot
     * support the intensity estimate.
     *
     * <p>The fraction of maximal capacity stands in for the fraction of heart-rate reserve, and
     * {@link TrainingLoadCalculator} applies Banister's own exponential to it — the one place that
     * formula lives.
     */
    private Double trainingLoad(double mets, int durationSeconds, AthleteProfile profile) {
        if (profile == null) {
            return null;
        }
        double maxMets = maxMetsFor(profile);
        // Both minus one resting MET: the reserve is what is available above simply being alive,
        // exactly as heart-rate reserve is measured above resting rather than above zero.
        double fraction = (mets - 1) / (maxMets - 1);
        return load.estimateFromIntensity(durationSeconds, fraction);
    }

    /** Age- and sex-predicted aerobic ceiling, floored so a very old profile cannot invent effort. */
    private static double maxMetsFor(AthleteProfile profile) {
        double atBirth = profile.sex() == Sex.FEMALE
                ? MAX_METS_AT_BIRTH_FEMALE : MAX_METS_AT_BIRTH_MALE;
        double predicted = atBirth - MAX_METS_LOST_PER_YEAR * RestingMetabolism.ageOf(profile.birthDate());
        return Math.max(LOWEST_CREDIBLE_MAX_METS, predicted);
    }

    /**
     * The three figures a typed session yields.
     *
     * @param paceSecondsPerKm seconds per kilometre, or null when nothing was measured in distance
     * @param kcal             the energy estimate, or null without a weight on the profile
     * @param trainingLoad     the estimated TRIMP, or null when the intensity cannot be placed
     */
    public record Effort(BigDecimal paceSecondsPerKm, Integer kcal, Double trainingLoad) {

        static Effort nothing() {
            return new Effort(null, null, null);
        }

        public boolean hasPace() {
            return paceSecondsPerKm != null;
        }

        /** "5:00", the way a pace is read aloud. */
        public String paceLabel() {
            if (paceSecondsPerKm == null) {
                return null;
            }
            long seconds = Math.round(paceSecondsPerKm.doubleValue());
            return "%d:%02d".formatted(seconds / 60, seconds % 60);
        }

        /** "12,0", kilometres per hour, for the disciplines read as a speed rather than a pace. */
        public String speedLabel(Locale locale) {
            if (paceSecondsPerKm == null || paceSecondsPerKm.signum() <= 0) {
                return null;
            }
            double kmh = 3600.0 / paceSecondsPerKm.doubleValue();
            return String.format(locale, "%.1f", kmh);
        }
    }
}
