package app.myono.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import app.myono.dto.CatalogExercise.Pattern;
import app.myono.dto.CatalogExercise.Role;
import app.myono.dto.GymNeeds;
import app.myono.dto.GymWishes;
import app.myono.model.GymExperience;
import app.myono.model.GymFocus;
import app.myono.model.GymSplit;
import app.myono.model.SportType;

/**
 * Lo scheletro della settimana in palestra, come lo imposta un personal trainer: il passo C del piano (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §5 e §6). Tutto in Java, niente database e niente modello: la divisione dai giorni,
 * gli spazi di ogni seduta per schema di movimento e nell'ordine giusto, serie, ripetizioni e recuperi dalle tabelle,
 * lo spazio della disciplina, le gambe leggere il giorno prima di una seduta dura, e i minuti. Gli esercizi li mettono
 * dopo i candidati ({@link GymCandidates}).
 *
 * <p><b>I numeri sono proposte da confermare con Davide</b> (`docs/lavoro/DA-FARE.md` §33), scritti da Claude dalle
 * fonti del piano su delega di Luca, come le regole dei piani del 03/10. Ognuno sta in una costante o in una tabella
 * qui, con il perché accanto: una regola nuova è una riga qui, non una frase in un prompt.
 */
public final class GymSkeleton {

    private GymSkeleton() {
    }

    /** Il riscaldamento: generale, poi due serie leggere sul primo principale (§5.8). Fuori dagli spazi. */
    static final int WARM_UP_MINUTES = 8;

    /** Quanto dura una serie, recupero escluso: circa quaranta secondi di lavoro (§5.6). */
    static final int WORK_SECONDS = 40;

    /** Gli schemi multiarticolari: i primi due di una seduta sono i principali, gli altri i secondari (§5.4). */
    static final Set<Pattern> COMPOUND = Set.of(Pattern.SQUAT, Pattern.HINGE, Pattern.SINGLE_LEG,
            Pattern.HORIZONTAL_PUSH, Pattern.VERTICAL_PUSH, Pattern.HORIZONTAL_PULL, Pattern.VERTICAL_PULL,
            Pattern.POWER);

    /** Le sedute: ognuna è una lista di schemi, nell'ordine in cui si fanno (§5.3). */
    public enum Kind {
        FULL_A(Pattern.SQUAT, Pattern.HORIZONTAL_PUSH, Pattern.HINGE, Pattern.VERTICAL_PULL, Pattern.SINGLE_LEG,
                Pattern.CORE),
        FULL_B(Pattern.HINGE, Pattern.VERTICAL_PUSH, Pattern.SQUAT, Pattern.HORIZONTAL_PULL, Pattern.SINGLE_LEG,
                Pattern.CORE),
        FULL_C(Pattern.SINGLE_LEG, Pattern.HORIZONTAL_PUSH, Pattern.HINGE, Pattern.HORIZONTAL_PULL,
                Pattern.SHOULDER_ISOLATION, Pattern.CORE),
        UPPER(Pattern.HORIZONTAL_PUSH, Pattern.HORIZONTAL_PULL, Pattern.VERTICAL_PUSH, Pattern.VERTICAL_PULL,
                Pattern.BICEPS, Pattern.TRICEPS),
        LOWER(Pattern.SQUAT, Pattern.HINGE, Pattern.SINGLE_LEG, Pattern.KNEE_ISOLATION, Pattern.CALVES, Pattern.CORE),
        PUSH(Pattern.HORIZONTAL_PUSH, Pattern.VERTICAL_PUSH, Pattern.HORIZONTAL_PUSH, Pattern.CHEST_ISOLATION,
                Pattern.SHOULDER_ISOLATION, Pattern.TRICEPS),
        PULL(Pattern.VERTICAL_PULL, Pattern.HORIZONTAL_PULL, Pattern.HORIZONTAL_PULL, Pattern.SHOULDER_ISOLATION,
                Pattern.BICEPS, Pattern.CORE),
        LEGS(Pattern.SQUAT, Pattern.HINGE, Pattern.SINGLE_LEG, Pattern.KNEE_ISOLATION, Pattern.CALVES, Pattern.CORE),
        CHEST(Pattern.HORIZONTAL_PUSH, Pattern.HORIZONTAL_PUSH, Pattern.CHEST_ISOLATION, Pattern.TRICEPS,
                Pattern.CORE),
        BACK(Pattern.VERTICAL_PULL, Pattern.HORIZONTAL_PULL, Pattern.HORIZONTAL_PULL, Pattern.BICEPS, Pattern.CORE),
        SHOULDERS(Pattern.VERTICAL_PUSH, Pattern.SHOULDER_ISOLATION, Pattern.SHOULDER_ISOLATION,
                Pattern.SHOULDER_ISOLATION, Pattern.CORE),
        ARMS(Pattern.BICEPS, Pattern.TRICEPS, Pattern.BICEPS, Pattern.TRICEPS, Pattern.CORE);

        private final List<Pattern> patterns;

        Kind(Pattern... patterns) {
            this.patterns = List.of(patterns);
        }

        public List<Pattern> patterns() {
            return patterns;
        }
    }

    /**
     * Uno spazio da riempire con un esercizio.
     *
     * @param pattern       lo schema; null per lo spazio della disciplina, che prende qualunque schema la serva
     * @param role          principale, secondario o accessorio: decide serie e ripetizioni, e cosa si toglie per primo
     * @param discipline    la disciplina che lo spazio serve, o null
     * @param sets          le serie
     * @param reps          le ripetizioni come si scrivono sulla scheda («10»), per un esercizio che si conta a
     *                      ripetizioni; per gli altri {@link #dose}
     * @param restSeconds   il recupero fra le serie
     * @param lightLegsOnly niente gambe pesanti: il giorno prima di una seduta dura
     * @param asked         chiesto dall'atleta per ogni seduta ({@link GymWishes#everySession}): non si toglie mai
     */
    public record Slot(Pattern pattern, Role role, SportType discipline, int sets, String reps, int restSeconds,
            boolean lightLegsOnly, boolean asked) {

        /** Uno spazio dello scheletro, non chiesto dall'atleta. */
        public Slot(Pattern pattern, Role role, SportType discipline, int sets, String reps, int restSeconds,
                boolean lightLegsOnly) {
            this(pattern, role, discipline, sets, reps, restSeconds, lightLegsOnly, false);
        }

        /** Quanto si fa in una serie di questo esercizio: ripetizioni, secondi o metri. */
        public String dose(app.myono.dto.CatalogExercise exercise) {
            return switch (exercise.dose()) {
                case REPS -> reps;
                case SECONDS -> "40\"";
                case METRES -> "25 m";
            };
        }

        /**
         * Il recupero fra le serie di questo esercizio: quello dello spazio, dalle ripetizioni; per un esercizio a tempo o
         * a metri, che è condizionamento, il più corto della griglia ({@link GymSkeleton#restFor}).
         */
        public int rest(app.myono.dto.CatalogExercise exercise) {
            return exercise.dose() == app.myono.dto.CatalogExercise.Dose.REPS ? restSeconds
                    : app.myono.dto.SetFields.LEAST_GRID_REST;
        }

        /**
         * Il tempo che lo spazio prende, in secondi: serie per lavoro più recupero. Nello spazio a una gamba il lavoro di
         * ogni serie conta due volte, una per lato: lo scheletro conta i minuti prima di sapere l'esercizio, e nel
         * catalogo 12 esercizi su 13 di quello schema sono a un lato (05/10, Luca: «scrivila ora»; la rivede Davide).
         */
        int seconds() {
            int work = pattern == Pattern.SINGLE_LEG ? 2 * WORK_SECONDS : WORK_SECONDS;
            return sets * (work + restSeconds);
        }
    }

    /**
     * Una scheda dello scheletro.
     *
     * @param kind  che seduta è
     * @param days  i giorni in cui si fa: uno, o tutti con una scheda sola
     * @param slots gli spazi, nell'ordine in cui si fanno
     */
    public record Card(Kind kind, List<DayOfWeek> days, List<Slot> slots) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Card {
            days = days == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(days));
            slots = slots == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(slots));
        }
    }

    /**
     * Serie, ripetizioni e recuperi per scopo (§5.5): i principali, e tutto il resto. Un secondario ha le serie dei
     * principali meno una e le ripetizioni degli accessori. **Un numero solo, mai un intervallo** (Luca, 14/10: «le schede
     * proposte devono avere rep fisse, non range 6-10 o 10-15»): il centro dell'intervallo di prima, arrotondato al numero
     * che si usa in sala (6-10 è 8, 10-15 è 12); così anche i secondi (40″) e i metri (25 m).
     */
    record Dosage(int mainSets, String mainReps, int otherSets, String otherReps) {

        /** Il recupero dei principali, dalle loro ripetizioni ({@link #restFor}). */
        int mainRest() {
            return restFor(mainReps);
        }

        /** Il recupero di tutto il resto. */
        int otherRest() {
            return restFor(otherReps);
        }
    }

    /**
     * Il recupero di una serie dalle sue ripetizioni, con le regole di Luca (02/11): <i>«forza viaggia fino a massimo 8
     * rep»</i>, <i>«per 8 rep deve avere 150 secondi di rest, sotto le 8 rep 180 secondi»</i>, ipertrofia da 9 a 12 <i>«dai 90
     * secondi ai 150»</i> - 120 fino a 10 ripetizioni, 90 a 11 e 12 - e condizionamento oltre le 12 <i>«dai 60 ai 90»</i>, 60.
     * Sempre sulla griglia delle schede ({@link app.myono.dto.SetFields#restGrid}): fino al 02/11 la forza da 5 aveva 150 e
     * gli altri 75, 105 e 45, fuori griglia.
     */
    static int restFor(String reps) {
        int n = Integer.parseInt(reps);
        if (n < 8) {
            return 180;
        }
        if (n == 8) {
            return 150;
        }
        if (n <= 10) {
            return 120;
        }
        return n <= 12 ? 90 : 60;
    }

    /** Il principiante, qualunque scopo: 1-3 serie da 10 (l'intervallo 8-12 di ACSM 2009). */
    static final Dosage BEGINNER = new Dosage(3, "10", 2, "12");

    static Dosage dosage(GymFocus focus, GymExperience experience) {
        if (experience == GymExperience.BEGINNER && focus != GymFocus.COMING_BACK) {
            return BEGINNER;
        }
        return switch (focus) {
            // Carichi pesanti e recuperi lunghi sui principali, pochi accessori (ACSM 2026).
            case STRENGTH -> new Dosage(4, "5", 3, "8");
            // Piu' volume, ripetizioni medie (Schoenfeld 2017).
            case HYPERTROPHY -> new Dosage(4, "8", 3, "12");
            // Tenere il muscolo con recuperi corti.
            case FAT_LOSS -> new Dosage(3, "10", 3, "15");
            // Lontano dal cedimento, il volume si ricostruisce piano.
            case COMING_BACK -> new Dosage(2, "10", 2, "12");
            // La palestra al servizio di un altro sport, e Myono che decide per chi non ha scelto.
            case CONDITIONING, COACH_DECIDES -> new Dosage(3, "8", 2, "12");
        };
    }

    /** Le schede della settimana per questo atleta. */
    public static List<Card> of(GymNeeds needs) {
        List<DayOfWeek> days = needs.days().isEmpty() ? List.of(DayOfWeek.MONDAY) : needs.days();
        List<Card> cards = new ArrayList<>();
        if (needs.oneCard()) {
            // Una scheda per tutti i giorni: leggera se uno solo dei suoi giorni lo chiede, perche' e' la stessa.
            boolean light = days.stream().anyMatch(needs.lightLegsDays()::contains);
            cards.add(new Card(Kind.FULL_A, days, slots(Kind.FULL_A, needs, light)));
            return cards;
        }
        List<Kind> kinds = kinds(needs, days.size());
        for (int i = 0; i < days.size(); i++) {
            DayOfWeek day = days.get(i);
            Kind kind = kinds.get(i);
            cards.add(new Card(kind, List.of(day), slots(kind, needs, needs.lightLegsDays().contains(day))));
        }
        return cards;
    }

    /**
     * La divisione (§5.2). Quella scelta dall'atleta si rispetta; quando decide Myono, dai giorni, dall'esperienza e
     * dallo scopo - e chi corre da tre volte a settimana non ha mai un giorno di sole gambe. Accanto alle schede
     * dell'atleta, quelle che le completano ({@link #complementing}, 03/11).
     */
    static List<Kind> kinds(GymNeeds needs, int count) {
        if (needs.split() == GymSplit.COACH_DECIDES && !needs.alongside().isEmpty()) {
            return complementing(needs.alongside(), count);
        }
        List<Kind> cycle = switch (needs.split()) {
            case FULL_BODY -> List.of(Kind.FULL_A, Kind.FULL_B, Kind.FULL_C);
            case UPPER_LOWER -> List.of(Kind.UPPER, Kind.LOWER);
            case PUSH_PULL_LEGS -> List.of(Kind.PUSH, Kind.PULL, Kind.LEGS);
            case BY_MUSCLE_GROUP -> List.of(Kind.CHEST, Kind.BACK, Kind.LEGS, Kind.SHOULDERS, Kind.ARMS);
            case COACH_DECIDES -> decided(needs, count);
        };
        List<Kind> kinds = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            kinds.add(cycle.get(i % cycle.size()));
        }
        return kinds;
    }

    /**
     * Le sedute che completano le schede dell'atleta (03/11, Luca: <i>«Myono che scrive le schede mancanti deve guardare
     * che tipo di schede hai già (hai Gambe → scrive una parte alta)»</i>): le schede che mancano a un piano si scrivono
     * nella famiglia di quelle che ci sono, e coprono per prime i distretti che nessuna copre - gambe, spinta, tirata.
     *
     * <table>
     *   <caption>La famiglia, dalle schede dell'atleta</caption>
     *   <tr><th>Ha</th><th>Scrive</th></tr>
     *   <tr><td>un total body</td><td>total body, le varianti che mancano (A, B, C)</td></tr>
     *   <tr><td>una parte alta</td><td>parte alta e parte bassa</td></tr>
     *   <tr><td>solo gambe, e ne manca una</td><td>una parte alta</td></tr>
     *   <tr><td>gambe, spinta o tirata</td><td>spinta, tirata e gambe</td></tr>
     * </table>
     *
     * <p>Dentro la famiglia, una alla volta, la seduta che ha meno schede, contando quelle dell'atleta (a parità l'ordine
     * della famiglia): ha gambe → spinta e tirata; ha spinta e tirata → gambe. Le regole del giorno pesante e delle gambe
     * prima di una seduta dura restano quelle di sempre: il giorno lo sceglie il piano ({@code MixedWeeks}), e lo spazio
     * leggero lo scheletro ({@link #slots}). Una proposta da rivedere con Davide, come gli altri numeri di questa classe.
     *
     * @param alongside le forme delle schede dell'atleta, nell'ordine spuntato, senza i null
     * @param count     quante schede scrivere
     */
    static List<Kind> complementing(List<SessionLoads.Shape> alongside, int count) {
        List<Kind> family;
        java.util.Map<Kind, Integer> taken = new java.util.EnumMap<>(Kind.class);
        if (alongside.contains(SessionLoads.Shape.FULL)) {
            family = List.of(Kind.FULL_A, Kind.FULL_B, Kind.FULL_C);
            // Ogni total body dell'atleta prende una variante, nell'ordine: le nuove sono le altre.
            long fulls = alongside.stream().filter(shape -> shape == SessionLoads.Shape.FULL).count();
            for (int i = 0; i < fulls; i++) {
                taken.merge(family.get(i % family.size()), 1, Integer::sum);
            }
        } else if (alongside.contains(SessionLoads.Shape.UPPER)
                || count == 1 && alongside.stream().allMatch(shape -> shape == SessionLoads.Shape.LEGS)) {
            family = List.of(Kind.UPPER, Kind.LOWER);
            alongside.forEach(shape -> taken.merge(shape == SessionLoads.Shape.LEGS ? Kind.LOWER : Kind.UPPER, 1,
                    Integer::sum));
        } else {
            family = List.of(Kind.PUSH, Kind.PULL, Kind.LEGS);
            alongside.forEach(shape -> taken.merge(switch (shape) {
                case PUSH -> Kind.PUSH;
                case PULL -> Kind.PULL;
                default -> Kind.LEGS;
            }, 1, Integer::sum));
        }
        List<Kind> kinds = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Kind next = family.stream().min(java.util.Comparator.comparingInt(kind -> taken.getOrDefault(kind, 0)))
                    .orElseThrow();
            taken.merge(next, 1, Integer::sum);
            kinds.add(next);
        }
        return kinds;
    }

    private static List<Kind> decided(GymNeeds needs, int count) {
        boolean beginner = needs.experienceDecided() == GymExperience.BEGINNER;
        boolean runner = needs.runningSessions() >= GymNeeds.RUNNER_SESSIONS;
        boolean mass = needs.focusDecided() == GymFocus.HYPERTROPHY;
        return switch (count) {
            case 1 -> List.of(Kind.FULL_A);
            case 2 -> List.of(Kind.FULL_A, Kind.FULL_B);
            case 3 -> mass && !beginner && !runner ? List.of(Kind.PUSH, Kind.PULL, Kind.LEGS)
                    : List.of(Kind.FULL_A, Kind.FULL_B, Kind.FULL_C);
            case 4 -> List.of(Kind.UPPER, Kind.LOWER, Kind.UPPER, Kind.LOWER);
            case 5 -> beginner || runner ? List.of(Kind.UPPER, Kind.LOWER, Kind.FULL_A, Kind.UPPER, Kind.LOWER)
                    : List.of(Kind.UPPER, Kind.LOWER, Kind.PUSH, Kind.PULL, Kind.LEGS);
            default -> runner ? List.of(Kind.UPPER, Kind.LOWER, Kind.FULL_A, Kind.UPPER, Kind.LOWER, Kind.FULL_B)
                    : List.of(Kind.PUSH, Kind.PULL, Kind.LEGS);
        };
    }

    /**
     * Gli accessori che completano una seduta quando l'atleta chiede più esercizi di quanti lo scheletro ne mette (14/10,
     * Luca: «accessori dei muscoli della seduta»): per ogni multiarticolare, gli isolamenti dei muscoli che lavora - la
     * spinta il petto e i tricipiti, la tirata i bicipiti e le spalle dietro, lo squat i quadricipiti e i polpacci, lo
     * stacco i femorali. Una proposta da confermare con Davide, come gli altri numeri di questa classe.
     */
    static final java.util.Map<Pattern, List<Pattern>> COMPLETES = java.util.Map.of(
            Pattern.HORIZONTAL_PUSH, List.of(Pattern.CHEST_ISOLATION, Pattern.TRICEPS),
            Pattern.VERTICAL_PUSH, List.of(Pattern.SHOULDER_ISOLATION, Pattern.TRICEPS),
            Pattern.HORIZONTAL_PULL, List.of(Pattern.BICEPS, Pattern.SHOULDER_ISOLATION),
            Pattern.VERTICAL_PULL, List.of(Pattern.BICEPS, Pattern.SHOULDER_ISOLATION),
            Pattern.SQUAT, List.of(Pattern.KNEE_ISOLATION, Pattern.CALVES),
            Pattern.HINGE, List.of(Pattern.KNEE_ISOLATION),
            Pattern.SINGLE_LEG, List.of(Pattern.CALVES));

    /**
     * Gli spazi di una seduta: gli schemi del tipo, con il ruolo dal loro posto; quelli che l'atleta chiede in ogni seduta
     * (14/10); lo spazio della disciplina dopo i multiarticolari e prima del core (due se l'obiettivo è quello sport); le
     * serie dallo scopo, una in meno sui principali vicino alla gara o con un recupero basso; un accessorio in meno a chi
     * salta spesso o vicino alla gara; i minuti, togliendo prima gli accessori e mai un principale né uno chiesto; e gli
     * esercizi che l'atleta chiede almeno, che vincono sui minuti (Luca, 14/10).
     */
    static List<Slot> slots(Kind kind, GymNeeds needs, boolean light) {
        Dosage dosage = dosage(needs.focusDecided(), needs.experienceDecided());
        int mainSets = dosage.mainSets() - (needs.raceSoon() || needs.lowRecovery() ? 1 : 0);
        mainSets = Math.max(2, mainSets);
        List<Slot> slots = new ArrayList<>();
        int compounds = 0;
        // Una spalla da proteggere non cambia lo scheletro: i candidati tolgono quello che va sopra la testa, e lo
        // schema che resta senza candidati prende il posto del suo vicino (GymCandidates.INSTEAD).
        for (Pattern pattern : kind.patterns()) {
            Role role;
            if (COMPOUND.contains(pattern)) {
                role = compounds < 2 ? Role.MAIN : Role.ASSISTANCE;
                compounds++;
            } else {
                role = Role.ACCESSORY;
            }
            slots.add(slot(pattern, role, null, dosage, mainSets, light));
        }
        // Quello che l'atleta vuole in ogni seduta e lo scheletro non ha: un accessorio prima del core, o il core in fondo.
        GymWishes wishes = needs.wishes();
        for (Pattern pattern : Pattern.values()) {
            if (!wishes.everySession().contains(pattern)) {
                continue;
            }
            boolean there = false;
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i).pattern() == pattern) {
                    slots.set(i, asked(slots.get(i)));
                    there = true;
                }
            }
            if (!there) {
                slots.add(beforeCore(slots, pattern), asked(slot(pattern, Role.ACCESSORY, null, dosage, mainSets, light)));
            }
        }

        SportType discipline = needs.mainDiscipline();
        if (discipline != null) {
            int at = slots.size();
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i).pattern() == Pattern.CORE) {
                    at = i;
                    break;
                }
            }
            int howMany = discipline == needs.goalSport() ? 2 : 1;
            for (int i = 0; i < howMany; i++) {
                slots.add(at, slot(null, Role.ACCESSORY, discipline, dosage, mainSets, light));
            }
        }

        int least = wishes.minExercises();
        if ((needs.lowAdherence() || needs.raceSoon()) && slots.size() > least) {
            dropOneAccessory(slots);
        }
        int budget = Math.max(0, needs.minutes() - WARM_UP_MINUTES) * 60;
        while (slots.stream().mapToInt(Slot::seconds).sum() > budget && slots.size() > least
                && dropOneAccessory(slots)) {
            // Toglie dal fondo finche' la seduta sta nei minuti, ma non sotto gli esercizi chiesti.
        }
        while (least == 0 && slots.stream().mapToInt(Slot::seconds).sum() > budget && oneSetLess(slots)) {
            // Con i recuperi della forza (150 e 180 secondi, Luca 02/11) due principali da quattro serie non stanno in
            // mezz'ora anche senza accessori: una serie in meno al più lungo, mai sotto due. Non quando l'atleta ha
            // chiesto quanti esercizi almeno: lì la richiesta vince sui minuti (14/10).
        }
        fill(slots, kind, wishes, dosage, mainSets, light);
        return List.copyOf(slots);
    }

    /**
     * Gli esercizi chiesti almeno: gli schemi che l'atleta vuole di più, poi gli accessori dei muscoli della seduta
     * ({@link #COMPLETES}), a giri - prima uno schema che la seduta non ha, poi il secondo dello stesso - prima del core.
     */
    static void fill(List<Slot> slots, Kind kind, GymWishes wishes, Dosage dosage, int mainSets, boolean light) {
        List<Pattern> order = new ArrayList<>(wishes.favoured());
        for (Pattern pattern : kind.patterns()) {
            for (Pattern completing : COMPLETES.getOrDefault(pattern, List.of())) {
                if (!order.contains(completing)) {
                    order.add(completing);
                }
            }
        }
        // Una seduta che non ha multiarticolari (le braccia, le spalle) si completa con le braccia e le spalle.
        for (Pattern pattern : List.of(Pattern.SHOULDER_ISOLATION, Pattern.BICEPS, Pattern.TRICEPS, Pattern.CORE)) {
            if (!order.contains(pattern)) {
                order.add(pattern);
            }
        }
        for (int round = 0; slots.size() < wishes.minExercises() && round < GymWishes.MOST_EXERCISES; round++) {
            for (Pattern pattern : order) {
                if (slots.size() >= wishes.minExercises()) {
                    return;
                }
                long already = slots.stream().filter(slot -> slot.pattern() == pattern).count();
                if (already <= round) {
                    Role role = COMPOUND.contains(pattern) ? Role.ASSISTANCE : Role.ACCESSORY;
                    slots.add(beforeCore(slots, pattern), slot(pattern, role, null, dosage, mainSets, light));
                }
            }
        }
    }

    /**
     * Una serie in meno allo spazio che ne ha di più, quando ne ha più di due: il principale prima, perché gli accessori a
     * quel punto sono già fuori. Falso quando nessuno scende più.
     */
    private static boolean oneSetLess(List<Slot> slots) {
        int at = -1;
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).sets() > 2 && (at < 0 || slots.get(i).sets() > slots.get(at).sets())) {
                at = i;
            }
        }
        if (at < 0) {
            return false;
        }
        Slot longest = slots.get(at);
        slots.set(at, new Slot(longest.pattern(), longest.role(), longest.discipline(), longest.sets() - 1,
                longest.reps(), longest.restSeconds(), longest.lightLegsOnly(), longest.asked()));
        return true;
    }

    /** Dove va uno spazio nuovo: prima del primo core, perché il core chiude la seduta; il core stesso in fondo. */
    private static int beforeCore(List<Slot> slots, Pattern pattern) {
        if (pattern == Pattern.CORE) {
            return slots.size();
        }
        for (int i = 0; i < slots.size(); i++) {
            if (slots.get(i).pattern() == Pattern.CORE) {
                return i;
            }
        }
        return slots.size();
    }

    private static Slot asked(Slot slot) {
        return new Slot(slot.pattern(), slot.role(), slot.discipline(), slot.sets(), slot.reps(), slot.restSeconds(),
                slot.lightLegsOnly(), true);
    }

    private static Slot slot(Pattern pattern, Role role, SportType discipline, Dosage dosage, int mainSets,
            boolean light) {
        return switch (role) {
            case MAIN -> new Slot(pattern, role, discipline, mainSets, dosage.mainReps(), dosage.mainRest(), light);
            case ASSISTANCE -> new Slot(pattern, role, discipline, Math.max(2, mainSets - 1), dosage.otherReps(),
                    dosage.otherRest(), light);
            case ACCESSORY -> new Slot(pattern, role, discipline, dosage.otherSets(), dosage.otherReps(),
                    dosage.otherRest(), light);
        };
    }

    /**
     * Toglie lo spazio che pesa meno: l'ultimo accessorio che non è il core né della disciplina; poi il secondo della
     * disciplina, se ce ne sono due; poi il core; poi l'ultimo secondario; poi l'ultimo della disciplina. Un
     * principale mai, né uno che l'atleta chiede in ogni seduta. Chi prepara una gara tiene il suo sport fino in fondo.
     *
     * @return false quando non resta niente da togliere
     */
    static boolean dropOneAccessory(List<Slot> slots) {
        long sports = slots.stream().filter(slot -> slot.discipline() != null).count();
        // Uno spazio chiesto dall'atleta per ogni seduta non si toglie mai (14/10).
        java.util.function.Predicate<Slot> plain = slot -> slot.role() == Role.ACCESSORY && slot.discipline() == null
                && slot.pattern() != Pattern.CORE;
        java.util.function.Predicate<Slot> secondSport = slot -> slot.discipline() != null && sports > 1;
        java.util.function.Predicate<Slot> core = slot -> slot.pattern() == Pattern.CORE;
        java.util.function.Predicate<Slot> assistance = slot -> slot.role() == Role.ASSISTANCE;
        java.util.function.Predicate<Slot> sport = slot -> slot.discipline() != null;
        for (java.util.function.Predicate<Slot> which : List.of(plain, secondSport, core, assistance, sport)) {
            for (int i = slots.size() - 1; i >= 0; i--) {
                if (!slots.get(i).asked() && which.test(slots.get(i))) {
                    slots.remove(i);
                    return true;
                }
            }
        }
        return false;
    }
}
