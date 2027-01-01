package app.myono.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Dose;
import app.myono.dto.CatalogExercise.Zone;
import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.dto.SetFields;
import app.myono.dto.TextLimits;
import app.myono.model.SupportedLanguage;

/**
 * Quello che il server fa della scheda scritta dal coach, prima che l'atleta la veda: la legge, dice cosa non va, e la
 * mette nei limiti.
 *
 * <p><b>Perché esiste.</b> Dal 28/11 la scheda la progetta il modello ({@link GymDesigner}), con le regole come contesto
 * (il modulo della palestra, {@link TrainingGuide#gym}). Una regola data come contesto si segue quasi sempre, non sempre: quello che non può saltare lo
 * guarda questo, su dati e non su parole.
 * <ul>
 *   <li><b>ogni esercizio è del catalogo permesso</b> ({@link GymCatalogue.Allowed}): uno inventato, uno tolto per un
 *       dolore o per il luogo, uno che l'atleta ha detto di non volere è un {@link Fault}, che il coach corregge
 *       ({@link GymDesigner}, due tentativi) e che altrimenti esce dalla scheda senza una parola - Luca: <i>«un coach non
 *       ti direbbe mai una cosa del genere»</i>;</li>
 *   <li><b>i numeri stanno nei limiti</b>: le serie, le ripetizioni, i recuperi sulla griglia delle schede, la durata
 *       vicina ai minuti chiesti; e <b>nessun carico</b>, mai;</li>
 *   <li><b>il nome di un esercizio viene dal catalogo</b> per id, nella lingua dell'atleta: mai dalla risposta;</li>
 *   <li><b>ogni esercizio che l'atleta ha chiesto c'è</b> (04/12): quelli che mancano li dice {@link #missing}, il coach è
 *       richiamato a metterli, e quelli che ancora mancano li mette {@link #withEveryAsked}; il taglio ai minuti non li
 *       toglie mai.</li>
 *   <li><b>le parti del corpo nominate e i numeri chiesti</b> (04/12): un esercizio che non lavora nessuna delle zone
 *       dell'atleta è un {@link Fault}, e le serie e il recupero chiesti ({@link Asked}) li mette {@link #finish}.</li>
 * </ul>
 *
 * <p>Non chiama il modello e non legge il database: le prove gli danno una risposta e guardano cosa ne fa.
 */
@Component
public class GymCardCheck {

    private static final Logger log = LoggerFactory.getLogger(GymCardCheck.class);

    /** Quanti esercizi può avere una scheda, e quanti deve averne per essere una scheda. */
    static final int MOST_EXERCISES = 10;
    static final int LEAST_EXERCISES = 3;

    /**
     * The sets of an exercise the coach writes (Davide's rules, aligned on 21/12): 2 to 4, 5 on the card's main lift - its
     * first exercise. What the athlete asks for in words goes up to {@link #MOST_ASKED_SETS}.
     */
    static final int LEAST_SETS = 2;
    static final int MOST_SETS = 4;
    static final int MAIN_MOST_SETS = 5;
    static final int MOST_ASKED_SETS = 6;

    /**
     * The exercises a card keeps (Davide's rules, 21/12): 7, and 8 for a session from {@link #LONG_SESSION_MINUTES}; never
     * counted against the exercises the athlete asked for or picked. Under it {@link #MOST_EXERCISES} is only how many
     * lines of the answer are read.
     */
    static final int MOST_KEPT = 7;
    static final int MOST_KEPT_LONG = 8;
    static final int LONG_SESSION_MINUTES = 75;

    /** In how many cards of the week the legs are, at most, for who also trains a sport of the legs (23/12, Luca). */
    static final int MOST_LEG_CARDS = 2;

    /** What a repeated exercise is changed with first: a cable for a dumbbell, not a band or the rings (23/12). */
    private static final Set<CatalogExercise.Equipment> GYM_TOOLS = Set.of(CatalogExercise.Equipment.BARBELL,
            CatalogExercise.Equipment.DUMBBELL, CatalogExercise.Equipment.CABLE, CatalogExercise.Equipment.MACHINE);

    /**
     * The heads of the shoulder - side, rear, front, the rotators - which the catalogue does not tell apart: a repeated rear
     * raise is never changed with a front one (23/12).
     */
    static final List<Set<String>> SHOULDER_HEADS = List.of(
            Set.of("Side_Lateral_Raise", "Seated_Side_Lateral_Raise", "Cable_Seated_Lateral_Raise", "Dumbbell_Scaption"),
            Set.of("Reverse_Flyes", "Reverse_Machine_Flyes", "Cable_Rear_Delt_Fly", "Face_Pull", "Band_Pull_Apart",
                    "own_prone_ytw", "ring-face-pull", "dumbbell-reverse-fly", "dumbbell-face-pull"),
            Set.of("Front_Dumbbell_Raise", "ez-bar-front-raise", "cable-front-raise"),
            Set.of("External_Rotation", "External_Rotation_with_Band", "cable-external-rotation"));

    /** «Gambe»: the legs and the glutes, the parts of the catalogue's filter. */
    private static final Set<Zone> LEG_ZONES = Set.of(Zone.LEGS, Zone.GLUTES);

    /**
     * The work of the upper body, by movement and by part - back, chest, shoulders, arms, in the order a week misses them: a row
     * before a curl - and the work of the legs. The abs, the carries, the jumps and the engines are neither.
     */
    private static final List<Set<CatalogExercise.Pattern>> UPPER_PARTS = List.of(
            Set.of(CatalogExercise.Pattern.HORIZONTAL_PULL, CatalogExercise.Pattern.VERTICAL_PULL),
            Set.of(CatalogExercise.Pattern.HORIZONTAL_PUSH, CatalogExercise.Pattern.CHEST_ISOLATION),
            Set.of(CatalogExercise.Pattern.VERTICAL_PUSH, CatalogExercise.Pattern.SHOULDER_ISOLATION),
            Set.of(CatalogExercise.Pattern.BICEPS, CatalogExercise.Pattern.TRICEPS));
    private static final Set<CatalogExercise.Pattern> LEG_WORK = Set.of(CatalogExercise.Pattern.SQUAT,
            CatalogExercise.Pattern.HINGE, CatalogExercise.Pattern.SINGLE_LEG, CatalogExercise.Pattern.KNEE_ISOLATION,
            CatalogExercise.Pattern.CALVES);

    /** «Più glutei», «rinforzare i femorali»: who asks for the back of the legs gets it, whatever their other sport. */
    private static final Pattern ASKS_FOR_THE_BACK_OF_THE_LEGS = Pattern.compile("(?iu)\\b(pi[uù]|soprattutto|focus|solo|"
            + "concentr\\w*|migliorare|rinforzare|rassodare|sviluppare|more|mainly|bigger|stronger|build|grow)\\s+(?:\\S+\\s+){0,3}"
            + "(glute|femoral|posterior|hamstring|sedere)");

    /** «Niente gambe», «no legs»: a week without them is what the athlete asked. «Non troppe gambe» is a week with few. */
    private static final Pattern REFUSES_THE_LEGS = Pattern.compile("(?iu)(?!\\S+\\s+(?:\\S+\\s+){0,2}(?:tropp|tant|sol|sempre|ogni|too|much|only|every))\\b(niente|senza|no|non|togli\\w*|leva\\w*|evita\\w*|without|skip|avoid|don't)"
            + "\\s+(?:\\S+\\s+){0,3}(gambe|legs?)\\b");

    /** Fewer leg exercises than these in a week of two cards or more, and the legs are not trained. */
    private static final int LEAST_LEG_EXERCISES = 2;

    /** From this many exercises they named, the list is the card (rule 7b), and a list without the legs stays without. */
    private static final int A_LIST = 3;

    /** What a leg card of the server has, in its order: with these the legs are trained, and half of them is the quadriceps. */
    private static final List<CatalogExercise.Pattern> A_LEG_CARD = List.of(CatalogExercise.Pattern.SQUAT,
            CatalogExercise.Pattern.HINGE, CatalogExercise.Pattern.KNEE_ISOLATION, CatalogExercise.Pattern.CALVES);

    /** Le serie di un esercizio a cui la risposta non le ha date. */
    static final int DEFAULT_SETS = 3;
    private static final int MOST_REPS = 30;
    private static final int LEAST_SECONDS = 10;
    private static final int MOST_SECONDS = 120;
    private static final int LEAST_METRES = 5;
    private static final int MOST_METRES = 200;

    /** Il recupero più lungo che un atleta può chiedere e che la scheda tiene: dieci minuti. */
    private static final int MOST_ASKED_REST = 600;

    /** Il recupero di una serie che la risposta non dice. */
    private static final int DEFAULT_REST = 90;

    /** Il riscaldamento e il lavoro di una serie, per contare i minuti come li conta il coach ({@link TrainingGuide#gym}). */
    static final int WARM_UP_MINUTES = 8;
    private static final int WORK_SECONDS = 40;

    /** Quanto una scheda può passare i minuti chiesti prima di perdere gli ultimi esercizi: un quinto. */
    private static final double OVER_TIME = 1.2;

    /** Come {@code training_plans.name}. */
    private static final int MAX_NAME = 120;

    /** «Perché questa scheda», al più: il resto dei cinquecento della colonna è del riscaldamento che Java aggiunge. */
    static final int MAX_WHY = 360;

    private static final Pattern FIRST_NUMBER = Pattern.compile("\\d{1,3}");

    /** A range of repetitions as the coach writes it, «8-12» (21/12: a range, never one number). */
    private static final Pattern RANGE = Pattern.compile("(\\d{1,3})\\s*[-–]\\s*(\\d{1,3})");

    private final ObjectMapper json;

    public GymCardCheck(ObjectMapper json) {
        this.json = json;
    }

    /** Perché un esercizio della risposta non va. Il nome è quello che si dice al coach quando deve cambiarlo. */
    public enum Reason {
        NOT_IN_THE_CATALOGUE("it is not an id of the catalogue you were given"),
        TWICE_IN_THE_CARD("it is already in this card"),
        NOT_WANTED("the athlete said they do not want it"),
        /** Fuori dalle parti del corpo che l'atleta ha nominato (04/12): «una scheda per petto e braccia». */
        OUTSIDE_THE_ZONES("it trains a part of the body the athlete did not ask for - use one for the parts they named"),
        /** Il terzo dello stesso schema in una scheda (18/12): tre curl lo stesso giorno, rule B dice al più due. */
        THIRD_OF_THE_SAME_MOVEMENT("it is the third exercise of the same movement in this card (rule B: at most two) - use"
                + " one that trains something the card or the week is missing"),
        /** Another exercise for a part the athlete gave the exercises of (23/12): «per le gambe stacchi e leg curl». */
        NOT_FOR_THAT_PART("for that part of the body the athlete said which exercises they want, and this is not one of them -"
                + " use one that trains another part"),
        /** The legs in one card too many: a third for who also runs or rides (23/12, Luca: «Gambe ogni giorno per uno che fa anche corsa»). */
        LEGS_AGAIN("the legs are already in as many cards of the week as this athlete should have - use one for the upper body"
                + " or the core"),
        /** Most of the leg work for the glutes and the hamstrings (28/12, testers who run: «quadricipiti zero»). */
        BACK_OF_THE_LEGS_AGAIN("most of the leg work of the week is for the glutes and the hamstrings - use one for the"
                + " quadriceps: a squat, a leg press, a split squat, a leg extension"),
        /** Fewer exercises for the upper body than for the legs (28/12, testers who run: «pochissimo upper»). */
        TOO_LITTLE_UPPER("the week has fewer exercises for the upper body than for the legs - use one for the part of the upper"
                + " body the week trains least: back, chest, shoulders or arms"),
        /** Both sides together where one has to catch up (01/01, Davide: «mi ha messo tutti esercizi non monopodalici»). */
        BOTH_SIDES_TOGETHER("the athlete has one side to bring back and this works both together - use one flagged \"1side\" for the"
                + " same muscles (rule 7j)"),
        /** The same exercise in two cards (23/12): it is asked to change, and never costs the card an exercise. */
        IN_ANOTHER_CARD("another card of this week has it - use a different exercise for the same job, one that no card has");

        private final String said;

        Reason(String said) {
            this.said = said;
        }

        /** Whether the exercise can still be used as it is: it is better changed, and it stays when nothing takes its place. */
        boolean mayStay() {
            return this == IN_ANOTHER_CARD || this == BOTH_SIDES_TOGETHER || balance();
        }

        /** Whether it is about the week as a whole, and not about the exercise ({@link #balanced}). */
        boolean balance() {
            return this == BACK_OF_THE_LEGS_AGAIN || this == TOO_LITTLE_UPPER;
        }

        public String said() {
            return said;
        }
    }

    /**
     * Un esercizio da cambiare.
     *
     * @param card     la scheda, da zero
     * @param position il posto nella scheda, da zero
     */
    public record Fault(int card, int position, String id, Reason reason) {
    }

    /**
     * Un esercizio come la risposta lo scrive, non ancora controllato.
     *
     * @param amount the repetitions (the bottom of a range), seconds or metres; zero when not written
     * @param upTo   the top of a range of repetitions, «8-12», or zero for one number
     * @param effort the coach's «rir» (21/12): 0 to failure, 1 to 5 in reserve, null for no target
     */
    public record Line(String id, int sets, int amount, int upTo, int rest, String note, Short effort) {

        /** An exercise with no target of effort: the ones the server adds. */
        public Line(String id, int sets, int amount, int upTo, int rest, String note) {
            this(id, sets, amount, upTo, rest, note, null);
        }
    }

    /** Una scheda come la risposta la scrive. */
    public record Sheet(String name, DayOfWeek day, String why, List<Line> lines) {

        public Sheet {
            lines = List.copyOf(lines);
        }

        /** Whether the exercise is in this card. */
        boolean has(String id) {
            return lines.stream().anyMatch(line -> line.id().equals(id));
        }

        /** La stessa, con un esercizio cambiato. */
        Sheet with(int position, Line line) {
            List<Line> changed = new ArrayList<>(lines);
            changed.set(position, line);
            return new Sheet(name, day, why, changed);
        }
    }

    /**
     * I numeri che l'atleta ha chiesto con le sue parole, come il coach li ha letti (04/12, Luca: <i>«Il coach deve capire
     * anche se utente chiede tot serie per un esercizio o un minimo/massimo di recupero»</i>). Li mette Java, in
     * {@link #finish}: il coach li legge dalle parole, che una regola non sa leggere, e la scheda li ha per forza.
     *
     * @param setsFor   le serie chieste per un esercizio, per id
     * @param everySets le serie chieste per ogni esercizio, o null
     * @param restMin   il recupero più corto chiesto, in secondi, o null
     * @param restMax   il recupero più lungo chiesto, in secondi, o null
     */
    public record Asked(Map<String, Integer> setsFor, Integer everySets, Integer restMin, Integer restMax) {

        /** Nessun numero chiesto. */
        public static final Asked NOTHING = new Asked(Map.of(), null, null, null);

        /** Un minimo sopra il massimo non dice niente: si tengono fuori tutti e due. */
        public Asked {
            setsFor = Map.copyOf(setsFor);
            if (restMin != null && restMax != null && restMin > restMax) {
                restMin = null;
                restMax = null;
            }
        }

        /** Le serie di un esercizio: quelle chieste per lui, poi quelle chieste per tutti, poi quelle del coach. */
        int sets(String id, int proposed) {
            Integer asked = setsFor.getOrDefault(id, everySets);
            return asked == null ? proposed : asked;
        }

        /**
         * Il recupero dentro a quello chiesto, sulla griglia delle schede ({@link SetFields#onTheRestGrid}) quando la
         * griglia ha un valore dentro; altrimenti il numero chiesto com'è, che vale più della griglia.
         */
        int rest(int proposed) {
            int least = restMin == null ? 0 : restMin;
            int most = restMax == null ? Integer.MAX_VALUE : restMax;
            int inside = Math.max(least, Math.min(most, proposed));
            int grid = SetFields.onTheRestGrid(inside);
            return grid >= least && grid <= most ? grid : inside;
        }
    }

    /**
     * How the athlete wants the week, as the coach read it in their words (23/12: «tre schede tutte diverse [...] per le gambe
     * una volta alla settimana stacchi, una volta leg curl [...] all'inizio di ogni scheda un esercizio per l'addome», and
     * three cards with the legs in each and the plank last). The server holds the cards to it.
     *
     * @param opens  the parts of the body every card starts with
     * @param closed the parts they said the exercises of: nothing else trains them
     * @param times  in how many cards of the week an exercise goes, by id; and the legs, by the name of their part
     * @param oneSide the parts with one side weaker than the other, trained one side at a time (01/01)
     */
    public record WeekAsked(Set<Zone> opens, Set<Zone> closed, Map<String, Integer> times, Set<Zone> oneSide) {

        /** Nothing said about the week. */
        public static final WeekAsked NOTHING = new WeekAsked(Set.of(), Set.of(), Map.of(), Set.of());

        /** «Gambe» is the legs and the glutes, however the coach wrote it. */
        public WeekAsked {
            opens = Set.copyOf(opens);
            closed = Set.copyOf(withTheGlutes(closed));
            times = Map.copyOf(times);
            oneSide = Set.copyOf(withTheGlutes(oneSide));
        }

        private static Set<Zone> withTheGlutes(Set<Zone> said) {
            Set<Zone> parts = EnumSet.noneOf(Zone.class);
            parts.addAll(said);
            if (parts.contains(Zone.LEGS)) {
                parts.add(Zone.GLUTES);
            }
            return parts;
        }

        /** The same, with one leg weaker than the other. */
        WeekAsked withOneLeg() {
            Set<Zone> parts = EnumSet.of(Zone.LEGS);
            parts.addAll(oneSide);
            return new WeekAsked(opens, closed, times, parts);
        }

        /** In how many cards they want the legs; null when they did not say it. */
        Integer legs() {
            return LEG_ZONES.stream().map(part -> times.get(part.name())).filter(java.util.Objects::nonNull)
                    .max(Comparator.naturalOrder()).orElse(null);
        }
    }

    /**
     * What Java knows of the week the cards go in.
     *
     * @param legSport the athlete also trains a sport of the legs: they are in at most {@link #MOST_LEG_CARDS} cards
     * @param balanced the week is also balanced for them (28/12, {@link #outOfBalance}): not when they ask for the back of the legs
     * @param legs     the week has to train the legs ({@link #lacksLegs}): not when the athlete said no, or trains them elsewhere
     */
    public record WeekRules(boolean legSport, boolean balanced, boolean legs) {

        /** Who trains only in the gym, and one card. */
        public static final WeekRules NONE = new WeekRules(false, false, false);

        /** From the other sports of the athlete and from what they wrote. */
        static WeekRules of(java.util.Collection<app.myono.model.SportType> sports, String words) {
            boolean legs = sports.stream().anyMatch(GymMethod.OF_THE_LEGS::contains);
            return new WeekRules(legs, legs && (words == null || !ASKS_FOR_THE_BACK_OF_THE_LEGS.matcher(words).find()),
                    words == null || !REFUSES_THE_LEGS.matcher(words).find());
        }

        /** The same, for cards beside others that already train the legs. */
        WeekRules legsElsewhere() {
            return new WeekRules(legSport, balanced, false);
        }
    }

    /**
     * La risposta letta.
     *
     * @param sheets   le schede, al più quante chieste
     * @param unwanted gli id che l'atleta ha detto di non volere, come il coach li ha capiti dalle sue parole
     * @param wanted   gli id che l'atleta ha chiesto (04/12): ci sono per forza ({@link #missing}, {@link #withEveryAsked})
     * @param zones    le parti del corpo a cui l'atleta ha limitato le schede (04/12), vuoto quando non ne ha nominate
     * @param asked    i numeri che l'atleta ha chiesto (04/12)
     * @param only     con «Solo questi esercizi» (04/12) gli id scelti dal catalogo, e le schede sono fatte di loro; vuoto
     *                 altrimenti
     * @param week     how the athlete wants the week (23/12)
     * @param rules    what Java knows of the week (23/12)
     */
    public record Reading(List<Sheet> sheets, Set<String> unwanted, Set<String> wanted, Set<Zone> zones, Asked asked,
            Set<String> only, WeekAsked week, WeekRules rules) {

        public Reading {
            sheets = List.copyOf(sheets);
            unwanted = Set.copyOf(unwanted);
            wanted = Set.copyOf(wanted);
            zones = Set.copyOf(zones);
            asked = asked == null ? Asked.NOTHING : asked;
            only = only == null ? Set.of() : Set.copyOf(only);
            week = week == null ? WeekAsked.NOTHING : week;
            rules = rules == null ? WeekRules.NONE : rules;
        }

        /** Without a week: one card, or nothing said about it. */
        public Reading(List<Sheet> sheets, Set<String> unwanted, Set<String> wanted, Set<Zone> zones, Asked asked,
                Set<String> only) {
            this(sheets, unwanted, wanted, zones, asked, only, WeekAsked.NOTHING, WeekRules.NONE);
        }

        /** Senza «Solo questi esercizi». */
        public Reading(List<Sheet> sheets, Set<String> unwanted, Set<String> wanted, Set<Zone> zones, Asked asked) {
            this(sheets, unwanted, wanted, zones, asked, Set.of());
        }

        /** Senza parti del corpo e senza numeri chiesti. */
        public Reading(List<Sheet> sheets, Set<String> unwanted, Set<String> wanted) {
            this(sheets, unwanted, wanted, Set.of(), Asked.NOTHING);
        }

        /**
         * La stessa, con gli esercizi scelti dal catalogo fra quelli chiesti (ci sono per forza, {@link #missing}) e, con
         * «Solo questi esercizi», come i soli delle schede (04/12).
         */
        public Reading withPicked(List<String> picked, boolean onlyThese) {
            if (picked.isEmpty()) {
                return this;
            }
            Set<String> all = new HashSet<>(wanted);
            all.addAll(picked);
            return new Reading(sheets, unwanted, all, zones, asked, onlyThese ? Set.copyOf(picked) : Set.of(), week, rules);
        }

        /** The same, with these ids among the asked ones too. */
        Reading withWanted(Set<String> more) {
            if (more.isEmpty()) {
                return this;
            }
            Set<String> all = new HashSet<>(wanted);
            all.addAll(more);
            return new Reading(sheets, unwanted, all, zones, asked, only, week, rules);
        }

        /** The same, in the week Java knows. */
        Reading in(WeekRules known) {
            return new Reading(sheets, unwanted, wanted, zones, asked, only, week, known);
        }

        /** The same, for an athlete with one leg weaker than the other ({@link WeakerSide}). */
        Reading withOneLeg() {
            return new Reading(sheets, unwanted, wanted, zones, asked, only, week.withOneLeg(), rules);
        }

        /** La stessa, con un esercizio cambiato. */
        Reading with(int card, int position, Line line) {
            List<Sheet> changed = new ArrayList<>(sheets);
            changed.set(card, sheets.get(card).with(position, line));
            return new Reading(changed, unwanted, wanted, zones, asked, only, week, rules);
        }

        /** La stessa, con un esercizio in più a quel posto della scheda (oltre l'ultimo, in fondo). */
        Reading withAdded(int card, int position, Line line) {
            List<Line> lines = new ArrayList<>(sheets.get(card).lines());
            lines.add(Math.max(0, Math.min(lines.size(), position)), line);
            return withLines(card, lines);
        }

        /** The same, with these exercises in a card. */
        Reading withLines(int card, List<Line> lines) {
            List<Sheet> changed = new ArrayList<>(sheets);
            Sheet sheet = sheets.get(card);
            changed.set(card, new Sheet(sheet.name(), sheet.day(), sheet.why(), lines));
            return new Reading(changed, unwanted, wanted, zones, asked, only, week, rules);
        }

        /** Se l'id c'è in una delle schede. */
        boolean has(String id) {
            return cardsWith(id) > 0;
        }

        /** In how many cards the exercise is. */
        int cardsWith(String id) {
            return (int) sheets.stream().filter(sheet -> sheet.has(id)).count();
        }
    }

    // ---------- leggere ----------

    /** La risposta in schede, o null quando non si legge o non ha nessuna scheda con degli esercizi. */
    public Reading read(String reply, GymBrief brief) {
        if (reply == null || reply.isBlank()) {
            return null;
        }
        try {
            JsonNode root = json.readTree(AiPhotoRules.stripFences(reply));
            List<Sheet> sheets = new ArrayList<>();
            for (JsonNode card : root.path("cards")) {
                if (sheets.size() >= brief.cards()) {
                    break;
                }
                List<Line> lines = new ArrayList<>();
                for (JsonNode exercise : card.path("exercises")) {
                    if (lines.size() < MOST_EXERCISES) {
                        lines.add(line(exercise));
                    }
                }
                if (!lines.isEmpty()) {
                    sheets.add(new Sheet(text(card.path("name"), MAX_NAME), day(card.path("day")),
                            text(card.path("why"), MAX_WHY), lines));
                }
            }
            return sheets.isEmpty() ? null : new Reading(sheets, ids(root.path("unwanted")), ids(root.path("wanted")),
                    zones(root.path("zones")), asked(root.path("asked")), Set.of(), week(root), WeekRules.NONE);
        } catch (Exception notJson) {
            log.info("The designed gym cards were not usable JSON: {}", notJson.getClass().getSimpleName());
            return null;
        }
    }

    private static Set<String> ids(JsonNode list) {
        Set<String> ids = new HashSet<>();
        for (JsonNode id : list) {
            if (id.isTextual() && !id.asString("").isBlank()) {
                ids.add(id.asString("").strip());
            }
        }
        return ids;
    }

    /** Le parti del corpo della risposta: solo quelle del filtro «Zona» del catalogo, le altre parole non contano. */
    private static Set<Zone> zones(JsonNode list) {
        Set<Zone> zones = EnumSet.noneOf(Zone.class);
        for (JsonNode zone : list) {
            try {
                zones.add(Zone.valueOf(zone.asString("").strip().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException notAZone) {
                log.info("A gym zone that is not one: ignored");
            }
        }
        return zones;
    }

    /** I numeri chiesti della risposta: uno fuori misura non conta, come se non l'avesse detto. */
    private static Asked asked(JsonNode node) {
        Map<String, Integer> setsFor = new HashMap<>();
        for (JsonNode one : node.path("sets")) {
            int sets = number(one.path("sets"));
            String id = one.path("id").isTextual() ? one.path("id").asString("").strip() : "";
            if (!id.isEmpty() && sets >= 1 && sets <= MOST_ASKED_SETS) {
                setsFor.put(id, sets);
            }
        }
        int every = number(node.path("everySets"));
        int least = number(node.path("restMin"));
        int most = number(node.path("restMax"));
        return new Asked(setsFor, every >= 1 && every <= MOST_ASKED_SETS ? every : null,
                least > 0 && least <= MOST_ASKED_REST ? least : null, most > 0 && most <= MOST_ASKED_REST ? most : null);
    }

    /** How they want the week, from the answer; what is not there, or out of measure, was not said. */
    private static WeekAsked week(JsonNode root) {
        Map<String, Integer> times = new HashMap<>();
        for (JsonNode one : root.path("times")) {
            int cards = number(one.path("times"));
            String id = one.path("id").isTextual() ? one.path("id").asString("").strip() : "";
            if (!id.isEmpty() && cards >= 1 && cards <= GymBrief.MOST_DAYS) {
                times.put(LEG_ZONES.stream().map(Zone::name).filter(id::equalsIgnoreCase).findFirst().orElse(id), cards);
            }
        }
        return new WeekAsked(zones(root.path("opens")), zones(root.path("closed")), times, zones(root.path("oneSide")));
    }

    /** Un esercizio della risposta; lo stesso formato per la scheda e per una sostituzione. */
    Line line(JsonNode node) {
        return new Line(node.path("id").isTextual() ? node.path("id").asString("").strip() : "",
                number(node.path("sets")), number(node.path("reps")), upTo(node.path("reps")), number(node.path("rest")),
                text(node.path("note"), TextLimits.EXERCISE_NOTES),
                node.path("rir").isNumber() ? app.myono.model.Effort.valid(node.path("rir").asInt(-1)) : null);
    }

    /** Un numero scritto come numero o come testo («8», «8-10», «40s»): il primo che c'è, o zero. */
    private static int number(JsonNode node) {
        if (node.isNumber()) {
            return node.asInt(0);
        }
        Matcher found = FIRST_NUMBER.matcher(node.isTextual() ? node.asString("") : "");
        return found.find() ? Integer.parseInt(found.group()) : 0;
    }

    /** The top of a range written as text, «8-12», or zero: one number has no top. */
    private static int upTo(JsonNode node) {
        Matcher found = RANGE.matcher(node.isTextual() ? node.asString("") : "");
        return found.find() ? Integer.parseInt(found.group(2)) : 0;
    }

    private static DayOfWeek day(JsonNode node) {
        if (!node.isTextual()) {
            return null;
        }
        try {
            return DayOfWeek.valueOf(node.asString("").strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException notADay) {
            return null;
        }
    }

    private static String text(JsonNode node, int most) {
        if (!node.isTextual()) {
            return null;
        }
        String value = AiPhotoRules.sanitize(node.asString(""));
        if (value.isEmpty()) {
            return null;
        }
        return value.length() <= most ? value : value.substring(0, most);
    }

    // ---------- cosa non va ----------

    /** Gli esercizi da cambiare, nell'ordine in cui compaiono; vuoto quando la risposta è a posto. */
    public List<Fault> faults(Reading reading, GymCatalogue.Allowed allowed) {
        Map<String, CatalogExercise> known = allowed.byId();
        List<Fault> faults = new ArrayList<>();
        Set<Integer> legCards = legCards(reading, known);
        Set<Zone> closed = closed(reading, known);
        Map<String, Integer> cardsSoFar = new HashMap<>();
        for (int card = 0; card < reading.sheets().size(); card++) {
            Set<String> seen = new HashSet<>();
            Map<CatalogExercise.Pattern, Integer> patterns = new java.util.EnumMap<>(CatalogExercise.Pattern.class);
            List<Line> lines = reading.sheets().get(card).lines();
            for (int position = 0; position < lines.size(); position++) {
                String id = lines.get(position).id();
                Reason reason = !known.containsKey(id) ? Reason.NOT_IN_THE_CATALOGUE
                        : reading.unwanted().contains(id) ? Reason.NOT_WANTED
                        : !seen.add(id) ? Reason.TWICE_IN_THE_CARD
                        : outsideTheZones(reading, known.get(id)) ? Reason.OUTSIDE_THE_ZONES
                        : !reading.wanted().contains(id) && trains(known.get(id), closed) ? Reason.NOT_FOR_THAT_PART
                        : !reading.wanted().contains(id) && !legCards.contains(card) && trains(known.get(id), LEG_ZONES)
                                ? Reason.LEGS_AGAIN
                        : aThird(reading, known.get(id), patterns) ? Reason.THIRD_OF_THE_SAME_MOVEMENT
                        : inAnotherCard(reading, id, cardsSoFar) ? Reason.IN_ANOTHER_CARD : null;
                if (reason != null) {
                    faults.add(new Fault(card, position, id, reason));
                }
            }
        }
        if (!trainsAny(closed, LEG_ZONES)) {
            faults.addAll(outOfBalance(reading, known, faults, legCards));
        }
        faults.addAll(bothSidesTogether(reading, known, faults));
        faults.sort(Comparator.comparingInt(Fault::card).thenComparingInt(Fault::position));
        return faults;
    }

    /**
     * The exercises for two sides where one has to catch up (01/01): with both legs on the press the strong one does the work. A card
     * keeps one of them, its first or the one the athlete asked for, only beside a one-sided exercise for the same part. What has no
     * one-sided exercise for its muscle does not count.
     */
    private static List<Fault> bothSidesTogether(Reading reading, Map<String, CatalogExercise> known, List<Fault> faults) {
        Set<Zone> parts = reading.week().oneSide();
        if (parts.isEmpty() || !reading.only().isEmpty()) {
            return List.of();
        }
        Set<Map.Entry<Integer, Integer>> atFault = faults.stream().map(fault -> Map.entry(fault.card(), fault.position()))
                .collect(java.util.stream.Collectors.toSet());
        List<Fault> found = new ArrayList<>();
        for (int card = 0; card < reading.sheets().size(); card++) {
            List<Place> both = new ArrayList<>();
            int oneSided = 0;
            List<Line> lines = reading.sheets().get(card).lines();
            for (int position = 0; position < lines.size(); position++) {
                CatalogExercise exercise = known.get(lines.get(position).id());
                if (exercise == null || atFault.contains(Map.entry(card, position)) || !trains(exercise, parts)) {
                    continue;
                }
                if (exercise.unilateral()) {
                    oneSided++;
                } else if (known.values().stream().anyMatch(one -> oneSideOf(one, exercise))) {
                    both.add(new Place(card, position, exercise));
                }
            }
            List<Place> change = both.stream().filter(place -> !reading.wanted().contains(place.exercise().id())).toList();
            boolean mayKeepOne = change.size() == both.size() && oneSided + both.size() > 1;
            change.stream().skip(mayKeepOne ? 1 : 0).forEach(place -> found.add(place.fault(Reason.BOTH_SIDES_TOGETHER)));
        }
        return found;
    }

    /** Whether the first does, one side at a time, the work of the second: strength on the same main muscle. */
    private static boolean oneSideOf(CatalogExercise one, CatalogExercise both) {
        return one.unilateral() && one.dose() == Dose.REPS && one.technique() <= 2 && isStrength(one) && isStrength(both)
                && !both.primaryMuscles().isEmpty() && one.primaryMuscles().contains(both.primaryMuscles().get(0));
    }

    private static boolean isStrength(CatalogExercise exercise) {
        return LEG_WORK.contains(exercise.pattern()) || UPPER_PARTS.stream().anyMatch(part -> part.contains(exercise.pattern()));
    }

    /**
     * The cards with one side at a time where the athlete needs it, after the coach was asked to do it ({@link #bothSidesTogether}):
     * the closest exercise no card has, the single-leg press for the leg press. With nothing close the exercise stays.
     */
    public Reading oneSided(Reading reading, GymCatalogue.Allowed allowed) {
        Reading now = reading;
        for (Fault fault : faults(reading, allowed)) {
            if (fault.reason() == Reason.BOTH_SIDES_TOGETHER) {
                now = oneSideInItsPlace(now, fault, allowed);
            }
        }
        return now;
    }

    private Reading oneSideInItsPlace(Reading now, Fault fault, GymCatalogue.Allowed allowed) {
        CatalogExercise both = allowed.byId().get(fault.id());
        Line line = now.sheets().get(fault.card()).lines().get(fault.position());
        return allowed.exercises().stream()
                .filter(one -> oneSideOf(one, both) && !now.has(one.id()))
                .sorted(Comparator.comparing((CatalogExercise one) -> one.pattern() != both.pattern())
                        .thenComparing(one -> one.equipment() != both.equipment())
                        .thenComparing(one -> !one.nameEn().toLowerCase(Locale.ROOT).contains(both.nameEn().toLowerCase(Locale.ROOT)))
                        .thenComparing(one -> !GYM_TOOLS.contains(one.equipment().tool()))
                        .thenComparing(CatalogExercise::technique))
                .map(one -> {
                    Line numbers = one.role() == both.role() && one.dose() == both.dose() ? line : byTheServer(one);
                    return now.with(fault.card(), fault.position(), new Line(one.id(), line.sets(), numbers.amount(), numbers.upTo(),
                            numbers.rest(), null, line.effort()));
                })
                .filter(next -> stays(next, allowed, fault.card(), fault.position()))
                .findFirst().map(next -> {
                    log.info("Gym card: one side at a time by the server: {} -> {}", fault.id(),
                            next.sheets().get(fault.card()).lines().get(fault.position()).id());
                    return next;
                }).orElse(now);
    }

    /** An exercise in its place, for the balance of the week. */
    private record Place(int card, int position, CatalogExercise exercise) {

        Fault fault(Reason reason) {
            return new Fault(card, position, exercise.id(), reason);
        }
    }

    /**
     * What puts the week out of balance for who also trains a sport of the legs (28/12). Testers who run and go to the gym:
     * <i>«solo in palestra pochissimo upper e quasi tutti esercizi di catena cinetica posteriore»</i>, no quadriceps at all.
     * On the exercises of a week not already at fault: some leg work is for the quadriceps, the upper body has at least as many
     * exercises as the legs, and at most half of the leg work is for the glutes and the hamstrings. The last ones of a card go
     * first, never its first exercise nor one the athlete asked for; the legs stay in their cards ({@code legCards}).
     */
    private static List<Fault> outOfBalance(Reading reading, Map<String, CatalogExercise> known, List<Fault> faults,
            Set<Integer> legCards) {
        if (!reading.rules().balanced() || reading.sheets().size() < 2 || askedForLegs(reading)) {
            return List.of();
        }
        Set<Map.Entry<Integer, Integer>> atFault = faults.stream().map(fault -> Map.entry(fault.card(), fault.position()))
                .collect(java.util.stream.Collectors.toSet());
        List<Place> legs = new ArrayList<>();
        int upper = 0;
        for (int card = 0; card < reading.sheets().size(); card++) {
            List<Line> lines = reading.sheets().get(card).lines();
            for (int position = 0; position < lines.size(); position++) {
                CatalogExercise exercise = known.get(lines.get(position).id());
                if (exercise == null || atFault.contains(Map.entry(card, position))) {
                    continue;
                }
                if (isLegWork(exercise)) {
                    legs.add(new Place(card, position, exercise));
                } else if (UPPER_PARTS.stream().anyMatch(part -> part.contains(exercise.pattern()))) {
                    upper++;
                }
            }
        }
        // What leaves first: outside the leg cards, then the back of the legs, the quadriceps last, from the end of the cards.
        List<Place> may = legs.stream()
                .filter(place -> place.position() > 0 && !reading.wanted().contains(place.exercise().id()))
                .sorted(Comparator.comparing((Place place) -> legCards.contains(place.card()))
                        .thenComparing(place -> isQuads(place.exercise()) ? 2 : isBackOfTheLegs(place.exercise()) ? 0 : 1)
                        .thenComparing(Comparator.comparingInt(Place::position).reversed()))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        int left = legs.size();
        int back = (int) legs.stream().filter(place -> isBackOfTheLegs(place.exercise())).count();
        int quads = (int) legs.stream().filter(place -> isQuads(place.exercise())).count();
        boolean canQuads = known.values().stream().anyMatch(GymCardCheck::isQuads);
        List<Fault> found = new ArrayList<>();
        Optional<Place> forQuads = quads > 0 || !canQuads ? Optional.empty() : backIn(may, legCards);
        if (forQuads.isPresent()) {
            may.remove(forQuads.get());
            found.add(forQuads.get().fault(Reason.BACK_OF_THE_LEGS_AGAIN));
            back--;
            quads++;
        }
        for (Place place : List.copyOf(may)) {
            if (upper >= left || isQuads(place.exercise()) && quads <= 1) {
                break;
            }
            may.remove(place);
            found.add(place.fault(Reason.TOO_LITTLE_UPPER));
            back -= isBackOfTheLegs(place.exercise()) ? 1 : 0;
            quads -= isQuads(place.exercise()) ? 1 : 0;
            left--;
            upper++;
        }
        while (back > (left + 1) / 2) {
            Optional<Place> inTheirCards = canQuads ? backIn(may, legCards) : Optional.empty();
            Optional<Place> place = inTheirCards.or(() -> may.stream().filter(one -> isBackOfTheLegs(one.exercise())).findFirst());
            if (place.isEmpty()) {
                break;
            }
            may.remove(place.get());
            found.add(place.get().fault(inTheirCards.isPresent() ? Reason.BACK_OF_THE_LEGS_AGAIN : Reason.TOO_LITTLE_UPPER));
            left -= inTheirCards.isPresent() ? 0 : 1;
            back--;
        }
        return found;
    }

    /** The place for the quadriceps: the highest in a leg card held by the back of the legs, so a squat is not after the calves. */
    private static Optional<Place> backIn(List<Place> places, Set<Integer> legCards) {
        return places.stream().filter(place -> legCards.contains(place.card()) && isBackOfTheLegs(place.exercise()))
                .min(Comparator.comparingInt(Place::position));
    }

    /**
     * Whether a week of two cards or more leaves the legs out with nobody having asked for it (01/01, Davide, on four cards and
     * two runs a week: «Non mette mai gambe»). Every rule said at most how many leg cards, and none that there is one. Not when
     * the athlete limited the cards to other parts, listed the exercises or picked them, and not when a pain closes the legs.
     */
    public boolean lacksLegs(Reading reading, GymCatalogue.Allowed allowed) {
        if (!reading.rules().legs() || reading.sheets().size() < 2 || !reading.only().isEmpty()
                || !reading.zones().isEmpty() && !trainsAny(reading.zones(), LEG_ZONES)
                || trainsAny(reading.week().closed(), LEG_ZONES) || reading.wanted().size() >= A_LIST) {
            return false;
        }
        Map<String, CatalogExercise> known = allowed.byId();
        return legCard(reading, allowed).size() >= LEAST_EXERCISES && reading.sheets().stream()
                .flatMap(sheet -> sheet.lines().stream()).map(line -> known.get(line.id()))
                .filter(one -> one != null && isLegWork(one)).count() < LEAST_LEG_EXERCISES;
    }

    /** The plan of the week, whose cards only have the ids of their exercises, as a reading; null when a card has none yet. */
    Reading planned(JsonNode skeleton) {
        List<Sheet> sheets = new ArrayList<>();
        for (JsonNode card : skeleton.path("cards")) {
            List<Line> lines = new ArrayList<>();
            card.path("exercises").forEach(id -> lines.add(new Line(id.asString("").strip(), 0, 0, 0, 0, null)));
            if (lines.isEmpty()) {
                return null;
            }
            sheets.add(new Sheet(null, null, null, lines));
        }
        return new Reading(sheets, ids(skeleton.path("unwanted")), ids(skeleton.path("wanted")), zones(skeleton.path("zones")),
                Asked.NOTHING, Set.of(), week(skeleton), WeekRules.NONE);
    }

    /**
     * The week with a card for the legs, when the coach left them out twice ({@link #lacksLegs}): in the place of the card with
     * the fewest exercises the athlete asked for, the last of them. What they asked for stays in it, and so does its core.
     *
     * @param from the first card the server may change: the ones before have what the athlete gave their day
     * @param name what the card is called, in the athlete's language
     * @param why  why it is there, in the athlete's language
     */
    public Reading withLegs(Reading reading, GymCatalogue.Allowed allowed, int from, String name, String why) {
        if (from >= reading.sheets().size() || !lacksLegs(reading, allowed)) {
            return reading;
        }
        Map<String, CatalogExercise> known = allowed.byId();
        int card = java.util.stream.IntStream.range(from, reading.sheets().size()).boxed()
                .min(Comparator.comparingLong((Integer one) -> reading.sheets().get(one).lines().stream()
                        .filter(line -> reading.wanted().contains(line.id())).count()).thenComparing(Comparator.reverseOrder()))
                .orElseThrow();
        Sheet before = reading.sheets().get(card);
        List<Line> lines = new ArrayList<>(legCard(reading, allowed));
        before.lines().stream().filter(line -> reading.wanted().contains(line.id())).forEach(lines::add);
        before.lines().stream().filter(line -> !reading.wanted().contains(line.id()) && known.containsKey(line.id())
                && known.get(line.id()).pattern() == CatalogExercise.Pattern.CORE).findFirst().ifPresent(lines::add);
        log.info("Gym cards: no legs in the week, card {} of {} made for them by the server", card + 1, reading.sheets().size());
        List<Sheet> sheets = new ArrayList<>(reading.sheets());
        sheets.set(card, new Sheet(name, before.day(), why, lines));
        return new Reading(sheets, reading.unwanted(), reading.wanted(), reading.zones(), reading.asked(), reading.only(),
                reading.week(), reading.rules());
    }

    /** The exercises of a leg card this athlete may do and no card has, the easy ones on the machines of their gym first. */
    private static List<Line> legCard(Reading reading, GymCatalogue.Allowed allowed) {
        return A_LEG_CARD.stream().flatMap(pattern -> allowed.exercises().stream()
                .filter(one -> one.pattern() == pattern && one.dose() == Dose.REPS && one.technique() <= 2
                        && !reading.has(one.id()) && !reading.unwanted().contains(one.id()))
                .min(Comparator.comparing((CatalogExercise one) -> !GYM_TOOLS.contains(one.equipment().tool()))
                        .thenComparing(CatalogExercise::technique).thenComparing(CatalogExercise::minPlace)
                        .thenComparing(one -> one.role() != CatalogExercise.Role.MAIN)).stream())
                .map(GymCardCheck::byTheServer).toList();
    }

    private static boolean isLegWork(CatalogExercise exercise) {
        return LEG_WORK.contains(exercise.pattern()) || exercise.pattern() == null && trains(exercise, LEG_ZONES);
    }

    private static boolean isQuads(CatalogExercise exercise) {
        return isLegWork(exercise) && exercise.primaryMuscles().contains(CatalogExercise.Muscle.QUADRICEPS);
    }

    /** The glutes, the hamstrings and every hinge, the deadlift included, whose main muscle for the catalogue is the low back. */
    private static boolean isBackOfTheLegs(CatalogExercise exercise) {
        return isLegWork(exercise) && !isQuads(exercise) && (exercise.pattern() == CatalogExercise.Pattern.HINGE
                || exercise.primaryMuscles().contains(CatalogExercise.Muscle.GLUTES)
                || exercise.primaryMuscles().contains(CatalogExercise.Muscle.HAMSTRINGS));
    }

    /** Whether the cards are for the legs because the athlete said so: the parts they named, or the only exercises picked. */
    private static boolean askedForLegs(Reading reading) {
        return !reading.only().isEmpty()
                || LEG_ZONES.stream().anyMatch(part -> reading.zones().contains(part) || reading.week().opens().contains(part));
    }

    private static boolean trainsAny(Set<Zone> parts, Set<Zone> of) {
        return parts.stream().anyMatch(of::contains);
    }

    /**
     * Se l'esercizio non lavora nessuna delle parti del corpo che l'atleta ha nominato (04/12, Luca: <i>«Quando atleta
     * nomina delle parti del corpo deve creare una scheda solo per quelle»</i>): le zone dei suoi muscoli principali, quelle
     * del filtro del catalogo ({@link CatalogExercise#zones}). Uno che l'atleta ha chiesto per nome resta sempre.
     */
    private static boolean outsideTheZones(Reading reading, CatalogExercise exercise) {
        if (reading.zones().isEmpty() || reading.wanted().contains(exercise.id())) {
            return false;
        }
        return exercise.zones().stream().noneMatch(reading.zones()::contains);
    }

    /**
     * Whether this exercise is the third, or later, of its movement pattern in the card (18/12, Luca: «tre bicipiti stesso
     * giorno, assurdo»). Counted as the card is read; one the athlete asked for, or picked as the only ones, stays and counts.
     */
    private static boolean aThird(Reading reading, CatalogExercise exercise,
            Map<CatalogExercise.Pattern, Integer> patterns) {
        if (exercise.pattern() == null) {
            return false;
        }
        int before = patterns.merge(exercise.pattern(), 1, Integer::sum) - 1;
        boolean chosen = reading.wanted().contains(exercise.id()) || reading.only().contains(exercise.id());
        return before >= 2 && !chosen;
    }

    /** Whether the exercise's main muscles are in one of these parts of the body. */
    private static boolean trains(CatalogExercise exercise, Set<Zone> parts) {
        return exercise.zones().stream().anyMatch(parts::contains);
    }

    /** The parts closed to other exercises, only where an asked exercise trains them: a part is never left with nothing. */
    private static Set<Zone> closed(Reading reading, Map<String, CatalogExercise> known) {
        if (reading.week().closed().isEmpty()) {
            return Set.of();
        }
        Set<Zone> trained = EnumSet.noneOf(Zone.class);
        reading.wanted().stream().map(known::get).filter(java.util.Objects::nonNull)
                .forEach(exercise -> trained.addAll(exercise.zones()));
        if (trained.stream().anyMatch(LEG_ZONES::contains)) {
            trained.addAll(LEG_ZONES);
        }
        Set<Zone> closed = new HashSet<>(reading.week().closed());
        closed.retainAll(trained);
        return closed;
    }

    /**
     * The cards that may train the legs (23/12, Luca: «Gambe ogni giorno per uno che fa anche corsa nel piano?»): as many as the
     * athlete said, or {@link #MOST_LEG_CARDS} for who also trains a sport of the legs - first the ones with the leg exercises
     * they asked for, then the ones with the most. All of them without such a sport, or when the cards are for the legs.
     */
    private static Set<Integer> legCards(Reading reading, Map<String, CatalogExercise> known) {
        List<Integer> cards = new ArrayList<>();
        for (int card = 0; card < reading.sheets().size(); card++) {
            cards.add(card);
        }
        Integer said = reading.week().legs();
        int most = said != null ? said : reading.rules().legSport() && !askedForLegs(reading) ? MOST_LEG_CARDS : cards.size();
        if (cards.size() <= most) {
            return Set.copyOf(cards);
        }
        cards.sort(Comparator.comparingLong((Integer card) -> -legsIn(reading.sheets().get(card), known, reading.wanted()))
                .thenComparingLong(card -> -legsIn(reading.sheets().get(card), known, known.keySet())));
        return Set.copyOf(cards.subList(0, most));
    }

    /** How many exercises of the card train the legs, among these. */
    private static long legsIn(Sheet sheet, Map<String, CatalogExercise> known, Set<String> among) {
        return sheet.lines().stream().filter(line -> among.contains(line.id()) && known.containsKey(line.id())
                && trains(known.get(line.id()), LEG_ZONES)).count();
    }

    /**
     * Whether earlier cards of the week have this exercise already, as many as it goes in: one, or the number the athlete said.
     * For everybody, whatever their method and also for one they named (23/12, Luca: «non c'è variabilità negli esercizi se non
     * glielo chiedo»: the same curl and the same pushdown in three cards).
     */
    private static boolean inAnotherCard(Reading reading, String id, Map<String, Integer> cardsSoFar) {
        int before = cardsSoFar.merge(id, 1, Integer::sum) - 1;
        return reading.only().isEmpty() && before >= cardsFor(reading, id);
    }

    // ---------- gli esercizi chiesti ----------

    /**
     * Gli esercizi che l'atleta ha chiesto e che le schede non hanno (04/12, un tester con panca, rematore, lat machine,
     * alzate e lento scritti nel riquadro; Luca: «devono per forza esserci nella scheda. Per forza»). Solo quelli che si
     * possono dare: un id fuori dal catalogo permesso - tolto per un dolore, per il luogo - resta fuori, perché la
     * sicurezza viene prima, e uno che l'atleta ha anche detto di non volere pure. Nell'ordine del catalogo, per avere
     * sempre la stessa richiesta.
     */
    public List<String> missing(Reading reading, GymCatalogue.Allowed allowed) {
        Map<String, CatalogExercise> known = allowed.byId();
        List<String> missing = new ArrayList<>();
        for (String id : new java.util.TreeSet<>(reading.wanted())) {
            if (!known.containsKey(id)) {
                log.info("An asked gym exercise is not allowed for this athlete: {}",
                        ExerciseCatalog.ID.matcher(id).matches() ? id : "not an id");
            } else if (!reading.unwanted().contains(id) && reading.cardsWith(id) < cardsFor(reading, id)) {
                missing.add(id);
            }
        }
        return missing;
    }

    /** In how many cards of the week an exercise goes: one, or the number the athlete said (23/12), never more than the cards. */
    private static int cardsFor(Reading reading, String id) {
        return Math.min(reading.sheets().size(), reading.week().times().getOrDefault(id, 1));
    }

    /**
     * The reading with the exercises the server read in the athlete's words among the asked ones (21/12): a coach who
     * leaves an asked exercise out of {@code wanted} no longer leaves it out of the cards. For each exercise named, one of
     * its variants already in the cards, or else the first the athlete may do; nothing when the coach read it already, when
     * the athlete refused one of them, or when none is allowed for them.
     *
     * @param named one list of ids per exercise named, in catalogue order ({@link ExerciseCatalog#namedIn})
     */
    public Reading withNamed(Reading reading, List<List<String>> named, GymCatalogue.Allowed allowed) {
        Map<String, CatalogExercise> known = allowed.byId();
        Set<String> more = new java.util.LinkedHashSet<>();
        for (List<String> family : named) {
            if (family.stream().anyMatch(id -> reading.wanted().contains(id) || reading.unwanted().contains(id))) {
                continue;
            }
            Optional<String> chosen = family.stream().filter(reading::has).findFirst()
                    .or(() -> family.stream().filter(known::containsKey).findFirst());
            if (chosen.isEmpty()) {
                log.info("A named gym exercise is not allowed for this athlete: {}", family.get(0));
            } else {
                more.add(chosen.get());
            }
        }
        return reading.withWanted(more);
    }

    /**
     * The cards with every asked exercise still missing, put by the server at the end of a card, the last way, after the
     * coach was called again to do it: the shortest among the cards that train its part already, or the shortest of all.
     */
    public Reading withEveryAsked(Reading reading, GymCatalogue.Allowed allowed) {
        Map<String, CatalogExercise> known = allowed.byId();
        Reading filled = reading;
        for (String id : missing(reading, allowed)) {
            CatalogExercise exercise = known.get(id);
            while (filled.cardsWith(id) < cardsFor(filled, id)) {
                Reading now = filled;
                int card = java.util.stream.IntStream.range(0, now.sheets().size()).boxed()
                        .filter(one -> !now.sheets().get(one).has(id))
                        .min(Comparator.comparing((Integer one) -> now.sheets().get(one).lines().stream()
                                        .noneMatch(line -> known.containsKey(line.id())
                                                && trains(known.get(line.id()), exercise.zones())))
                                .thenComparingInt(one -> now.sheets().get(one).lines().size()))
                        .orElseThrow();
                log.info("Gym card: an asked exercise added by the server: {}", id);
                filled = filled.withAdded(card, Integer.MAX_VALUE, byTheServer(exercise));
            }
        }
        return filled;
    }

    /** The numbers of an exercise the server adds, from the table of the rules: a main lift 8-10, the rest 10-15. */
    private static Line byTheServer(CatalogExercise exercise) {
        boolean main = exercise.role() == CatalogExercise.Role.MAIN;
        boolean counted = exercise.dose() == Dose.REPS;
        int rest = main ? 150 : exercise.pattern() == CatalogExercise.Pattern.CORE ? 60 : DEFAULT_REST;
        return new Line(exercise.id(), DEFAULT_SETS, !counted ? 0 : main ? 8 : 10, !counted ? 0 : main ? 10 : 15, rest, null);
    }

    // ---------- la settimana (23/12) ----------

    /**
     * The cards without the exercises another card has, after the coach was asked to change them: in their place the closest
     * the athlete may do, that no card has and that can stay there - the same movement counted the same way (a plank may
     * become a crunch), then the same muscles and no others (a dip for a pushdown would load the shoulder), the same role, no
     * harder, with another tool of the gym. The coach's numbers stay, not the note, which was about the other. With nothing
     * close the exercise stays.
     */
    public Reading withoutRepeats(Reading reading, GymCatalogue.Allowed allowed) {
        Reading changed = reading;
        for (Fault fault : faults(reading, allowed)) {
            if (fault.reason() == Reason.IN_ANOTHER_CARD) {
                changed = withAnother(changed, fault.card(), fault.position(), allowed, Set.of());
            }
        }
        return changed;
    }

    /**
     * The cards after twelve weeks (01/01, Davide: «Ogni 12 settimane le schede vanno rifatte»): what the coach kept of the last
     * ones, except the main lifts and what the athlete asked for, becomes the closest exercise that was not there.
     */
    public Reading withoutTheLast(Reading reading, GymCatalogue.Allowed allowed, List<String> last) {
        if (last.isEmpty() || !reading.only().isEmpty()) {
            return reading;
        }
        Map<String, CatalogExercise> known = allowed.byId();
        Reading changed = reading;
        for (int card = 0; card < reading.sheets().size(); card++) {
            List<Line> lines = reading.sheets().get(card).lines();
            for (int position = 0; position < lines.size(); position++) {
                String id = lines.get(position).id();
                if (last.contains(id) && known.containsKey(id) && known.get(id).role() != CatalogExercise.Role.MAIN
                        && !reading.wanted().contains(id)) {
                    changed = withAnother(changed, card, position, allowed, Set.copyOf(last));
                }
            }
        }
        return changed;
    }

    /** The closest exercise in the place of this one ({@link #withoutRepeats}), never one of {@code not}; the same cards with none. */
    private Reading withAnother(Reading now, int card, int position, GymCatalogue.Allowed allowed, Set<String> not) {
        Line line = now.sheets().get(card).lines().get(position);
        CatalogExercise repeated = allowed.byId().get(line.id());
        Reading changed = allowed.exercises().stream()
                .filter(one -> one.pattern() == repeated.pattern()
                        && (one.dose() == repeated.dose() || one.pattern() == CatalogExercise.Pattern.CORE)
                        && one.technique() <= Math.max(2, repeated.technique()) && !now.has(one.id()) && !not.contains(one.id()))
                .sorted(Comparator.comparing((CatalogExercise one) -> one.technique() > repeated.technique())
                        .thenComparing(one -> !Set.copyOf(one.primaryMuscles())
                                .equals(Set.copyOf(repeated.primaryMuscles())))
                        .thenComparing(one -> shoulderHead(one) != shoulderHead(repeated))
                        .thenComparing(one -> !repeated.secondaryMuscles().containsAll(one.secondaryMuscles()))
                        .thenComparing(one -> one.role() != repeated.role())
                        .thenComparing(one -> one.unilateral() != repeated.unilateral())
                        .thenComparing(one -> !GYM_TOOLS.contains(one.equipment().tool())
                                || one.equipment().tool() == repeated.equipment().tool()))
                .map(one -> {
                    Line numbers = one.dose() == repeated.dose() ? line : byTheServer(one);
                    return now.with(card, position, new Line(one.id(), line.sets(), numbers.amount(),
                            numbers.upTo(), line.rest(), null, line.effort()));
                })
                .filter(next -> stays(next, allowed, card, position))
                .findFirst().orElse(now);
        log.info("Gym card: an exercise already used: {} -> {}", line.id(), changed.sheets().get(card).lines().get(position).id());
        return changed;
    }

    /** How many exercises the server changes at most to balance a week: more than any week needs, and an end to the loop. */
    private static final int MOST_BALANCED = 24;

    /**
     * The week balanced by the server, after the coach was asked to do it ({@link #outOfBalance}): in the place of each exercise
     * too many, one for the quadriceps, or for the part of the upper body the week trains least, by the movement it trains
     * least. Easy to do, with what their gym has (a leg press before a squat on a chair), in no other card. With nothing to put
     * there the exercise stays.
     */
    public Reading balanced(Reading reading, GymCatalogue.Allowed allowed) {
        Map<String, CatalogExercise> known = allowed.byId();
        Reading now = reading;
        for (int change = 0; change < MOST_BALANCED; change++) {
            Reading before = now;
            Optional<Reading> next = faults(before, allowed).stream().filter(fault -> fault.reason().balance())
                    .map(fault -> inItsPlace(before, fault, known, allowed)).flatMap(Optional::stream).findFirst();
            if (next.isEmpty()) {
                return now;
            }
            now = next.get();
        }
        return now;
    }

    private Optional<Reading> inItsPlace(Reading reading, Fault fault, Map<String, CatalogExercise> known,
            GymCatalogue.Allowed allowed) {
        Map<CatalogExercise.Pattern, Long> done = reading.sheets().stream().flatMap(sheet -> sheet.lines().stream())
                .map(line -> known.get(line.id())).filter(one -> one != null && one.pattern() != null)
                .collect(java.util.stream.Collectors.groupingBy(CatalogExercise::pattern, java.util.stream.Collectors.counting()));
        Set<CatalogExercise.Pattern> least = UPPER_PARTS.stream().min(Comparator.comparingLong(part -> part.stream()
                .mapToLong(pattern -> done.getOrDefault(pattern, 0L)).sum())).orElseThrow();
        return allowed.exercises().stream()
                .filter(one -> fault.reason() == Reason.BACK_OF_THE_LEGS_AGAIN ? isQuads(one)
                        : one.pattern() != null && least.contains(one.pattern()))
                .filter(one -> one.dose() == Dose.REPS && one.technique() <= 2 && !reading.has(one.id()))
                .sorted(Comparator.comparingLong((CatalogExercise one) -> done.getOrDefault(one.pattern(), 0L))
                        .thenComparing(CatalogExercise::technique)
                        .thenComparing(one -> !GYM_TOOLS.contains(one.equipment().tool()))
                        .thenComparing(CatalogExercise::minPlace)
                        .thenComparing(one -> one.role() != CatalogExercise.Role.MAIN))
                .map(one -> reading.with(fault.card(), fault.position(), byTheServer(one)))
                .filter(next -> faults(next, allowed).stream()
                        .noneMatch(other -> other.card() == fault.card() && other.position() == fault.position()))
                .findFirst().map(next -> {
                    log.info("Gym card: the week balanced by the server ({}): {} -> {}", fault.reason(), fault.id(),
                            next.sheets().get(fault.card()).lines().get(fault.position()).id());
                    return next;
                });
    }

    /** The head of the shoulder it trains, its place in {@link #SHOULDER_HEADS}; -1 for every other exercise. */
    private static int shoulderHead(CatalogExercise exercise) {
        return java.util.stream.IntStream.range(0, SHOULDER_HEADS.size())
                .filter(head -> SHOULDER_HEADS.get(head).contains(exercise.id())).findFirst().orElse(-1);
    }

    /** Whether the exercise at that place is still in the card when it is finished. */
    private boolean stays(Reading reading, GymCatalogue.Allowed allowed, int card, int position) {
        return faults(reading, allowed).stream()
                .noneMatch(fault -> fault.card() == card && fault.position() == position && !fault.reason().mayStay());
    }

    /**
     * The cards opened by the part of the body the athlete asked for («all'inizio di ogni scheda deve esserci un esercizio per
     * l'addome», 23/12, and the plank was last in all three): its exercise moves to the top of each card, whatever order the
     * rules give, and a card without one gets it from the catalogue.
     */
    public Reading opened(Reading reading, GymCatalogue.Allowed allowed) {
        Set<Zone> opens = reading.week().opens();
        if (opens.isEmpty() || !reading.only().isEmpty()) {
            return reading;
        }
        Map<String, CatalogExercise> known = allowed.byId();
        Reading opened = reading;
        for (int one = 0; one < reading.sheets().size(); one++) {
            int card = one;
            Reading now = opened;
            List<Line> lines = new ArrayList<>(now.sheets().get(card).lines());
            java.util.OptionalInt there = java.util.stream.IntStream.range(0, lines.size())
                    .filter(at -> known.containsKey(lines.get(at).id()) && trains(known.get(lines.get(at).id()), opens)
                            && stays(now, allowed, card, at)).findFirst();
            if (there.isPresent()) {
                lines.add(0, lines.remove(there.getAsInt()));
                opened = now.withLines(card, lines);
            } else {
                opened = allowed.exercises().stream()
                        .filter(exercise -> trains(exercise, opens) && exercise.technique() == 1 && !now.has(exercise.id()))
                        .map(exercise -> now.withAdded(card, 0, byTheServer(exercise)))
                        .filter(next -> stays(next, allowed, card, 0)).findFirst().orElse(now);
            }
        }
        return opened;
    }

    // ---------- la scheda che l'atleta vede ----------

    /**
     * Le schede finite: senza gli esercizi che non vanno ancora, con i numeri nei limiti, nei minuti chiesti, e con il
     * nome e come si esegue dal catalogo nella lingua dell'atleta. Vuote quando una scheda resta con meno di
     * {@link #LEAST_EXERCISES} esercizi: mezza scheda non si propone.
     */
    public List<GymCard> finish(Reading reading, GymCatalogue.Allowed allowed, GymBrief brief,
            SupportedLanguage language) {
        Map<String, CatalogExercise> known = allowed.byId();
        Set<Map.Entry<Integer, Integer>> faulty = new HashSet<>();
        for (Fault fault : faults(reading, allowed)) {
            if (fault.reason().mayStay()) {
                continue;
            }
            faulty.add(Map.entry(fault.card(), fault.position()));
            log.info("Gym card exercise dropped after the repairs: {} ({})", fault.reason(),
                    ExerciseCatalog.ID.matcher(fault.id()).matches() ? fault.id() : "not an id");
        }
        boolean withDays = hasItsDays(reading, brief);
        // The main lift is the first exercise, or the second under the one that opens the card.
        int openers = reading.week().opens().isEmpty() ? 0 : 1;
        List<GymCard> cards = new ArrayList<>();
        for (int card = 0; card < reading.sheets().size(); card++) {
            Sheet sheet = reading.sheets().get(card);
            List<ScannedExercise> exercises = new ArrayList<>();
            int seconds = WARM_UP_MINUTES * 60;
            boolean full = false;
            for (int position = 0; position < sheet.lines().size(); position++) {
                if (faulty.contains(Map.entry(card, position))) {
                    continue;
                }
                Line line = sheet.lines().get(position);
                // «Solo questi esercizi» (04/12): uno che l'atleta non ha scelto esce, in silenzio come uno sbagliato.
                if (!reading.only().isEmpty() && !reading.only().contains(line.id())) {
                    log.info("Gym card: an exercise not picked left out (only the picked ones)");
                    continue;
                }
                CatalogExercise exercise = known.get(line.id());
                boolean asked = reading.wanted().contains(line.id());
                // Al più sette esercizi, otto da 75 minuti (21/12): mai contro quelli chiesti o scelti.
                if (!asked && reading.only().isEmpty() && exercises.size() >= mostKept(brief)) {
                    log.info("Gym card cut to {} exercises", exercises.size());
                    continue;
                }
                // Senza un numero di serie valgono tre; il coach ne scrive da 2 a 4, 5 sul principale (21/12). Quelli che
                // l'atleta ha chiesto vincono (04/12).
                int most = exercises.size() <= openers ? MAIN_MOST_SETS : MOST_SETS;
                int sets = reading.asked().sets(line.id(), line.sets() <= 0 ? DEFAULT_SETS
                        : Math.max(LEAST_SETS, Math.min(most, line.sets())));
                int rest = reading.asked().rest(SetFields.onTheRestGrid(line.rest() > 0 ? line.rest() : DEFAULT_REST));
                int work = exercise.unilateral() ? 2 * WORK_SECONDS : WORK_SECONDS;
                int takes = sets * (work + rest);
                // Oltre i minuti chiesti gli ultimi esercizi escono: il coach mette in fondo quello che conta meno. Mai
                // uno che l'atleta ha chiesto (04/12): quello resta, e dopo il taglio restano solo quelli.
                if (!asked && (full || exercises.size() >= LEAST_EXERCISES
                        && seconds + takes > brief.minutes() * 60 * OVER_TIME)) {
                    if (!full) {
                        log.info("Gym card trimmed to its minutes: {} exercises kept", exercises.size());
                    }
                    full = true;
                    continue;
                }
                seconds += takes;
                exercises.add(exercise(exercise, line, sets, rest, language));
            }
            // Con gli esercizi scelti e basta una scheda può averne meno di tre: li ha scelti l'atleta.
            if (exercises.isEmpty() || reading.only().isEmpty() && exercises.size() < LEAST_EXERCISES) {
                return List.of();
            }
            cards.add(new GymCard(sheet.name(), withDays ? sheet.day() : null, sheet.why(), exercises));
        }
        if (withDays) {
            cards.sort(java.util.Comparator.comparing(GymCard::day));
        }
        return withTheirOwnNames(cards);
    }

    /**
     * The finished cards with an exercise changed by the coach that reads the whole plan ({@link PlanReviewer}, 28/12), or null
     * when the change does not hold: the exercise that comes in is one this athlete may do and no card has, the one that goes
     * out is in that card, and the week has no more faults than it had. The sets stay; the numbers too for the same role counted
     * the same way, and the server's own otherwise - a leg extension does not take the six heavy reps of a hip thrust.
     */
    public List<GymCard> swapped(List<GymCard> cards, PlanReviewer.Swap swap, GymCatalogue.Allowed allowed, WeekRules rules,
            SupportedLanguage language) {
        Map<String, CatalogExercise> known = allowed.byId();
        CatalogExercise in = known.get(swap.in());
        if (in == null || swap.card() < 0 || swap.card() >= cards.size()) {
            return null;
        }
        Reading before = readingOf(cards, rules);
        List<Line> lines = before.sheets().get(swap.card()).lines();
        int position = java.util.stream.IntStream.range(0, lines.size())
                .filter(at -> lines.get(at).id().equals(swap.out())).findFirst().orElse(-1);
        if (position < 0 || before.has(in.id())) {
            return null;
        }
        Line line = lines.get(position);
        CatalogExercise out = known.get(swap.out());
        // One side at a time may be what the athlete needs (01/01): who reads the plan does not put both back.
        if (out != null && out.unilateral() && !in.unilateral()) {
            return null;
        }
        boolean alike = out != null && out.role() == in.role() && out.dose() == in.dose();
        Line numbers = alike ? line : byTheServer(in);
        Line changed = new Line(in.id(), line.sets(), numbers.amount(), numbers.upTo(), numbers.rest(), null,
                alike ? line.effort() : null);
        Map<Reason, Long> had = byReason(faults(before, allowed));
        if (byReason(faults(before.with(swap.card(), position, changed), allowed)).entrySet().stream()
                .anyMatch(fault -> fault.getValue() > had.getOrDefault(fault.getKey(), 0L))) {
            return null;
        }
        List<GymCard> after = new ArrayList<>(cards);
        GymCard card = cards.get(swap.card());
        List<ScannedExercise> exercises = new ArrayList<>(card.exercises());
        exercises.set(position, exercise(in, changed, changed.sets(), changed.rest(), language));
        after.set(swap.card(), new GymCard(card.name(), card.day(), card.summary(), exercises));
        return after;
    }

    private static Map<Reason, Long> byReason(List<Fault> faults) {
        return faults.stream().collect(java.util.stream.Collectors.groupingBy(Fault::reason,
                java.util.stream.Collectors.counting()));
    }

    /** Finished cards read again as a coach's answer: only what {@link #faults} needs. */
    private static Reading readingOf(List<GymCard> cards, WeekRules rules) {
        List<Sheet> sheets = cards.stream().map(card -> new Sheet(card.name(), card.day(), card.summary(),
                card.exercises().stream().map(GymCardCheck::lineOf).toList())).toList();
        return new Reading(sheets, Set.of(), Set.of()).in(rules);
    }

    /** A finished exercise as the coach would write it: «8-12», «40"» and «25 m» are the numbers they start with. */
    private static Line lineOf(ScannedExercise exercise) {
        ScannedSet first = exercise.sets().isEmpty() ? null : exercise.sets().get(0);
        String reps = first == null || first.reps() == null ? "" : first.reps();
        java.util.regex.Matcher number = FIRST_NUMBER.matcher(reps);
        java.util.regex.Matcher range = RANGE.matcher(reps);
        return new Line(exercise.catalogId() == null ? "" : exercise.catalogId(), exercise.sets().size(),
                number.find() ? Integer.parseInt(number.group()) : 0, range.find() ? Integer.parseInt(range.group(2)) : 0,
                first == null || first.restSeconds() == null ? DEFAULT_REST : first.restSeconds(), null, exercise.effort());
    }

    /** No two cards with the same name: the ones that share it take a letter, in their order (23/12: two «Parte alta»). */
    private static List<GymCard> withTheirOwnNames(List<GymCard> cards) {
        Map<String, Integer> letters = new HashMap<>();
        return cards.stream().map(card -> {
            String name = card.name();
            if (name == null || cards.stream().filter(other -> name.equalsIgnoreCase(other.name())).count() < 2) {
                return card;
            }
            char letter = (char) ('A' + letters.merge(name.toLowerCase(java.util.Locale.ROOT), 1, Integer::sum) - 1);
            String cut = name.length() + 2 <= MAX_NAME ? name : name.substring(0, MAX_NAME - 2).strip();
            return new GymCard(cut + " " + letter, card.day(), card.summary(), card.exercises());
        }).toList();
    }

    /** How many exercises a card of this session keeps. */
    static int mostKept(GymBrief brief) {
        return Math.max(brief.minutes() >= LONG_SESSION_MINUTES ? MOST_KEPT_LONG : MOST_KEPT, GymBrief.exercisesIn(brief.minutes()));
    }

    /** Un esercizio della scheda: tante serie uguali, senza carico, con la nota del coach o come si esegue. */
    private static ScannedExercise exercise(CatalogExercise exercise, Line line, int sets, int rest,
            SupportedLanguage language) {
        String reps = repsOf(exercise.dose(), line.amount(), line.upTo());
        List<ScannedSet> written = new ArrayList<>();
        for (int set = 0; set < sets; set++) {
            written.add(new ScannedSet(reps, null, (short) rest));
        }
        String note = line.note() != null ? line.note() : exercise.cue(language.tag());
        // RIR and CED only on repetitions (21/12): a plank held for seconds or a carry over metres has no reserve. Never to
        // failure on a barbell squat or a hinge (the module: «mai al cedimento su stacchi, squat con il bilanciere»).
        Short effort = exercise.dose() == Dose.REPS ? line.effort() : null;
        boolean barbellLegs = exercise.equipment() == CatalogExercise.Equipment.BARBELL
                && (exercise.pattern() == CatalogExercise.Pattern.SQUAT || exercise.pattern() == CatalogExercise.Pattern.HINGE);
        if (effort != null && effort == app.myono.model.Effort.FAILURE && barbellLegs) {
            effort = 1;
        }
        return new ScannedExercise(exercise.name(language.tag()), written, note, exercise.id()).withEffort(effort);
    }

    /**
     * Le ripetizioni, i secondi o i metri, scritti come sulle schede e dentro ai limiti: repetitions as a range, «8-12»,
     * when the coach wrote one (21/12), seconds and metres always one number.
     */
    static String repsOf(Dose dose, int amount, int upTo) {
        return switch (dose) {
            case SECONDS -> Math.max(LEAST_SECONDS, Math.min(MOST_SECONDS, amount == 0 ? 40 : amount)) + "\"";
            case METRES -> Math.max(LEAST_METRES, Math.min(MOST_METRES, amount == 0 ? 25 : amount)) + " m";
            case REPS -> {
                int bottom = Math.max(1, Math.min(MOST_REPS, amount == 0 ? 10 : amount));
                int top = Math.min(MOST_REPS, upTo);
                yield top > bottom ? bottom + "-" + top : String.valueOf(bottom);
            }
        };
    }

    /**
     * Se le schede hanno ognuna il suo giorno: chiesti, tutti scritti e tutti diversi. Altrimenti nessuna ne ha uno - un
     * giorno su tre non dice quando fare le altre due.
     */
    private static boolean hasItsDays(Reading reading, GymBrief brief) {
        if (brief.daysByThePlan() || brief.oneCard()) {
            return false;
        }
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (Sheet sheet : reading.sheets()) {
            if (sheet.day() == null || !days.add(sheet.day())) {
                return false;
            }
        }
        return true;
    }
}
