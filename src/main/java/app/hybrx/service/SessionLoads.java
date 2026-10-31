package app.hybrx.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.CatalogExercise;
import app.hybrx.dto.CatalogExercise.Muscle;
import app.hybrx.event.UnreadExercisesSeen;
import app.hybrx.model.ExerciseLoad;
import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlanExercise;
import app.hybrx.model.TrainingPlanSet;
import app.hybrx.repository.TrainingPlanExerciseRepository;

/**
 * Cosa carica una seduta: i distretti colpiti e quanto, in un posto solo (31/10, Luca: «il coach deve sempre leggere tutte
 * le voci incluse nelle schede e identificare i distretti colpiti, anche con esercizi inseriti a mano», e «la palestra
 * pesante va divisa»).
 *
 * <p><b>Una scheda si legge dai suoi esercizi veri</b>, scritti dal coach, a mano o da una foto: i muscoli primari e
 * secondari del catalogo quando l'esercizio è collegato, altrimenti quello che la lettura del nome ha scritto
 * ({@link ExerciseLoad}, {@link ExerciseReader}). Un esercizio non ancora letto si nomina, e si chiede di leggerlo: non
 * è leggero, è «non si sa». <b>Una seduta senza scheda</b> si legge dal suo tipo ({@link #ofSession}).
 *
 * <p><b>Le soglie</b>, dalla letteratura sull'allenamento concorrente e sul volume, e da rivedere con Davide:
 * <ul>
 *   <li>Le serie si contano «frazionate»: una serie vale 1 per i distretti dei muscoli primari e ½ per quelli dei
 *       secondari (il conto delle meta-analisi sul volume, Schoenfeld 2017, Pelland 2024).</li>
 *   <li><b>Gambe pesanti</b>: almeno {@value #LOWER_HEAVY_SETS} serie, o almeno {@value #HEAVY_LOW_REP_SETS} serie da
 *       {@value #LOW_REPS} ripetizioni o meno di un esercizio multiarticolare (≈80% del massimale e oltre). Sopra queste
 *       quantità la fatica residua abbassa economia e prestazione della corsa per 24-48 ore (Doma e Deakin 2013; Doma,
 *       Deakin e Bentley 2017).</li>
 *   <li><b>Busto pesante</b>: almeno {@value #UPPER_HEAVY_SETS} serie, o le stesse serie basse di un multiarticolare: il
 *       busto regge più volume prima che il giorno dopo ne risenta, ed è il nuoto a pagarlo (spalle e dorsali).</li>
 *   <li><b>Medio</b> da {@value #LOWER_MODERATE_SETS} serie per le gambe e {@value #UPPER_MODERATE_SETS} per busto e
 *       core: si sente, ma non è un motivo per spostare una seduta.</li>
 * </ul>
 */
@Service
public class SessionLoads {

    /** I tre distretti che decidono la settimana: gambe, busto, core. */
    public enum Region {
        LOWER, UPPER, CORE
    }

    /** Quanto. In ordine: il confronto è l'ordinale. */
    public enum Intensity {
        LIGHT, MODERATE, HEAVY
    }

    static final int LOWER_HEAVY_SETS = 6;
    static final int LOWER_MODERATE_SETS = 3;
    static final int UPPER_HEAVY_SETS = 8;
    static final int UPPER_MODERATE_SETS = 4;
    static final int LOW_REPS = 6;
    static final int HEAVY_LOW_REP_SETS = 3;

    /** Gli schemi multiarticolari: le serie basse di questi sono quelle che pesano il giorno dopo. */
    private static final Set<CatalogExercise.Pattern> COMPOUND = EnumSet.of(CatalogExercise.Pattern.SQUAT,
            CatalogExercise.Pattern.HINGE, CatalogExercise.Pattern.SINGLE_LEG, CatalogExercise.Pattern.HORIZONTAL_PUSH,
            CatalogExercise.Pattern.VERTICAL_PUSH, CatalogExercise.Pattern.HORIZONTAL_PULL,
            CatalogExercise.Pattern.VERTICAL_PULL, CatalogExercise.Pattern.POWER);

    /** Le ripetizioni come si scrivono in una scheda: «5», «3-5», «8/10»; il primo numero. «30″» non sono ripetizioni. */
    private static final Pattern REPS = Pattern.compile("^\\s*(\\d{1,3})\\s*(?:[-–/x]\\s*\\d{1,3})?\\s*$");

    /**
     * Quello che una seduta carica.
     *
     * @param regions      quanto per distretto; un distretto assente non è caricato
     * @param muscleSets   le serie frazionate per muscolo, dagli esercizi collegati al catalogo; vuoto senza scheda
     * @param notYetRead   gli esercizi di cui non si sa ancora cosa caricano, per nome
     * @param known        falso per una palestra senza scheda: non si sa niente, e costa come se caricasse
     */
    public record Load(Map<Region, Intensity> regions, Map<Muscle, Double> muscleSets, List<String> notYetRead,
            boolean known) {

        public Load {
            regions = regions.isEmpty() ? Map.of() : Map.copyOf(regions);
            muscleSets = Map.copyOf(muscleSets);
            notYetRead = List.copyOf(notYetRead);
        }

        /** Niente: un riposo. */
        public static final Load NOTHING = new Load(Map.of(), Map.of(), List.of(), true);

        /** Una palestra di cui non si sa niente. */
        public static final Load UNKNOWN = new Load(Map.of(), Map.of(), List.of(), false);

        public Intensity of(Region region) {
            return regions.get(region);
        }

        /** Pesante su questo distretto. */
        public boolean heavy(Region region) {
            return of(region) == Intensity.HEAVY;
        }

        /** Pesante, o di cui non si sa ancora abbastanza per dire di no. */
        public Boolean heavyOrUnknown(Region region) {
            if (heavy(region)) {
                return Boolean.TRUE;
            }
            return !known || !notYetRead.isEmpty() ? null : Boolean.FALSE;
        }
    }

    private final TrainingPlanExerciseRepository exercises;
    private final ExerciseCatalog catalog;
    private final ApplicationEventPublisher events;

    public SessionLoads(TrainingPlanExerciseRepository exercises, ExerciseCatalog catalog,
            ApplicationEventPublisher events) {
        this.exercises = exercises;
        this.catalog = catalog;
        this.events = events;
    }

    /**
     * Cosa carica ogni scheda, per id: una lettura sola per tutte. Una scheda con esercizi non letti chiede di leggerli
     * ({@link UnreadExercisesSeen}, al più una volta ogni mezz'ora per atleta).
     */
    @Transactional(readOnly = true)
    public Map<UUID, Load> ofPlans(UUID userId, Collection<UUID> planIds) {
        Map<UUID, Load> loads = new HashMap<>();
        if (planIds == null || planIds.isEmpty()) {
            return loads;
        }
        Map<UUID, List<TrainingPlanExercise>> byPlan = new LinkedHashMap<>();
        planIds.forEach(id -> byPlan.put(id, new ArrayList<>()));
        for (TrainingPlanExercise exercise : exercises.inPlansWithSets(userId, planIds)) {
            byPlan.computeIfAbsent(exercise.getPlanId(), id -> new ArrayList<>()).add(exercise);
        }
        boolean toRead = false;
        for (Map.Entry<UUID, List<TrainingPlanExercise>> plan : byPlan.entrySet()) {
            Load load = ofExercises(plan.getValue(), catalog);
            toRead |= !load.notYetRead().isEmpty();
            loads.put(plan.getKey(), load);
        }
        if (toRead) {
            events.publishEvent(new UnreadExercisesSeen(userId));
        }
        return loads;
    }

    /** I muscoli di un esercizio: primari a 1, secondari a ½. Vuoto quando non è nel catalogo. */
    private static Map<Muscle, Double> musclesOf(CatalogExercise linked) {
        Map<Muscle, Double> weights = new EnumMap<>(Muscle.class);
        if (linked == null) {
            return weights;
        }
        linked.secondaryMuscles().forEach(muscle -> weights.put(muscle, 0.5));
        linked.primaryMuscles().forEach(muscle -> weights.put(muscle, 1.0));
        return weights;
    }

    /** Il distretto di un muscolo. */
    static Region regionOf(Muscle muscle) {
        return switch (muscle) {
            case QUADRICEPS, HAMSTRINGS, GLUTES, CALVES, ADDUCTORS, ABDUCTORS, TIBIALIS -> Region.LOWER;
            case ABDOMINALS, LOWER_BACK -> Region.CORE;
            default -> Region.UPPER;
        };
    }

    /** Quanto pesa un esercizio su ogni distretto, per serie: il muscolo più coinvolto del distretto decide. */
    private static Map<Region, Double> regionsOf(Map<Muscle, Double> muscles, ExerciseLoad read) {
        Map<Region, Double> weights = new EnumMap<>(Region.class);
        muscles.forEach((muscle, weight) -> weights.merge(regionOf(muscle), weight, Math::max));
        if (!weights.isEmpty() || read == null) {
            return weights;
        }
        // Senza catalogo, quello che la lettura del nome ha detto: un distretto intero, o niente per fiato e «altro».
        switch (read) {
            case HEAVY_LEGS, LIGHT_LEGS -> weights.put(Region.LOWER, 1.0);
            case UPPER -> weights.put(Region.UPPER, 1.0);
            case CORE -> weights.put(Region.CORE, 1.0);
            default -> {
                // CONDITIONING e OTHER: fiato, non carico.
            }
        }
        return weights;
    }

    /** Il numero di ripetizioni di una serie, se è un numero di ripetizioni; null per «30″» o un testo. */
    static Integer repsOf(String typed) {
        if (typed == null) {
            return null;
        }
        Matcher reps = REPS.matcher(typed);
        return reps.matches() ? Integer.valueOf(reps.group(1)) : null;
    }

    /** Il conto vero, senza database: le serie frazionate per distretto e per muscolo, e le serie basse dei multiarticolari. */
    static Load ofExercises(List<TrainingPlanExercise> all, ExerciseCatalog catalog) {
        Map<Region, Double> sets = new EnumMap<>(Region.class);
        Map<Region, Integer> lowRep = new EnumMap<>(Region.class);
        Map<Muscle, Double> muscleSets = new EnumMap<>(Muscle.class);
        List<String> unread = new ArrayList<>();
        for (TrainingPlanExercise exercise : all) {
            if (HeavyLegs.unread(exercise)) {
                unread.add(exercise.getName());
                continue;
            }
            CatalogExercise linked = exercise.getCatalogId() == null ? null
                    : catalog.find(exercise.getCatalogId()).orElse(null);
            Map<Muscle, Double> muscles = musclesOf(linked);
            Map<Region, Double> regions = regionsOf(muscles, exercise.getMuscleLoad());
            boolean compound = linked != null ? COMPOUND.contains(linked.pattern())
                    : exercise.getMuscleLoad() == ExerciseLoad.HEAVY_LEGS;
            for (TrainingPlanSet set : exercise.getSets()) {
                regions.forEach((region, weight) -> sets.merge(region, weight, Double::sum));
                muscles.forEach((muscle, weight) -> muscleSets.merge(muscle, weight, Double::sum));
                Integer reps = repsOf(set.getReps());
                if (compound && reps != null && reps <= LOW_REPS) {
                    regions.forEach((region, weight) -> {
                        if (weight >= 1.0) {
                            lowRep.merge(region, 1, Integer::sum);
                        }
                    });
                }
            }
        }
        Map<Region, Intensity> levels = new EnumMap<>(Region.class);
        sets.forEach((region, count) -> levels.put(region, intensity(region, count, lowRep.getOrDefault(region, 0))));
        return new Load(levels, muscleSets, unread, true);
    }

    /** La soglia di un distretto, sulle serie frazionate e sulle serie basse dei multiarticolari. */
    static Intensity intensity(Region region, double sets, int lowRepSets) {
        int heavy = region == Region.LOWER ? LOWER_HEAVY_SETS : UPPER_HEAVY_SETS;
        int moderate = region == Region.LOWER ? LOWER_MODERATE_SETS : UPPER_MODERATE_SETS;
        if (sets >= heavy || lowRepSets >= HEAVY_LOW_REP_SETS) {
            return Intensity.HEAVY;
        }
        return sets >= moderate ? Intensity.MODERATE : Intensity.LIGHT;
    }

    /** Se una seduta di questo tipo è dura: le ripetute, il lungo, la corsa dopo la palestra, la gara, un WOD. */
    static boolean hard(SessionKind kind) {
        return kind == SessionKind.QUALITY || kind == SessionKind.LONG_RUN || kind == SessionKind.COMPROMISED
                || kind == SessionKind.RACE || kind == SessionKind.METCON;
    }

    /**
     * Una seduta senza scheda, dal suo tipo. La corsa dura carica le gambe per la parte eccentrica (di più in discesa, il
     * trail), la bici e il trekking meno; il nuoto spalle e dorsali; Hyrox e OCR gambe soprattutto, con spinte e
     * trazioni; il CrossFit tutto. Una palestra senza scheda non si sa.
     */
    public static Load ofSession(SportType sport, SessionKind kind) {
        if (sport == null || kind == SessionKind.REST) {
            return Load.NOTHING;
        }
        boolean hard = hard(kind);
        Map<Region, Intensity> regions = new EnumMap<>(Region.class);
        switch (sport) {
            case RUNNING, TRAIL -> regions.put(Region.LOWER, hard ? Intensity.HEAVY : Intensity.LIGHT);
            case CYCLING, HIKING -> regions.put(Region.LOWER, hard ? Intensity.MODERATE : Intensity.LIGHT);
            case WALKING -> regions.put(Region.LOWER, Intensity.LIGHT);
            case SWIMMING -> regions.put(Region.UPPER, hard ? Intensity.MODERATE : Intensity.LIGHT);
            case HYROX, OCR -> {
                regions.put(Region.LOWER, hard ? Intensity.HEAVY : Intensity.MODERATE);
                regions.put(Region.UPPER, Intensity.MODERATE);
                regions.put(Region.CORE, Intensity.MODERATE);
            }
            case CROSSFIT -> {
                regions.put(Region.LOWER, Intensity.HEAVY);
                regions.put(Region.UPPER, Intensity.HEAVY);
                regions.put(Region.CORE, Intensity.MODERATE);
            }
            case STRENGTH, TRAINING -> {
                return Load.UNKNOWN;
            }
            default -> {
                return Load.NOTHING;
            }
        }
        return new Load(regions, Map.of(), List.of(), true);
    }

    /**
     * I distretti che una seduta vuole freschi: la corsa, la bici e il trekking duri le gambe; il nuoto duro il busto; Hyrox,
     * OCR e CrossFit duri tutti e due. Una palestra vuole freschi i distretti che carica pesante.
     */
    public static Set<Region> wantsFresh(SportType sport, SessionKind kind, Load ownLoad) {
        Set<Region> fresh = EnumSet.noneOf(Region.class);
        if (sport == null) {
            return fresh;
        }
        if (sport == SportType.STRENGTH || sport == SportType.TRAINING) {
            for (Region region : Region.values()) {
                if (ownLoad != null && ownLoad.heavy(region)) {
                    fresh.add(region);
                }
            }
            return fresh;
        }
        if (!hard(kind)) {
            return fresh;
        }
        switch (sport) {
            case RUNNING, TRAIL, CYCLING, HIKING -> fresh.add(Region.LOWER);
            case SWIMMING -> fresh.add(Region.UPPER);
            case HYROX, OCR, CROSSFIT -> {
                fresh.add(Region.LOWER);
                fresh.add(Region.UPPER);
            }
            default -> {
                // il resto non chiede niente di fresco
            }
        }
        return fresh;
    }

    /**
     * La riga per il coach, in inglese come il resto del contesto: i distretti e quanto, i muscoli con le serie, e gli
     * esercizi non ancora letti. «heavy» vuol dire sopra le soglie di questa classe, e lo dice.
     */
    public static String describe(Load load) {
        if (!load.known()) {
            return "what it loads is not known: no schedule is attached";
        }
        List<String> parts = new ArrayList<>();
        for (Region region : Region.values()) {
            Intensity level = load.of(region);
            if (level != null) {
                parts.add(regionName(region) + " " + level.name().toLowerCase(Locale.ROOT));
            }
        }
        String text = parts.isEmpty() ? "no muscle load" : String.join(", ", parts);
        if (!load.muscleSets().isEmpty()) {
            text += " (sets per muscle: " + load.muscleSets().entrySet().stream()
                    .sorted(Map.Entry.<Muscle, Double>comparingByValue().reversed())
                    .map(entry -> entry.getKey().name().toLowerCase(Locale.ROOT).replace('_', ' ') + " "
                            + trimmed(entry.getValue()))
                    .reduce((a, b) -> a + ", " + b).orElse("") + ")";
        }
        if (!load.notYetRead().isEmpty()) {
            text += "; not read yet, so their load is unknown: " + String.join(", ", load.notYetRead());
        }
        return text;
    }

    private static String regionName(Region region) {
        return switch (region) {
            case LOWER -> "legs";
            case UPPER -> "upper body";
            case CORE -> "core";
        };
    }

    private static String trimmed(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }
}
