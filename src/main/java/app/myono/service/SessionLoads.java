package app.myono.service;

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

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Muscle;
import app.myono.event.UnreadExercisesSeen;
import app.myono.model.BodyArea;
import app.myono.model.ExerciseLoad;
import app.myono.model.GymFocus;
import app.myono.model.SessionKind;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanExercise;
import app.myono.model.TrainingPlanSet;
import app.myono.repository.TrainingPlanExerciseRepository;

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
 *
 * <p><b>Che scheda è</b> ({@link #ofCards}, 02/11, Luca: «la creazione del piano di allenamento riconosce le schede già
 * caricate dall'utente, le identifica i distretti muscolari colpiti e che tipo di schede sono»): la forma ({@link Shape})
 * dalla parte delle serie che va alle gambe, alle spinte e alle tirate, lo scopo ({@link GymFocus}) dalle ripetizioni, e
 * se è pesante dai distretti. Lo scopo e il pesante li ha detti Luca il 02/11 (`docs/lavoro/DA-FARE.md` §65); le soglie
 * della forma sono di Claude, da rivedere con Davide:
 * <ul>
 *   <li><b>Total body</b> quando gambe e busto hanno ciascuno almeno la frazione {@value #MINOR_SIDE_SHARE} delle serie
 *       che vanno all'uno o all'altro; sotto, il lato più piccolo è un complemento e decide l'altro. Le schede total body
 *       che scrive Myono danno a ogni lato due o tre spazi su cinque, la scheda di gambe con un
 *       esercizio di braccia ne darebbe uno su sei.</li>
 *   <li><b>Spinta</b> o <b>trazione</b> quando una delle due ha almeno la frazione {@value #ONE_DIRECTION_SHARE} delle
 *       serie del busto, altrimenti <b>parte alta</b>: la trazione di Myono ne ha quattro su cinque, la parte alta tre su
 *       sei. Un esercizio scritto a mano e letto solo come «busto» ({@link ExerciseLoad#UPPER}) non dice da che parte
 *       lavora, e conta per la parte alta.</li>
 *   <li><b>Lo scopo</b>, «principalmente sul numero di rep»: la mediana delle ripetizioni dei multiarticolari (di tutte le
 *       serie, se non ce ne sono) - fino a {@value #STRENGTH_MOST_REPS} forza, fino a {@value #HYPERTROPHY_MOST_REPS}
 *       massa, oltre tenuta («forza viaggia fino a massimo 8 rep, ipertrofia da 8 a 12 rep e condizionamento sopra le 12
 *       rep», e poi «L'otto sta nella forza»: a 8 il recupero è quello della forza, 150 secondi). E tenuta comunque quando
 *       almeno la frazione {@value #BREATH_SHARE} delle serie è «a corpo libero», a tempo o a metri, o di esercizi di
 *       fiato (il core no: un plank chiude anche una scheda di forza, e non dice a cosa serve). Senza ripetizioni, dal
 *       recupero: oltre {@value #STRENGTH_REST_ABOVE} secondi forza, sotto {@value #CONDITIONING_REST_BELOW} tenuta («per
 *       ipertrofia dei rest che vanno dai 90 secondi ai 150 secondi, condizionamento dai 60 ai 90»). Il carico vicino al
 *       massimale non si legge a parte: con più di otto ripetizioni non ci si arriva, e con otto o meno è già forza.</li>
 *   <li><b>Pesante</b> quando almeno {@value #HEAVY_EXERCISES_ON_ONE_AREA} esercizi lavorano sullo stesso distretto
 *       ({@link BodyArea}, dai muscoli principali del catalogo): «una scheda che presenta due o più esercizi su un singolo
 *       distretto muscolare si può considerare una scheda pesante». Il core, il polso e il gomito non contano: due
 *       esercizi di addominali in fondo, o la presa, ci sono in quasi ogni scheda. Due esercizi scritti a mano letti come
 *       gambe sono pesanti anche senza sapere su quale distretto.</li>
 * </ul>
 * Niente modello: una scheda si riconosce dagli stessi esercizi da cui si conta il carico.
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
    static final double MINOR_SIDE_SHARE = 0.25;
    static final double ONE_DIRECTION_SHARE = 0.70;
    static final int STRENGTH_MOST_REPS = 8;
    static final int HYPERTROPHY_MOST_REPS = 12;
    static final double BREATH_SHARE = 0.5;
    static final int STRENGTH_REST_ABOVE = 150;
    static final int CONDITIONING_REST_BELOW = 90;
    static final int HEAVY_EXERCISES_ON_ONE_AREA = 2;

    /** I distretti che non fanno pesante una scheda: il core e la presa ci sono quasi sempre. */
    private static final Set<BodyArea> NOT_A_HEAVY_AREA = EnumSet.of(BodyArea.CORE, BodyArea.WRIST, BodyArea.ELBOW);

    /** «A corpo libero»: l'attrezzo del catalogo quando non c'è un peso da caricare. */
    private static final Set<CatalogExercise.Equipment> BODYWEIGHT = EnumSet.of(CatalogExercise.Equipment.BODY_ONLY,
            CatalogExercise.Equipment.NONE);

    /** Le gambe, nella forma di una scheda: anche gli isolamenti, perché qui si chiede dove va la seduta, non quanto pesa. */
    private static final Set<CatalogExercise.Pattern> LEGS = EnumSet.of(CatalogExercise.Pattern.SQUAT,
            CatalogExercise.Pattern.HINGE, CatalogExercise.Pattern.SINGLE_LEG, CatalogExercise.Pattern.KNEE_ISOLATION,
            CatalogExercise.Pattern.CALVES);

    /** Le spinte: petto, spalle e tricipiti, come una seduta di spinta. */
    private static final Set<CatalogExercise.Pattern> PUSHES = EnumSet.of(CatalogExercise.Pattern.HORIZONTAL_PUSH,
            CatalogExercise.Pattern.VERTICAL_PUSH, CatalogExercise.Pattern.CHEST_ISOLATION,
            CatalogExercise.Pattern.SHOULDER_ISOLATION, CatalogExercise.Pattern.TRICEPS);

    /** Le tirate: schiena e bicipiti, come la seduta {@code PULL}. Core, trasporti, potenza e fiato non spostano la forma. */
    private static final Set<CatalogExercise.Pattern> PULLS = EnumSet.of(CatalogExercise.Pattern.HORIZONTAL_PULL,
            CatalogExercise.Pattern.VERTICAL_PULL, CatalogExercise.Pattern.BICEPS);

    /** Una serie scritta a tempo o a metri: «40″», «30 s», «25 m», «1'». */
    private static final Pattern TIME_OR_DISTANCE = Pattern.compile("^\\s*\\d+[.,]?\\d*\\s*(″|\"|'|’|s|sec|min|m|km)\\s*$",
            Pattern.CASE_INSENSITIVE);

    /**
     * La forma di una scheda, con il suo nome ({@code plan.fixed.name.*}). Le chiavi sono nate per i nomi fissi delle
     * schede che Java scriveva senza il modello; dal 28/11 il nome di una scheda lo dà il coach, e qui restano le
     * cinque che dicono che scheda è una dell'atleta.
     */
    public enum Shape {
        FULL, UPPER, LEGS, PUSH, PULL;

        /** La chiave del nome, nelle due lingue. */
        public String key() {
            return "plan.fixed.name." + name();
        }
    }

    /**
     * Che scheda è: quello che carica, la forma, lo scopo, se è pesante e quanti esercizi ha. Il modulo del piano la
     * mostra come «GAMBE · FORZA · 6 ESERCIZI», con le chiavi di {@link #shapeKey}, {@link #focusKey} e
     * {@code plan.exerciseCount}; gli esercizi non ancora letti sono quelli del carico ({@link Load#notYetRead}). Nessuna
     * soglia arriva a chi legge.
     *
     * @param shape     null quando niente nella scheda va alle gambe o al busto: solo core, solo fiato, o niente di letto
     * @param focus     forza, massa o tenuta; null quando nessuna serie dice ripetizioni, tempo, metri o recupero
     * @param exercises tutti, letti o no
     * @param sets      le serie degli esercizi letti: a parità di distretti doppi, la scheda con più serie prende il giorno
     *                  pesante ({@code MixedWeeks})
     * @param heavy     due o più esercizi sullo stesso distretto: la scheda che può prendere il giorno pesante
     * @param heavyOn   i distretti con due o più esercizi; vuoto anche per una pesante quando i due esercizi sono scritti
     *                  a mano e letti solo come «gambe»
     */
    public record Card(Load load, Shape shape, GymFocus focus, int exercises, int sets, boolean heavy,
            Set<BodyArea> heavyOn) {

        public Card {
            heavyOn = heavyOn.isEmpty() ? Set.of() : Set.copyOf(heavyOn);
        }

        /** La chiave della forma, o null. */
        public String shapeKey() {
            return shape == null ? null : shape.key();
        }

        /** La chiave dello scopo, quella breve del modulo della scheda ({@code gym.focus.short.*}), o null. */
        public String focusKey() {
            return focus == null ? null : "gym.focus.short." + focus.id();
        }
    }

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

    /** Cosa carica ogni scheda, per id: il carico di {@link #ofCards}, dalla stessa lettura sola. */
    @Transactional(readOnly = true)
    public Map<UUID, Load> ofPlans(UUID userId, Collection<UUID> planIds) {
        Map<UUID, Load> loads = new HashMap<>();
        ofCards(userId, planIds).forEach((id, card) -> loads.put(id, card.load()));
        return loads;
    }

    /**
     * Che scheda è ognuna, per id e nell'ordine dato: una lettura sola per tutte, esercizi e serie insieme. Solo le schede
     * dell'atleta: l'id di un altro torna come una scheda vuota. Una scheda con esercizi non letti chiede di leggerli
     * ({@link UnreadExercisesSeen}, al più una volta ogni mezz'ora per atleta).
     */
    @Transactional(readOnly = true)
    public Map<UUID, Card> ofCards(UUID userId, Collection<UUID> planIds) {
        Map<UUID, Card> cards = new LinkedHashMap<>();
        if (planIds == null || planIds.isEmpty()) {
            return cards;
        }
        Map<UUID, List<TrainingPlanExercise>> byPlan = new LinkedHashMap<>();
        planIds.forEach(id -> byPlan.put(id, new ArrayList<>()));
        for (TrainingPlanExercise exercise : exercises.inPlansWithSets(userId, planIds)) {
            byPlan.computeIfAbsent(exercise.getPlanId(), id -> new ArrayList<>()).add(exercise);
        }
        boolean toRead = false;
        for (Map.Entry<UUID, List<TrainingPlanExercise>> plan : byPlan.entrySet()) {
            Card card = cardOf(plan.getValue(), catalog);
            toRead |= !card.load().notYetRead().isEmpty();
            cards.put(plan.getKey(), card);
        }
        if (toRead) {
            events.publishEvent(new UnreadExercisesSeen(userId));
        }
        return cards;
    }

    /**
     * La scheda vera, senza database. Gli esercizi non ancora letti contano fra gli esercizi e non spostano né la forma, né
     * lo scopo, né il pesante: non si sa dove vanno. Nemmeno la riga «Nuovo esercizio» appena aggiunta, che non si chiede
     * di leggere ({@link HeavyLegs#unread}) ma non è ancora un esercizio: le sue serie non dicono a cosa serve la scheda.
     */
    static Card cardOf(List<TrainingPlanExercise> all, ExerciseCatalog catalog) {
        double legs = 0;
        double pushes = 0;
        double pulls = 0;
        double upperUnsaid = 0;
        int sets = 0;
        int breath = 0;
        int typedLegs = 0;
        List<Integer> compoundReps = new ArrayList<>();
        List<Integer> anyReps = new ArrayList<>();
        List<Integer> rests = new ArrayList<>();
        Map<BodyArea, Integer> exercisesOnArea = new EnumMap<>(BodyArea.class);
        for (TrainingPlanExercise exercise : all) {
            if (exercise.needsReading()) {
                continue;
            }
            CatalogExercise linked = exercise.getCatalogId() == null ? null
                    : catalog.find(exercise.getCatalogId()).orElse(null);
            CatalogExercise.Pattern pattern = linked == null ? null : linked.pattern();
            ExerciseLoad read = exercise.getMuscleLoad();
            boolean compound = linked != null ? COMPOUND.contains(pattern) : read == ExerciseLoad.HEAVY_LEGS;
            // Il plank si tiene per secondi ed è a corpo libero, e non è fiato: il core non sposta lo scopo.
            boolean core = linked != null ? pattern == CatalogExercise.Pattern.CORE : read == ExerciseLoad.CORE;
            boolean breathing = linked != null
                    ? pattern == CatalogExercise.Pattern.CONDITIONING || !core && BODYWEIGHT.contains(linked.equipment())
                    : read == ExerciseLoad.CONDITIONING;
            if (linked != null) {
                EnumSet<BodyArea> areas = EnumSet.noneOf(BodyArea.class);
                linked.primaryMuscles().forEach(muscle -> areas.addAll(muscle.areas()));
                areas.removeAll(NOT_A_HEAVY_AREA);
                areas.forEach(area -> exercisesOnArea.merge(area, 1, Integer::sum));
            } else if (read == ExerciseLoad.HEAVY_LEGS || read == ExerciseLoad.LIGHT_LEGS) {
                typedLegs++;
            }
            for (TrainingPlanSet set : exercise.getSets()) {
                if (set.getRestSeconds() != null) {
                    rests.add(set.getRestSeconds().intValue());
                }
                sets++;
                if (linked != null ? LEGS.contains(pattern)
                        : read == ExerciseLoad.HEAVY_LEGS || read == ExerciseLoad.LIGHT_LEGS) {
                    legs++;
                } else if (linked != null && PUSHES.contains(pattern)) {
                    pushes++;
                } else if (linked != null && PULLS.contains(pattern)) {
                    pulls++;
                } else if (linked == null && read == ExerciseLoad.UPPER) {
                    upperUnsaid++;
                }
                Integer reps = repsOf(set.getReps());
                boolean timed = !core && (linked != null ? linked.dose() != CatalogExercise.Dose.REPS
                        : set.getReps() != null && TIME_OR_DISTANCE.matcher(set.getReps()).matches());
                if (breathing || timed) {
                    breath++;
                }
                if (reps != null) {
                    anyReps.add(reps);
                    if (compound) {
                        compoundReps.add(reps);
                    }
                }
            }
        }
        Set<BodyArea> heavyOn = EnumSet.noneOf(BodyArea.class);
        exercisesOnArea.forEach((area, count) -> {
            if (count >= HEAVY_EXERCISES_ON_ONE_AREA) {
                heavyOn.add(area);
            }
        });
        return new Card(ofExercises(all, catalog), shapeOf(legs, pushes, pulls, upperUnsaid),
                focusOf(sets, breath, compoundReps.isEmpty() ? anyReps : compoundReps, rests), all.size(), sets,
                !heavyOn.isEmpty() || typedLegs >= HEAVY_EXERCISES_ON_ONE_AREA, heavyOn);
    }

    /** La forma dalle serie per lato: un lato sotto {@link #MINOR_SIDE_SHARE} è un complemento, e decide l'altro. */
    static Shape shapeOf(double legs, double pushes, double pulls, double upperUnsaid) {
        double body = pushes + pulls + upperUnsaid;
        double sides = legs + body;
        if (sides == 0) {
            return null;
        }
        if (body / sides < MINOR_SIDE_SHARE) {
            return Shape.LEGS;
        }
        if (legs / sides >= MINOR_SIDE_SHARE) {
            return Shape.FULL;
        }
        if (pushes / body >= ONE_DIRECTION_SHARE) {
            return Shape.PUSH;
        }
        return pulls / body >= ONE_DIRECTION_SHARE ? Shape.PULL : Shape.UPPER;
    }

    /**
     * Lo scopo: tenuta quando il fiato è almeno {@link #BREATH_SHARE} delle serie; se no dalla mediana delle ripetizioni,
     * e senza ripetizioni da quella dei recuperi.
     */
    static GymFocus focusOf(int sets, int breath, List<Integer> reps, List<Integer> rests) {
        if (sets > 0 && breath >= sets * BREATH_SHARE) {
            return GymFocus.CONDITIONING;
        }
        if (!reps.isEmpty()) {
            double median = median(reps);
            if (median <= STRENGTH_MOST_REPS) {
                return GymFocus.STRENGTH;
            }
            return median <= HYPERTROPHY_MOST_REPS ? GymFocus.HYPERTROPHY : GymFocus.CONDITIONING;
        }
        if (rests.isEmpty()) {
            return null;
        }
        double rest = median(rests);
        if (rest > STRENGTH_REST_ABOVE) {
            return GymFocus.STRENGTH;
        }
        return rest < CONDITIONING_REST_BELOW ? GymFocus.CONDITIONING : GymFocus.HYPERTROPHY;
    }

    private static double median(List<Integer> values) {
        List<Integer> sorted = values.stream().sorted().toList();
        int half = sorted.size() / 2;
        return sorted.size() % 2 == 1 ? sorted.get(half).doubleValue() : (sorted.get(half - 1) + sorted.get(half)) / 2.0;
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
        return ofSession(sport, kind, null);
    }

    /**
     * Lo stesso, con la lettura del nome di una seduta «Altro» (14/11, {@link NamedSports}): uno sport scritto dall'atleta
     * e già letto carica quello che la lettura dice, qualunque tipo abbia la seduta - il motocross non ha un «lento». Senza
     * lettura resta la regola del 09/11, come la corsa.
     *
     * @param named la lettura del nome, o null: per ogni altro sport non conta
     */
    public static Load ofSession(SportType sport, SessionKind kind, SportLoad named) {
        if (sport == null || kind == SessionKind.REST) {
            return Load.NOTHING;
        }
        if (sport == SportType.OTHER && named != null) {
            return named.load();
        }
        boolean hard = hard(kind);
        Map<Region, Intensity> regions = new EnumMap<>(Region.class);
        switch (sport) {
            // «Altro» senza una lettura del suo nome carica come la corsa (09/11, Luca); con la lettura, sopra.
            case RUNNING, TRAIL, OTHER -> regions.put(Region.LOWER, hard ? Intensity.HEAVY : Intensity.LIGHT);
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
        return wantsFresh(sport, kind, ownLoad, null);
    }

    /**
     * Lo stesso, con la lettura del nome di una seduta «Altro»: se la lettura dice che è una seduta dura, o lo dice il suo
     * tipo, vuole freschi i distretti che carica almeno «medio» ({@link SportLoad#wantsFresh}).
     *
     * @param named la lettura del nome, o null
     */
    public static Set<Region> wantsFresh(SportType sport, SessionKind kind, Load ownLoad, SportLoad named) {
        Set<Region> fresh = EnumSet.noneOf(Region.class);
        if (sport == null) {
            return fresh;
        }
        if (sport == SportType.OTHER && named != null) {
            return named.hard() || hard(kind) ? named.wantsFresh() : fresh;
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
            case RUNNING, TRAIL, CYCLING, HIKING, OTHER -> fresh.add(Region.LOWER);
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
