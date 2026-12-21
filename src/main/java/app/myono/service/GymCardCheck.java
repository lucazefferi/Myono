package app.myono.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumSet;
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
                + " one that trains something the card or the week is missing");

        private final String said;

        Reason(String said) {
            this.said = said;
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
     * La risposta letta.
     *
     * @param sheets   le schede, al più quante chieste
     * @param unwanted gli id che l'atleta ha detto di non volere, come il coach li ha capiti dalle sue parole
     * @param wanted   gli id che l'atleta ha chiesto (04/12): ci sono per forza ({@link #missing}, {@link #withEveryAsked})
     * @param zones    le parti del corpo a cui l'atleta ha limitato le schede (04/12), vuoto quando non ne ha nominate
     * @param asked    i numeri che l'atleta ha chiesto (04/12)
     * @param only     con «Solo questi esercizi» (04/12) gli id scelti dal catalogo, e le schede sono fatte di loro; vuoto
     *                 altrimenti
     */
    public record Reading(List<Sheet> sheets, Set<String> unwanted, Set<String> wanted, Set<Zone> zones, Asked asked,
            Set<String> only) {

        public Reading {
            sheets = List.copyOf(sheets);
            unwanted = Set.copyOf(unwanted);
            wanted = Set.copyOf(wanted);
            zones = Set.copyOf(zones);
            asked = asked == null ? Asked.NOTHING : asked;
            only = only == null ? Set.of() : Set.copyOf(only);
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
            return new Reading(sheets, unwanted, all, zones, asked, onlyThese ? Set.copyOf(picked) : Set.of());
        }

        /** The same, with these ids among the asked ones too. */
        Reading withWanted(Set<String> more) {
            if (more.isEmpty()) {
                return this;
            }
            Set<String> all = new HashSet<>(wanted);
            all.addAll(more);
            return new Reading(sheets, unwanted, all, zones, asked, only);
        }

        /** La stessa, con un esercizio cambiato. */
        Reading with(int card, int position, Line line) {
            List<Sheet> changed = new ArrayList<>(sheets);
            changed.set(card, sheets.get(card).with(position, line));
            return new Reading(changed, unwanted, wanted, zones, asked, only);
        }

        /** La stessa, con un esercizio in più a quel posto della scheda (oltre l'ultimo, in fondo). */
        Reading withAdded(int card, int position, Line line) {
            List<Sheet> changed = new ArrayList<>(sheets);
            Sheet sheet = sheets.get(card);
            List<Line> lines = new ArrayList<>(sheet.lines());
            lines.add(Math.max(0, Math.min(lines.size(), position)), line);
            changed.set(card, new Sheet(sheet.name(), sheet.day(), sheet.why(), lines));
            return new Reading(changed, unwanted, wanted, zones, asked, only);
        }

        /** Se l'id c'è in una delle schede. */
        boolean has(String id) {
            return sheets.stream().anyMatch(sheet -> sheet.lines().stream().anyMatch(line -> line.id().equals(id)));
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
                    zones(root.path("zones")), asked(root.path("asked")));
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
        Map<String, Integer> setsFor = new java.util.HashMap<>();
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
                        : aThird(reading, known.get(id), patterns) ? Reason.THIRD_OF_THE_SAME_MOVEMENT : null;
                if (reason != null) {
                    faults.add(new Fault(card, position, id, reason));
                }
            }
        }
        return faults;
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
            } else if (!reading.unwanted().contains(id) && !reading.has(id)) {
                missing.add(id);
            }
        }
        return missing;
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
     * Le schede con ogni esercizio chiesto che ancora manca, messo da Java in fondo alla scheda più corta, con le serie e
     * il recupero di quando la risposta non li dice: l'ultima strada, dopo che il coach è stato richiamato a metterlo lui.
     */
    public Reading withEveryAsked(Reading reading, GymCatalogue.Allowed allowed) {
        Reading filled = reading;
        for (String id : missing(reading, allowed)) {
            int shortest = 0;
            for (int card = 1; card < filled.sheets().size(); card++) {
                if (filled.sheets().get(card).lines().size() < filled.sheets().get(shortest).lines().size()) {
                    shortest = card;
                }
            }
            log.info("Gym card: an asked exercise added by the server: {}", id);
            filled = filled.withAdded(shortest, Integer.MAX_VALUE, new Line(id, DEFAULT_SETS, 0, 0, DEFAULT_REST, null));
        }
        return filled;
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
        Set<Integer> faulty = new HashSet<>();
        for (Fault fault : faults(reading, allowed)) {
            faulty.add(fault.card() * MOST_EXERCISES + fault.position());
            log.info("Gym card exercise dropped after the repairs: {} ({})", fault.reason(),
                    ExerciseCatalog.ID.matcher(fault.id()).matches() ? fault.id() : "not an id");
        }
        boolean withDays = hasItsDays(reading, brief);
        List<GymCard> cards = new ArrayList<>();
        for (int card = 0; card < reading.sheets().size(); card++) {
            Sheet sheet = reading.sheets().get(card);
            List<ScannedExercise> exercises = new ArrayList<>();
            int seconds = WARM_UP_MINUTES * 60;
            boolean full = false;
            for (int position = 0; position < sheet.lines().size(); position++) {
                if (faulty.contains(card * MOST_EXERCISES + position)) {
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
                int most = exercises.isEmpty() ? MAIN_MOST_SETS : MOST_SETS;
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
        return List.copyOf(cards);
    }

    /** How many exercises a card of this session keeps. */
    static int mostKept(GymBrief brief) {
        return brief.minutes() >= LONG_SESSION_MINUTES ? MOST_KEPT_LONG : MOST_KEPT;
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
