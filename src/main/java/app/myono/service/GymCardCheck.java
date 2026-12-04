package app.myono.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 * ({@link GymRules}). Una regola data come contesto si segue quasi sempre, non sempre: quello che non può saltare lo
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

    static final int MOST_SETS = 6;

    /** Le serie di un esercizio a cui la risposta non le ha date. */
    static final int DEFAULT_SETS = 3;
    private static final int MOST_REPS = 30;
    private static final int LEAST_SECONDS = 10;
    private static final int MOST_SECONDS = 120;
    private static final int LEAST_METRES = 5;
    private static final int MOST_METRES = 200;

    /** Il recupero di una serie che la risposta non dice. */
    private static final int DEFAULT_REST = 90;

    /** Il riscaldamento e il lavoro di una serie, per contare i minuti come li conta il coach ({@link GymRules}). */
    static final int WARM_UP_MINUTES = 8;
    private static final int WORK_SECONDS = 40;

    /** Quanto una scheda può passare i minuti chiesti prima di perdere gli ultimi esercizi: un quinto. */
    private static final double OVER_TIME = 1.2;

    /** Come {@code training_plans.name}. */
    private static final int MAX_NAME = 120;

    /** «Perché questa scheda», al più: il resto dei cinquecento della colonna è del riscaldamento che Java aggiunge. */
    static final int MAX_WHY = 360;

    private static final Pattern FIRST_NUMBER = Pattern.compile("\\d{1,3}");

    private final ObjectMapper json;

    public GymCardCheck(ObjectMapper json) {
        this.json = json;
    }

    /** Perché un esercizio della risposta non va. Il nome è quello che si dice al coach quando deve cambiarlo. */
    public enum Reason {
        NOT_IN_THE_CATALOGUE("it is not an id of the catalogue you were given"),
        TWICE_IN_THE_CARD("it is already in this card"),
        NOT_WANTED("the athlete said they do not want it");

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

    /** Un esercizio come la risposta lo scrive, non ancora controllato. */
    public record Line(String id, int sets, int amount, int rest, String note) {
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
     * La risposta letta.
     *
     * @param sheets   le schede, al più quante chieste
     * @param unwanted gli id che l'atleta ha detto di non volere, come il coach li ha capiti dalle sue parole
     * @param wanted   gli id che l'atleta ha chiesto (04/12): ci sono per forza ({@link #missing}, {@link #withEveryAsked})
     */
    public record Reading(List<Sheet> sheets, Set<String> unwanted, Set<String> wanted) {

        public Reading {
            sheets = List.copyOf(sheets);
            unwanted = Set.copyOf(unwanted);
            wanted = Set.copyOf(wanted);
        }

        /** La stessa, con un esercizio cambiato. */
        Reading with(int card, int position, Line line) {
            List<Sheet> changed = new ArrayList<>(sheets);
            changed.set(card, sheets.get(card).with(position, line));
            return new Reading(changed, unwanted, wanted);
        }

        /** La stessa, con un esercizio in più a quel posto della scheda (oltre l'ultimo, in fondo). */
        Reading withAdded(int card, int position, Line line) {
            List<Sheet> changed = new ArrayList<>(sheets);
            Sheet sheet = sheets.get(card);
            List<Line> lines = new ArrayList<>(sheet.lines());
            lines.add(Math.max(0, Math.min(lines.size(), position)), line);
            changed.set(card, new Sheet(sheet.name(), sheet.day(), sheet.why(), lines));
            return new Reading(changed, unwanted, wanted);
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
            return sheets.isEmpty() ? null : new Reading(sheets, ids(root.path("unwanted")), ids(root.path("wanted")));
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

    /** Un esercizio della risposta; lo stesso formato per la scheda e per una sostituzione. */
    Line line(JsonNode node) {
        return new Line(node.path("id").isTextual() ? node.path("id").asString("").strip() : "",
                number(node.path("sets")), number(node.path("reps")), number(node.path("rest")),
                text(node.path("note"), TextLimits.EXERCISE_NOTES));
    }

    /** Un numero scritto come numero o come testo («8», «8-10», «40s»): il primo che c'è, o zero. */
    private static int number(JsonNode node) {
        if (node.isNumber()) {
            return node.asInt(0);
        }
        Matcher found = FIRST_NUMBER.matcher(node.isTextual() ? node.asString("") : "");
        return found.find() ? Integer.parseInt(found.group()) : 0;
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
            List<Line> lines = reading.sheets().get(card).lines();
            for (int position = 0; position < lines.size(); position++) {
                String id = lines.get(position).id();
                Reason reason = !known.containsKey(id) ? Reason.NOT_IN_THE_CATALOGUE
                        : reading.unwanted().contains(id) ? Reason.NOT_WANTED
                        : !seen.add(id) ? Reason.TWICE_IN_THE_CARD : null;
                if (reason != null) {
                    faults.add(new Fault(card, position, id, reason));
                }
            }
        }
        return faults;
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
            filled = filled.withAdded(shortest, Integer.MAX_VALUE, new Line(id, DEFAULT_SETS, 0, DEFAULT_REST, null));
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
                CatalogExercise exercise = known.get(line.id());
                // Senza un numero di serie valgono tre, come per le ripetizioni e il recupero che mancano.
                int sets = line.sets() <= 0 ? DEFAULT_SETS : Math.min(MOST_SETS, line.sets());
                int rest = SetFields.onTheRestGrid(line.rest() > 0 ? line.rest() : DEFAULT_REST);
                int work = exercise.unilateral() ? 2 * WORK_SECONDS : WORK_SECONDS;
                int takes = sets * (work + rest);
                // Oltre i minuti chiesti gli ultimi esercizi escono: il coach mette in fondo quello che conta meno. Mai
                // uno che l'atleta ha chiesto (04/12): quello resta, e dopo il taglio restano solo quelli.
                boolean asked = reading.wanted().contains(line.id());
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
            if (exercises.size() < LEAST_EXERCISES) {
                return List.of();
            }
            cards.add(new GymCard(sheet.name(), withDays ? sheet.day() : null, sheet.why(), exercises));
        }
        if (withDays) {
            cards.sort(java.util.Comparator.comparing(GymCard::day));
        }
        return List.copyOf(cards);
    }

    /** Un esercizio della scheda: tante serie uguali, senza carico, con la nota del coach o come si esegue. */
    private static ScannedExercise exercise(CatalogExercise exercise, Line line, int sets, int rest,
            SupportedLanguage language) {
        String reps = repsOf(exercise.dose(), line.amount());
        List<ScannedSet> written = new ArrayList<>();
        for (int set = 0; set < sets; set++) {
            written.add(new ScannedSet(reps, null, (short) rest));
        }
        String note = line.note() != null ? line.note() : exercise.cue(language.tag());
        return new ScannedExercise(exercise.name(language.tag()), written, note, exercise.id());
    }

    /** Le ripetizioni, i secondi o i metri, scritti come sulle schede e dentro ai limiti. */
    static String repsOf(Dose dose, int amount) {
        return switch (dose) {
            case SECONDS -> Math.max(LEAST_SECONDS, Math.min(MOST_SECONDS, amount == 0 ? 40 : amount)) + "\"";
            case METRES -> Math.max(LEAST_METRES, Math.min(MOST_METRES, amount == 0 ? 25 : amount)) + " m";
            case REPS -> String.valueOf(Math.max(1, Math.min(MOST_REPS, amount == 0 ? 10 : amount)));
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
