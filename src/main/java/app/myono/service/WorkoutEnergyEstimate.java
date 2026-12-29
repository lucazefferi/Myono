package app.myono.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.stereotype.Component;

import app.myono.model.SportType;

/**
 * What a workout cost, when nothing measured it.
 *
 * <p>A workout that carries a provider's own calorie figure is always preferred: it was computed
 * from a heart rate this application never saw. Two common cases have no such figure, and for both
 * the choice is between showing nothing and showing an estimate.
 *
 * <ul>
 *   <li>A workout performed in the application. There is no device involved at all.
 *   <li>A workout that came with no calorie figure. An imported summary can have none, so a backfill
 *       of thirty days of running stored thirty activities without one, and the athlete's "energy out
 *       today" tile showed the resting base and nothing else, every day, no matter how much they
 *       trained.
 * </ul>
 *
 * <p>Three estimates, one per kind of workout:
 *
 * <ul>
 *   <li><b>A gym session done in the application</b>: {@link #estimateGymKcal}, from the sets
 *       actually ticked - their time, their rests, the weight moved - and a heart rate when one was
 *       measured (Keytel), not from the wall-clock length of the session.
 *   <li><b>A run, a walk or a hike with a distance</b>: {@link #totalKcalFromDistance}, from speed
 *       and climb (ACSM).
 *   <li><b>Everything else</b>: the standard MET equation from the Compendium of Physical
 *       Activities, over the wall-clock minutes ({@link #estimateKcal}):
 *       <pre>kcal per minute = MET × 3.5 × body mass in kg / 200</pre>
 * </ul>
 *
 * <p>In the last one the MET value is the debatable part, and every one of them here is the
 * Compendium's <em>moderate</em> entry rather than its vigorous one. The application cannot tell
 * how hard a session was — that is what the heart rate it does not have would have told it — and
 * the minutes being multiplied include every pause. Treating all of that as vigorous effort is how
 * a fitness app ends up telling someone they burned 800 calories doing eight sets of curls, and an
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
     * 3.5 (02054), Hyrox, OCR and CrossFit are vigorous circuit training, 8.0 (02040). Anything unrecognised is priced as general conditioning, 4.0.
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
            // La corsa senza un passo: codice 12030, 8 km/h, 8.3.
            case RUNNING -> new BigDecimal("8.3");
            // «Altro», uno sport che l'app non ha e che né le parole note né la lettura del nome capiscono: 6.0, la scelta
            // di Luca (15/11: «se il motocross vale come 8 met, e il motocross è uno sport piuttosto brutale, faglielo
            // stimare 6»). È il gradino «moderato» della lettura dei nomi (SportLoad.Effort.MODERATE, il trekking e il
            // nuoto tranquillo del Compendium, 17080 e 18310), e non un codice per uno sport sconosciuto, che nel
            // Compendium non c'è. Prima: 4.0 come l'allenamento generico fino al 09/11, poi 8.3 come la corsa (11.0, una
            // corsa in soglia, è stato solo un commit di questo ramo, mai rilasciato). Chi ha il nome dello sport chiede prima a NamedSports.metOf
            // (14/11), e arriva qui solo senza una lettura.
            case OTHER -> SportLoad.Effort.MODERATE.met();
            case CYCLING -> new BigDecimal("6.8");
            case SWIMMING -> new BigDecimal("6.0");
            case HIKING -> new BigDecimal("6.0");
            // Trail running (03/10): corsa campestre, codice 12150, 9.0.
            case TRAIL -> new BigDecimal("9.0");
            case WALKING -> new BigDecimal("3.5");
            case STRENGTH -> MET_RESISTANCE_TRAINING;
            // Hyrox, OCR e CrossFit (03/10): circuit training a sforzo vigoroso, codice 02040, 8.0. Corsa e
            // lavoro a stazioni insieme: più della palestra, poco meno della corsa. Approvato da Luca, 03/10.
            case HYROX, OCR, CROSSFIT -> new BigDecimal("8.0");
            case TRAINING -> new BigDecimal("4.0");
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

    /*
     * ---------- corsa, camminata, escursione: dalla strada fatta, non dai minuti ----------
     *
     * "Per la corsa possiamo usare lo stesso metodo per calcolare le calorie senza un wearable, o
     * bisogna applicarne uno diverso?" Diverso: la palestra si regge sulle serie e su un battito
     * basso, e correndo non ci sono serie e il battito sta al 70-85% del massimo. Correre invece ha
     * una proprieta' che i pesi non hanno: costa quasi lo stesso a ogni metro, qualunque sia il
     * ritmo. Sono le equazioni metaboliche dell'ACSM - ossigeno per metro al minuto di velocita', 0,2
     * ml/kg correndo e 0,1 camminando, piu' un MET a riposo - cioe' circa 1 kcal per kg per km di
     * corsa e mezza di cammino. Il MET per minuti sbagliava nel verso peggiore: sulla stessa
     * distanza, chi corre piu' piano risultava consumare di piu'.
     *
     * E la salita, che l'ACSM mette nello stesso conto: 0,9 ml/kg per metro di dislivello correndo,
     * 1,8 camminando. La discesa no: l'equazione non la conta, e toglierla sarebbe inventare.
     * L'escursione si calcola come la camminata, perche' e' quello che e': camminare in salita.
     *
     * Le usano l'inserimento a mano (ManualEffort) e le attivita' arrivate senza calorie
     * (DailyEnergyService): un'equazione sola, in un posto solo.
     */

    /** ACSM: il costo in ossigeno di un MET, in ml per kg al minuto. */
    static final double ML_OXYGEN_PER_MET = 3.5;
    /** ACSM, ossigeno per metro al minuto di velocita' orizzontale. */
    static final double WALKING_OXYGEN_PER_METRE_MINUTE = 0.1;
    static final double RUNNING_OXYGEN_PER_METRE_MINUTE = 0.2;
    /** ACSM, ossigeno per metro al minuto di velocita' verticale: la salita. */
    static final double WALKING_OXYGEN_PER_VERTICAL_METRE_MINUTE = 1.8;
    static final double RUNNING_OXYGEN_PER_VERTICAL_METRE_MINUTE = 0.9;
    /**
     * Dove il cammino smette di essere cammino, in metri al minuto: circa 7,2 km/h. L'equazione del
     * cammino e' tarata fra 50 e 100 m/min e sottostima sopra; quella della corsa sovrastima sotto.
     */
    static final double WALK_TO_RUN_METRES_PER_MINUTE = 120;

    /**
     * Quanto e' stata dura una corsa, una camminata o un'escursione, in MET, dalla velocita' e dalla
     * salita. Null per ogni altra disciplina, o senza distanza e durata: il chiamante torna al MET
     * della tabella.
     *
     * @param elevationGainMeters il dislivello positivo, o null quando non e' stato registrato
     */
    public static Double metsFromDistance(SportType sport, Double distanceMeters, double minutes,
            Double elevationGainMeters) {
        if (sport != SportType.RUNNING && sport != SportType.WALKING && sport != SportType.HIKING) {
            return null;
        }
        if (distanceMeters == null || distanceMeters <= 0 || minutes <= 0) {
            return null;
        }
        double metresPerMinute = distanceMeters / minutes;
        boolean running = sport == SportType.RUNNING
                || metresPerMinute >= WALK_TO_RUN_METRES_PER_MINUTE;
        double oxygen = (running ? RUNNING_OXYGEN_PER_METRE_MINUTE : WALKING_OXYGEN_PER_METRE_MINUTE)
                * metresPerMinute + ML_OXYGEN_PER_MET;
        if (elevationGainMeters != null && elevationGainMeters > 0) {
            oxygen += (running ? RUNNING_OXYGEN_PER_VERTICAL_METRE_MINUTE
                    : WALKING_OXYGEN_PER_VERTICAL_METRE_MINUTE) * elevationGainMeters / minutes;
        }
        return oxygen / ML_OXYGEN_PER_MET;
    }

    /**
     * Il totale di una corsa, camminata o escursione senza calorie misurate: la strada fatta
     * (ACSM) piu' il riposo dei suoi minuti. Totale, come le calorie di un orologio: chi lo usa ne
     * toglie il riposo se gli servono le attive, e allora restano esattamente quelle della strada.
     *
     * <p><b>La parte della strada va per chilo, non per metabolismo a riposo.</b> La prima stesura
     * moltiplicava i MET per il riposo al minuto dell'atleta, come fa il MET di una disciplina: ma
     * il costo di spostare un corpo di un metro e' meccanica per chilo, e il riposo di Mifflin e'
     * piu' basso della media ACSM - dieci chilometri a 80 kg uscivano 650 invece di circa 800. Una
     * prova l'ha preso: "circa 1 kcal per kg per km" non era vero.
     *
     * @return le chilocalorie, o null se non e' una disciplina che si misura in strada, se mancano
     *     distanza o durata, o se manca il peso
     */
    public static Integer totalKcalFromDistance(SportType sport, Double distanceMeters,
            Integer durationSeconds, Double elevationGainMeters,
            app.myono.dto.AthleteProfile profile) {
        if (durationSeconds == null || durationSeconds <= 0 || profile == null
                || profile.weightKg() == null || profile.weightKg().signum() <= 0) {
            return null;
        }
        double minutes = durationSeconds / 60.0;
        Double mets = metsFromDistance(sport, distanceMeters, minutes, elevationGainMeters);
        if (mets == null) {
            return null;
        }
        // Ossigeno netto (sopra il riposo) in ml per kg al minuto, per il peso, per i minuti; 5 kcal
        // per litro di ossigeno.
        double netOxygen = (mets - 1) * ML_OXYGEN_PER_MET;
        double credited = Math.min(minutes, MAX_CREDITED_MINUTES);
        int netKcal = (int) Math.round(netOxygen * profile.weightKg().doubleValue() * credited
                * KCAL_PER_LITRE_OXYGEN / 1000.0);
        return RestingMetabolism.totalKcal(netKcal, durationSeconds, profile);
    }

    /** Chilocalorie per litro di ossigeno consumato: la conversione dell'ACSM. */
    private static final double KCAL_PER_LITRE_OXYGEN = 5.0;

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
     * Le ripetizioni che contano: un numero, o una forbice «8-10», che conta per il numero più basso.
     * La stessa regola del tonnellaggio in WorkoutSessionRepository.volumeLifted, e una prova le
     * tiene uguali.
     *
     * <p>La forbice è quello che il campo contiene quando la serie si spunta senza toccarla, perché
     * nasce con il testo della scheda: contata zero, una seduta intera di «8-10» non pesava niente
     * né in tonnellaggio né in calorie (scan S-074). Il più basso e non il più alto, perché è
     * quello che di sicuro è stato fatto.
     */
    static final String COUNTED_REPS = "^[0-9]{1,4}(-[0-9]{1,4})?$";
    /** Senza Keytel: MET netti (lordi meno uno) durante la serie e durante il recupero. */
    private static final BigDecimal NET_MET_EFFORT = new BigDecimal("5.0");
    private static final BigDecimal NET_MET_REST = new BigDecimal("1.5");
    /** Chili per metro per g, diviso il rendimento, in chilocalorie: 0,5 m × 9,81 / 0,20 / 4184. */
    private static final BigDecimal KCAL_PER_KG_LIFTED = new BigDecimal("0.005862");

    /** Chi si allena, per quel tanto che serve alla stima. */
    public record Athlete(BigDecimal bodyMassKg, Integer ageYears, app.myono.model.Sex sex,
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
    public Integer estimateGymKcal(app.myono.model.WorkoutSession session, Integer durationSeconds,
            Integer measuredHr, Athlete who) {
        if (who == null || who.bodyMassKg() == null || who.bodyMassKg().signum() <= 0
                || durationSeconds == null || durationSeconds <= 0) {
            return null;
        }
        int effort = 0;
        int rest = 0;
        BigDecimal tonnage = BigDecimal.ZERO;
        for (app.myono.model.WorkoutExerciseLog exercise : session.getExercises()) {
            for (app.myono.model.WorkoutSetLog set : exercise.getSets()) {
                if (!set.isCompleted()) {
                    continue;
                }
                Integer perSide = countedReps(set.getReps());
                Integer reps = perSide == null ? null : perSide * (exercise.isSingleLimb() ? 2 : 1);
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

    /**
     * Le ripetizioni di una serie: il numero, o il più basso di una forbice «8-10»; null per «max» e
     * per ciò che non è un numero.
     */
    static Integer countedReps(String reps) {
        if (reps == null || !reps.strip().matches(COUNTED_REPS)) {
            return null;
        }
        return Integer.valueOf(reps.strip().split("-")[0]);
    }

    /**
     * Keytel et al. (2005), chilocalorie al minuto dal battito, lorde.
     *
     * <p>Null quando manca uno dei quattro ingressi: la formula ha due rami per sesso, e un'eta'
     * inventata sposterebbe il risultato quanto il battito.
     */
    static BigDecimal keytelPerMinute(Integer hr, BigDecimal massKg, Integer age,
            app.myono.model.Sex sex) {
        if (hr == null || hr <= 0 || massKg == null || age == null || sex == null) {
            return null;
        }
        double h = hr;
        double w = massKg.doubleValue();
        double kj = sex == app.myono.model.Sex.MALE
                ? -55.0969 + 0.6309 * h + 0.1988 * w + 0.2017 * age
                : -20.4022 + 0.4472 * h - 0.1263 * w + 0.074 * age;
        return BigDecimal.valueOf(kj / 4.184).setScale(6, RoundingMode.HALF_UP);
    }

    private static BigDecimal minutes(int seconds) {
        return BigDecimal.valueOf(seconds).divide(BigDecimal.valueOf(60), 4, RoundingMode.HALF_UP);
    }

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
     * The MET equation itself.
     *
     * @param sport           what was done, which decides the MET; unrecognised is priced as
     *                        general conditioning
     * @param durationSeconds wall-clock length of the session
     * @param bodyMassKg      the athlete's weight, or null when they have not entered one
     * @return the estimate in kilocalories, or null when it cannot honestly be made
     */
    public Integer estimateKcal(SportType sport, Integer durationSeconds, BigDecimal bodyMassKg) {
        if (durationSeconds == null || durationSeconds <= 0
                || bodyMassKg == null || bodyMassKg.signum() <= 0) {
            return null;
        }

        BigDecimal minutes = BigDecimal.valueOf(durationSeconds)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP)
                .min(BigDecimal.valueOf(MAX_CREDITED_MINUTES));

        BigDecimal kcal = metFor(sport)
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
