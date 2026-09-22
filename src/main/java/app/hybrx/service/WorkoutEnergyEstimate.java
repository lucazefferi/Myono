package app.hybrx.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Component;

import app.hybrx.model.SportType;

/**
 * What a workout cost, when nothing measured it.
 *
 * <p>A workout that carries a provider's own calorie figure is always preferred: it was computed
 * from a heart rate this application never saw. Two common cases have no such figure, and for both
 * the choice is between showing nothing and showing an estimate.
 *
 * <ul>
 *   <li>A workout performed in the application. There is no device involved at all.
 *   <li>A workout synced from Strava. Its bulk endpoint, {@code /athlete/activities}, returns
 *       summary objects, and a summary object has no {@code calories} field — only the per-activity
 *       detail endpoint does. So a backfill of thirty days of running stored thirty activities with
 *       no calorie figure whatsoever, and the athlete's "energy out today" tile showed the resting
 *       base and nothing else, every day, no matter how much they trained.
 * </ul>
 *
 * <p>The formula is the standard MET equation from the Compendium of Physical Activities:
 *
 * <pre>kcal per minute = MET × 3.5 × body mass in kg / 200</pre>
 *
 * <p>The MET value is the debatable part, and every one of them here is the Compendium's
 * <em>moderate</em> entry rather than its vigorous one. The application cannot tell how hard a
 * session was — that is what the heart rate it does not have would have told it — and the duration
 * being multiplied is wall-clock time, which for a gym session includes every rest between sets and
 * every minute spent queueing for a rack. Treating all of that as vigorous effort is how a fitness
 * app ends up telling someone they burned 800 calories doing eight sets of curls, and an
 * over-estimate here becomes a real eating decision on the nutrition page.
 *
 * <p>No weight on the profile means no estimate. There is no default body mass that is not somebody
 * else's.
 */
@Component
public class WorkoutEnergyEstimate {

    /**
     * Compendium of Physical Activities, moderate entry for each sport.
     *
     * <p>Running 8 km/h is 8.3 (code 12030), cycling 16-19 km/h is 6.8 (01040), swimming leisurely
     * is 6.0 (18310), walking briskly is 3.5 (17200), hiking is 6.0 (17080), resistance training is
     * 3.5 (02054). Anything unrecognised is priced as general conditioning, 4.0.
     *
     * <p>One table, not one number: pricing an hour's running as an hour's gym work was the other
     * half of the same wrong answer, and it under-counts by more than half.
     *
     * <p>Public because it is also what the seven-day chart draws its columns from. That chart used
     * wall-clock minutes, and an hour of lifting - most of which is the rest between sets - stood
     * two and a half times taller than a five-kilometre run. Weighting the minutes by this table is
     * what makes the two comparable, and it has to be the same table: two opinions about what an
     * hour of the gym is worth, one on the nutrition page and one in the chart above it, is how a
     * single athlete gets two answers to one question.
     */
    public static BigDecimal metFor(SportType sport) {
        if (sport == null) {
            return new BigDecimal("4.0");
        }
        return switch (sport) {
            case RUNNING -> new BigDecimal("8.3");
            case CYCLING -> new BigDecimal("6.8");
            case SWIMMING -> new BigDecimal("6.0");
            case HIKING -> new BigDecimal("6.0");
            case WALKING -> new BigDecimal("3.5");
            case STRENGTH -> MET_RESISTANCE_TRAINING;
            case TRAINING, OTHER -> new BigDecimal("4.0");
        };
    }

    /** Compendium of Physical Activities, code 02054: resistance training, moderate effort. */
    private static final BigDecimal MET_RESISTANCE_TRAINING = new BigDecimal("3.5");

    /** The constant in the MET equation: 3.5 ml O2 per kg per minute, 200 kcal per litre. */
    private static final BigDecimal ML_OXYGEN_PER_KG_MINUTE = new BigDecimal("3.5");
    private static final BigDecimal KCAL_DIVISOR = new BigDecimal("200");

    /**
     * The longest stretch that counts towards the estimate, in minutes.
     *
     * <p>Three hours. Beyond that the likeliest explanation is a session left open on a phone in a
     * pocket, not a workout, and the elapsed time is then a measurement of forgetfulness. The
     * session still records its real duration — only the energy figure stops growing, because that
     * is the number that would otherwise leak into the nutrition page as permission to eat.
     */
    static final int MAX_CREDITED_MINUTES = 180;

    /*
     * ---------- una seduta di palestra fatta qui: dal lavoro, non dall'orologio ----------
     *
     * Segnalato cosi': "le calorie dovrebbero essere calcolate in base alle serie effettive
     * completate e al peso, non solo al tempo: fatto un test, 10 minuti di allenamento senza serie
     * confermate, 50 kcal - ma ero fermo immobile e Garmin stima 1 kcal". E poi: "non eliminare
     * serie e battito dal calcolo; il battito va inserito solo se arriva da app o wearable esterno,
     * altrimenti stimato al 45% del battito massimo dell'utente".
     *
     * Aveva ragione due volte. La stima era MET 3,5 per i minuti d'orologio: dieci minuti col
     * telefono in mano valevano quanto dieci di squat. E il MET e' LORDO - un MET e' il metabolismo
     * a riposo - mentre il riquadro dell'energia di oggi conta gia' la base a parte: il riposo dentro
     * alla seduta si contava due volte. Garmin mostra le calorie attive, cioe' nette, e da li'
     * l'1 contro 50.
     *
     * Adesso si conta:
     *  - IL TEMPO DELLE SERIE SPUNTATE, e nient'altro: per ogni serie la preparazione piu' le
     *    ripetizioni a un ritmo fisso, e dopo di lei il suo recupero (quello scritto, o quello della
     *    scheda, o novanta secondi), con un tetto. Una seduta senza serie spuntate non ha tempo da
     *    contare. Il totale non supera mai la durata vera;
     *  - L'INTENSITA' DAL BATTITO: quello misurato quando arriva da un orologio o da un'app, se no il
     *    45% del massimo dell'atleta. Dal battito alle calorie con l'equazione di Keytel (2005), che
     *    usa peso, eta' e sesso, e a cui si toglie il metabolismo a riposo: le calorie di una seduta
     *    sono quelle IN PIU'. Senza eta' o sesso Keytel non si puo' usare, e si torna al MET netto;
     *  - IL CARICO: il lavoro meccanico del tonnellaggio (chili per ripetizioni, mezzo metro di
     *    corsa, rendimento del muscolo al 20%). Piccolo accanto al resto, ed e' la parte che fa
     *    valere di piu' una seduta pesante di una leggera della stessa durata.
     *
     * Il battito stimato serve solo qui dentro: non si scrive sull'allenamento. Un battito inventato
     * nella storia finirebbe nelle zone e nei prompt dei coach come se fosse stato misurato.
     */

    /** Il ritmo di una ripetizione, discesa e salita, e la preparazione di ogni serie. */
    static final int SECONDS_PER_REP = 4;
    static final int SETUP_SECONDS_PER_SET = 15;
    /** Una serie che non dice quante ripetizioni («max», «8-10», a tempo): una serie media. */
    static final int SECONDS_FOR_UNCOUNTED_SET = 40;
    /** Il recupero di una serie quando non e' scritto da nessuna parte, e il suo tetto. */
    static final int DEFAULT_REST_SECONDS = 90;
    static final int MAX_REST_SECONDS = 180;
    /** Il battito stimato quando nessuno l'ha misurato: il 45% del massimo dell'atleta. */
    static final BigDecimal ESTIMATED_HR_SHARE = new BigDecimal("0.45");
    /**
     * Le ripetizioni che contano: un numero e basta. La stessa regola del tonnellaggio in
     * WorkoutSessionRepository.volumeLifted, e una prova le tiene uguali.
     */
    static final String COUNTED_REPS = "^[0-9]{1,4}$";
    /** Senza Keytel: MET netti (lordi meno uno) durante la serie e durante il recupero. */
    private static final BigDecimal NET_MET_EFFORT = new BigDecimal("5.0");
    private static final BigDecimal NET_MET_REST = new BigDecimal("1.5");
    /** Chili per metro per g, diviso il rendimento, in chilocalorie: 0,5 m × 9,81 / 0,20 / 4184. */
    private static final BigDecimal KCAL_PER_KG_LIFTED = new BigDecimal("0.005862");

    /** Chi si allena, per quel tanto che serve alla stima. */
    public record Athlete(BigDecimal bodyMassKg, Integer ageYears, app.hybrx.model.Sex sex,
            Integer maxHr) {
    }

    /**
     * Le calorie in piu' di una seduta di palestra fatta nell'applicazione.
     *
     * @param session         la seduta, con le sue serie
     * @param durationSeconds quanto e' durata davvero: il tempo contato non la supera
     * @param measuredHr      il battito medio misurato da un orologio o da un'app, o null
     * @param who             peso, eta', sesso e massimo dell'atleta
     * @return le chilocalorie, o null quando manca il peso e la stima non si puo' fare onestamente
     */
    public Integer estimateGymKcal(app.hybrx.model.WorkoutSession session, Integer durationSeconds,
            Integer measuredHr, Athlete who) {
        if (who == null || who.bodyMassKg() == null || who.bodyMassKg().signum() <= 0
                || durationSeconds == null || durationSeconds <= 0) {
            return null;
        }
        int effort = 0;
        int rest = 0;
        BigDecimal tonnage = BigDecimal.ZERO;
        for (app.hybrx.model.WorkoutExerciseLog exercise : session.getExercises()) {
            for (app.hybrx.model.WorkoutSetLog set : exercise.getSets()) {
                if (!set.isCompleted()) {
                    continue;
                }
                Integer reps = countedReps(set.getReps());
                effort += SETUP_SECONDS_PER_SET
                        + (reps == null ? SECONDS_FOR_UNCOUNTED_SET : reps * SECONDS_PER_REP);
                Short written = set.getRestSeconds() != null ? set.getRestSeconds()
                        : set.getPlannedRestSeconds();
                rest += Math.min(written == null ? DEFAULT_REST_SECONDS : Math.max(written, 0),
                        MAX_REST_SECONDS);
                if (reps != null && set.getWeightKg() != null && set.getWeightKg().signum() > 0) {
                    tonnage = tonnage.add(set.getWeightKg().multiply(BigDecimal.valueOf(reps)));
                }
            }
        }
        int limit = Math.min(durationSeconds, MAX_CREDITED_MINUTES * 60);
        effort = Math.min(effort, limit);
        rest = Math.min(rest, limit - effort);

        BigDecimal mass = who.bodyMassKg();
        BigDecimal perMinuteAtRest = ML_OXYGEN_PER_KG_MINUTE.multiply(mass)
                .divide(KCAL_DIVISOR, 6, RoundingMode.HALF_UP);
        Integer hr = measuredHr != null && measuredHr > 0 ? measuredHr
                : who.maxHr() == null ? null
                : ESTIMATED_HR_SHARE.multiply(BigDecimal.valueOf(who.maxHr()))
                        .setScale(0, RoundingMode.HALF_UP).intValue();

        BigDecimal kcal;
        BigDecimal keytel = keytelPerMinute(hr, mass, who.ageYears(), who.sex());
        if (keytel != null) {
            // Un battito solo per la seduta: vale per le serie e per i recuperi fra una e l'altra.
            BigDecimal net = keytel.subtract(perMinuteAtRest).max(BigDecimal.ZERO);
            kcal = net.multiply(minutes(effort + rest));
        } else {
            kcal = NET_MET_EFFORT.multiply(perMinuteAtRest).multiply(minutes(effort))
                    .add(NET_MET_REST.multiply(perMinuteAtRest).multiply(minutes(rest)));
        }
        kcal = kcal.add(tonnage.multiply(KCAL_PER_KG_LIFTED));

        // Mai zero, come ogni altra stima qui: una seduta che c'e' stata non e' costata niente solo
        // a chi legge uno zero come un guasto. Senza serie resta l'1 dell'orologio.
        return Math.max(kcal.setScale(0, RoundingMode.HALF_UP).intValue(), 1);
    }

    /** Le ripetizioni di una serie, quando sono un numero; null per «max», «8-10» e simili. */
    static Integer countedReps(String reps) {
        if (reps == null || !reps.strip().matches(COUNTED_REPS)) {
            return null;
        }
        return Integer.valueOf(reps.strip());
    }

    /**
     * Keytel et al. (2005), chilocalorie al minuto dal battito, lorde.
     *
     * <p>Null quando manca uno dei quattro ingressi: la formula ha due rami per sesso, e un'eta'
     * inventata sposterebbe il risultato quanto il battito.
     */
    static BigDecimal keytelPerMinute(Integer hr, BigDecimal massKg, Integer age,
            app.hybrx.model.Sex sex) {
        if (hr == null || hr <= 0 || massKg == null || age == null || sex == null) {
            return null;
        }
        double h = hr;
        double w = massKg.doubleValue();
        double kj = sex == app.hybrx.model.Sex.MALE
                ? -55.0969 + 0.6309 * h + 0.1988 * w + 0.2017 * age
                : -20.4022 + 0.4472 * h - 0.1263 * w + 0.074 * age;
        return BigDecimal.valueOf(kj / 4.184).setScale(6, RoundingMode.HALF_UP);
    }

    private static BigDecimal minutes(int seconds) {
        return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
    }

    /**
     * @param sport           what was done, which decides the MET; unrecognised is priced as
     *                        general conditioning
     * @param durationSeconds wall-clock length of the session
     * @param bodyMassKg      the athlete's weight, or null when they have not entered one
     * @return the estimate in kilocalories, or null when it cannot honestly be made
     */
    /**
     * The MET of an activity the athlete described in their own words.
     *
     * <p>For the "altro" entry on the manual form: somebody writes "padel" or "sci di fondo", and
     * pricing every one of them at the generic 4.0 would tell a person who played an hour of squash
     * roughly what it costs to walk around a supermarket. These are the same Compendium figures as
     * the table above, matched on a stem so singular, plural and the usual Italian and English names
     * all land together.
     *
     * <p>Deterministic on purpose, rather than asking the model what a word is worth. It costs
     * nothing, it answers the same way every time, and an activity nobody listed simply falls back
     * to the generic value — which is exactly what the form promises: an estimate, not a measurement.
     */
    static BigDecimal metForDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String words = description.toLowerCase(java.util.Locale.ROOT);
        // Ordered from the most energetic down, so a phrase naming two things takes the higher one.
        if (containsAny(words, "squash", "corda", "rope", "burpee", "hiit", "crossfit")) {
            return new BigDecimal("10.0");
        }
        if (containsAny(words, "calcio", "football", "soccer", "basket", "pallacanestro", "rugby",
                "arrampic", "climb", "spinning", "kickbox", "boxe", "boxing")) {
            return new BigDecimal("8.0");
        }
        if (containsAny(words, "padel", "tennis", "sci", "ski", "pattin", "skat", "danza", "danc",
                "arti marziali", "judo", "karate")) {
            return new BigDecimal("7.0");
        }
        if (containsAny(words, "pallavolo", "volley", "golf", "canoa", "kayak", "surf", "vela",
                "equitazione", "cavallo")) {
            return new BigDecimal("5.0");
        }
        if (containsAny(words, "yoga", "pilates", "stretch", "mobilit", "passeggiat", "giardin")) {
            return new BigDecimal("3.0");
        }
        return null;
    }

    private static boolean containsAny(String words, String... stems) {
        for (String stem : stems) {
            if (words.contains(stem)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The same estimate, for an activity named in free text rather than picked from the list.
     *
     * <p>Falls back to {@link SportType#OTHER}'s generic value when the words match nothing known,
     * so the caller always gets an answer or a null for the same reasons as everywhere else here.
     */
    public Integer estimateKcalFor(String description, Integer durationSeconds,
            BigDecimal bodyMassKg) {
        BigDecimal met = metForDescription(description);
        return met == null
                ? estimateKcal(SportType.OTHER, durationSeconds, bodyMassKg)
                : estimateWithMet(met, durationSeconds, bodyMassKg);
    }

    public Integer estimateKcal(SportType sport, Integer durationSeconds, BigDecimal bodyMassKg) {
        return estimateWithMet(metFor(sport), durationSeconds, bodyMassKg);
    }

    /** The MET equation itself, once, whichever way the MET value was arrived at. */
    private Integer estimateWithMet(BigDecimal met, Integer durationSeconds, BigDecimal bodyMassKg) {
        if (durationSeconds == null || durationSeconds <= 0
                || bodyMassKg == null || bodyMassKg.signum() <= 0) {
            return null;
        }

        BigDecimal minutes = BigDecimal.valueOf(durationSeconds)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(MAX_CREDITED_MINUTES));

        BigDecimal kcal = met
                .multiply(ML_OXYGEN_PER_KG_MINUTE)
                .multiply(bodyMassKg)
                .divide(KCAL_DIVISOR, 6, RoundingMode.HALF_UP)
                .multiply(minutes);

        // Rounded to the nearest whole calorie, and never rounded down to zero: a workout that
        // happened did not cost nothing, and a 0 in the history reads as a bug.
        int rounded = kcal.setScale(0, RoundingMode.HALF_UP).intValue();
        return Math.max(rounded, 1);
    }
}
