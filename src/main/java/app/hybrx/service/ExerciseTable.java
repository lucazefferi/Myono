package app.hybrx.service;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

import app.hybrx.dto.CatalogExercise;
import app.hybrx.model.ExerciseLoad;

/**
 * I nomi di esercizio che si leggono senza chiedere a nessuno.
 *
 * <p>Il nome è testo libero, quindi la lettura vera la fa il modello ({@link ExerciseReader}). Ma
 * nove schede su dieci sono fatte di squat, panca e stacchi, e pagare una chiamata per sapere che lo
 * squat carica le gambe è una bolletta per niente: questa tabella risponde per i nomi comuni, in
 * italiano e in inglese, e al modello arriva solo quello che qui non c'è.
 *
 * <p><b>Conservativa di proposito.</b> Un nome ambiguo non si indovina: «row» può essere un
 * rematore col bilanciere o mille metri al vogatore, «swing» può essere pesante o no. Qui non c'è, e
 * lo legge il modello. Un nome sbagliato qui è sbagliato per sempre - la tabella non ci ripensa.
 *
 * <p><b>L'ordine delle regole decide.</b> Vince la prima che trova una parola del nome: «leg curl»
 * prima di «curl», «goblet squat» prima di «squat», «leg press» prima di «press», «leg raise» prima
 * di tutto quello che è gambe. {@code ExerciseTableTest} tiene un corpus di nomi veri, e tiene anche
 * che nessuna alternativa proposta qui sia a sua volta «gambe pesanti».
 */
final class ExerciseTable {

    /** Una lettura: che cosa carica, e con che cosa lo si può sostituire il giorno prima. */
    record Reading(ExerciseLoad load, String lighterAlternative) {
    }

    private record Rule(ExerciseLoad load, String alternative, List<String> words) {
    }

    private static final List<Rule> RULES = List.of(
            // Gambe, ma leggere: prima delle pesanti, perché ne contengono le parole.
            new Rule(ExerciseLoad.LIGHT_LEGS, null, List.of("goblet", "leg extension", "leg curl",
                    "calf", "calves", "polpacci", "polpaccio", "glute bridge", "ponte glutei",
                    "abductor", "abductors", "adductor", "adductors", "abduttori", "adduttori",
                    "wall sit", "step down")),
            new Rule(ExerciseLoad.CORE, null, List.of("leg raise", "leg raises", "plank", "crunch",
                    "crunches", "addominali", "sit up", "sit ups", "situp", "russian twist",
                    "hollow", "dead bug", "ab wheel", "core", "toes to bar")),
            new Rule(ExerciseLoad.CONDITIONING, null, List.of("vogatore", "rowerg", "row erg",
                    "skierg", "ski erg", "bike", "cyclette", "assault", "corda", "jump rope",
                    "double under", "double unders", "burpee", "burpees", "farmer", "farmers",
                    "battle rope", "battle ropes", "battling ropes")),
            // Gambe pesanti, un gruppo per alternativa.
            new Rule(ExerciseLoad.HEAVY_LEGS, "Leg extension", List.of("leg press", "pressa",
                    "affondi", "affondo", "lunge", "lunges", "bulgarian", "bulgaro", "bulgari",
                    "split squat", "step up", "step ups")),
            new Rule(ExerciseLoad.HEAVY_LEGS, "Goblet squat", List.of("squat", "squats", "hack",
                    "pistol", "wall ball", "wall balls")),
            new Rule(ExerciseLoad.HEAVY_LEGS, "Glute bridge", List.of("stacco", "stacchi",
                    "deadlift", "deadlifts", "rdl", "romanian", "good morning", "hip thrust",
                    "clean", "snatch", "strappo", "girata", "slancio",
                    // Dal 10/10, i nomi del catalogo per il CrossFit e l'Hyrox: prima di «press» e «shoulder», che
                    // li leggerebbero come parte alta.
                    "jerk", "devil press", "sandbag")),
            new Rule(ExerciseLoad.HEAVY_LEGS, "Calf raise", List.of("box jump", "box jumps",
                    "jump squat", "long jump", "broad jump", "salto in lungo")),
            new Rule(ExerciseLoad.HEAVY_LEGS, "Shoulder press", List.of("thruster", "thrusters")),
            new Rule(ExerciseLoad.HEAVY_LEGS, "Bike", List.of("slitta", "sled")),
            new Rule(ExerciseLoad.UPPER, null, List.of("panca", "bench", "trazioni", "pull up",
                    "pull ups", "pullup", "chin up", "chin ups", "lat", "pulldown", "rematore",
                    "curl", "press", "military", "shoulder", "spalle", "dip", "dips", "push up",
                    "push ups", "pushup", "piegamenti", "croci", "fly", "alzate", "french",
                    "tricipiti", "bicipiti", "face pull", "chest", "arnold", "shrug", "scrollate",
                    "bicep", "biceps", "tricep", "triceps", "pullover", "muscle up", "handstand",
                    "in verticale", "wall walk")));

    private ExerciseTable() {
    }

    /**
     * L'alternativa leggera di una gamba pesante del catalogo quando i suoi nomi non sono in tabella: quella del gruppo
     * di regole a cui lo schema somiglia di più.
     */
    private static final Map<CatalogExercise.Pattern, String> LIGHTER_BY_PATTERN = Map.of(
            CatalogExercise.Pattern.SQUAT, "Goblet squat",
            CatalogExercise.Pattern.HINGE, "Glute bridge",
            CatalogExercise.Pattern.POWER, "Glute bridge",
            CatalogExercise.Pattern.CARRY, "Glute bridge",
            CatalogExercise.Pattern.CONDITIONING, "Bike",
            CatalogExercise.Pattern.VERTICAL_PUSH, "Shoulder press");

    /**
     * La lettura di un esercizio del catalogo (dal 10/10): il carico è quello scritto nella voce, mai indovinato dal
     * nome; l'alternativa leggera, solo per le gambe pesanti, è quella della regola che trova uno dei suoi nomi, o
     * quella del suo schema ({@link #LIGHTER_BY_PATTERN}, «Leg extension» per gli altri).
     */
    static Reading read(CatalogExercise exercise) {
        if (exercise.load() != ExerciseLoad.HEAVY_LEGS) {
            return new Reading(exercise.load(), null);
        }
        String lighter = Stream.concat(Stream.of(exercise.nameEn(), exercise.nameIt()), exercise.aliases().stream())
                .map(ExerciseTable::read)
                .flatMap(Optional::stream)
                .map(Reading::lighterAlternative)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(LIGHTER_BY_PATTERN.getOrDefault(exercise.pattern(), "Leg extension"));
        return new Reading(ExerciseLoad.HEAVY_LEGS, lighter);
    }

    /** La lettura di un nome comune, o vuoto: vuoto vuol dire «chiedilo al modello». */
    static Optional<Reading> read(String name) {
        String words = " " + normalize(name) + " ";
        if (words.isBlank()) {
            return Optional.empty();
        }
        for (Rule rule : RULES) {
            for (String word : rule.words()) {
                // Parola intera: «lat» non deve trovarsi dentro «lateral» o «plate».
                if (words.contains(" " + word + " ")) {
                    return Optional.of(new Reading(rule.load(), rule.alternative()));
                }
            }
        }
        return Optional.empty();
    }

    /** Minuscolo, senza accenti e senza punteggiatura: «Step-Up» e «step up» sono lo stesso nome. */
    static String normalize(String name) {
        if (name == null) {
            return "";
        }
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return plain.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }
}
