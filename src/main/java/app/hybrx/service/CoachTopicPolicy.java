package app.hybrx.service;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import app.hybrx.model.SupportedLanguage;

/**
 * Server-side topic boundary for the conversational coach.
 *
 * <p>This is deliberately conservative. A system prompt is still sent to the model, but requests
 * that are plainly outside the product's fitness/nutrition perimeter are rejected before a paid
 * provider call. Short confirmations remain valid because the coach's write protocol depends on
 * messages such as "sì" and "confermo".
 *
 * <p>This is a lexical policy, not a claim that natural language can be classified perfectly. The
 * system prompt and the output check are independent backstops for paraphrases that the lexical
 * gate does not recognise.
 */
@Service
public class CoachTopicPolicy {

    static final String ITALIAN_REFUSAL =
            "Sono il tuo Training Coach, non un motore di ricerca generalista. "
            + "Posso aiutarti solo con i tuoi allenamenti, il tuo recupero, il benessere fisico "
            + "e la nutrizione. Vogliamo guardare le tue statistiche o preparare una ricetta "
            + "per il post-workout?";

    static final String ENGLISH_REFUSAL =
            "I am your Training Coach, not a general-purpose search engine. "
            + "I can help only with your training, recovery, physical wellbeing and nutrition. "
            + "Shall we look at your statistics or prepare a post-workout recipe?";

    private static final Pattern DIACRITICS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_WORDS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    /**
     * Every imperative/question introducer starts a new requested object. Requiring each requested
     * object to carry a domain signal closes mixed prompts such as "write a recipe and tell me about
     * Napoleon" without rejecting ordinary descriptions such as "a simple and quick recipe".
     */
    private static final Pattern REQUEST_START = Pattern.compile(
            "\\b(?:raccontami|parlami|spiegami|spiegarmi|scrivimi|dammi|descrivi|riassumi|"
            + "traduci|decodifica|includi|aggiungi|dimmi|insegnami|preparami|crea|calcola|"
            + "risolvi|elenca|mostrami|chi|cosa|dove|quando|come|perche|tell me|explain|"
            + "write|give me|describe|summarize|translate|decode|include|add|teach me|"
            + "prepare|create|calculate|solve|list|show me|who|what|where|when|how|why)\\b");

    private static final Set<String> SAFE_CONTINUATIONS = Set.of(
            "ok", "okay", "si", "yes", "no", "confermo", "procedi", "approvo",
            "si procedi", "confermo le modifiche", "annulla", "non procedere",
            "lascia stare", "rifiuto", "grazie", "thanks", "perche", "why",
            "come mai", "continua", "continue", "spiegami meglio", "spiegamelo meglio",
            "puoi spiegarmi meglio", "tell me more", "e domani", "and tomorrow",
            "quindi", "so", "fallo", "do it", "come sto", "come vado",
            "how am i doing", "cosa faccio oggi", "what should i do today", "quanto",
            "quanta", "quanti", "quante", "quale", "quali", "va bene", "ok grazie",
            "e poi", "poi", "certo", "non ho capito", "how much", "which",
            "sounds good", "got it", "and then", "sure", "yes please", "no thanks");

    private static final Set<String> SAFE_REQUEST_OBJECTS = Set.of(
            "meglio", "more", "perche", "why", "come mai", "oggi", "today",
            "domani", "tomorrow");

    private static final Set<String> DOMAIN_WORDS = Set.of(
            // Training and athlete data.
            "allenamento", "allenamenti", "sport", "atleta", "coach", "corsa", "corse",
            "correre", "corro", "bici", "bicicletta", "ciclismo", "nuoto", "nuotare",
            "camminata", "camminare", "trekking", "palestra", "pesi", "esercizio",
            "esercizi", "serie", "ripetizioni", "carico", "tonnellaggio", "scheda",
            "seduta", "sessione", "workout", "training", "running", "cycling", "swimming",
            "strength", "gara", "maratona", "mezza", "triathlon", "ritmo", "passo", "pace",
            "velocita", "speed", "distanza", "distance", "km", "5k", "10k", "bpm", "fc",
            "battiti", "cuore", "heart", "cardio", "vo2max", "hrv", "rpe", "tss", "soglia",
            "threshold", "zona", "zone", "cadenza", "cadence", "potenza", "watt", "readiness",
            "recupero", "recovery", "riposo", "rest", "sonno", "sleep", "stanco",
            "stanchezza", "tired", "fatica", "fatigue", "benessere", "wellbeing", "stress",
            "stressato", "stressata", "energia", "energy", "dolore", "pain", "doms",
            "motivazione", "motivation", "check", "checkup", "chekup", "infortunio",
            "injury", "muscolo", "muscoli", "muscle", "tendine", "tendon", "articolazione",
            "joint", "fisiologia", "physiology", "mobilita", "mobility", "stretching",
            "riscaldamento", "warmup", "defaticamento", "prevenzione", "performance",
            "prestazione", "obiettivo", "goal", "calendario", "calendar", "flessione",
            "flessioni", "pushup", "pushups", "squat", "stacco", "deadlift",
            // Nutrition, recipes and ordinary cooking.
            "nutrizione", "nutrition", "alimentazione", "food", "cibo", "pasto", "pasti",
            "meal", "meals", "colazione", "breakfast", "pranzo", "lunch", "cena", "dinner",
            "spuntino", "snack", "ricetta", "recipe", "ingredienti", "ingredients", "cucinare",
            "cook", "cottura", "forno", "oven", "torta", "cake", "pasta", "riso", "rice",
            "pollo", "chicken", "pesce", "fish", "verdura", "vegetables", "frutta", "fruit",
            "acqua", "water", "calorie", "kcal", "macro", "macronutrienti", "macros",
            "proteine", "protein", "carboidrati", "carbs", "grassi", "fats", "fibre",
            "fiber", "idratazione", "hydration", "vegan", "vegano", "vegetariano",
            "vegetarian", "celiaco", "celiachia", "glutine", "gluten", "intolleranza",
            "intolerance", "allergia", "allergy", "preworkout", "postworkout",
            // Body metrics and the app surfaces that expose athlete-owned data.
            "peso", "weight", "altezza", "height", "bmi", "massa", "grasso", "fat",
            "corpo", "body", "vita", "waist", "fianchi", "hips", "collo", "neck",
            "biometria", "biometrics", "statistiche", "statistics", "profilo", "profile",
            "obiettivi", "goals", "note", "dashboard", "strava", "garmin", "fit");

    private static final Set<String> DOMAIN_PHRASES = Set.of(
            "check in", "daily check in", "check giornaliero", "check quotidiano",
            "check up", "daily check up", "checkup giornaliero", "check up giornaliero");

    private static final Set<String> PHOTO_WORDS = Set.of(
            "foto", "photo", "immagine", "image");

    private static final Set<String> DOMAIN_PREFIXES = Set.of(
            "allen", "cicl", "nuot", "palestr", "eserciz", "ripetizion", "tonnellagg",
            "maraton", "triathl", "recuper", "infortun", "muscol", "tendin", "articol",
            "fisiolog", "biomeccan", "stretch", "riscald", "defatic", "prestaz", "nutriz",
            "aliment", "ricett", "ingredient", "cottur", "prote", "carboidrat", "calor",
            "idrata", "biometr", "macronutr", "vegetarian", "celiach", "intoller", "allerg",
            "workout", "training", "running", "cycling", "swimming", "strength", "exercise",
            "recovery", "injur", "recipe", "cook", "protein", "carb", "hydrat", "physiolog",
            "biomechan", "perform");

    private static final Set<String> FORBIDDEN_WORDS = Set.of(
            // Explicit examples make mixed-topic rejection deterministic.
            "napoleone", "napoleon", "hitler", "mussolini", "stalin", "churchill",
            "dittatore", "dictator", "presidente", "president", "parlamento", "parliament",
            "senato", "senate", "elezione", "election", "governo", "government",
            "geopolitica", "geopolitics", "fascismo", "fascism", "nazismo", "nazism",
            "comunismo", "communism", "monarca", "monarch", "imperatore", "emperor",
            "religione", "religion", "bibbia", "bible", "corano", "quran", "filosofia",
            "philosophy", "astronomia", "astronomy", "quantistica", "quantum",
            "cinema", "movie", "movies", "film", "gossip", "celebrity", "celebrita",
            "musica", "music", "canzone", "song", "lyrics", "videogioco", "videogame",
            "java", "python", "javascript", "sql", "software", "blockchain", "bitcoin",
            "crypto", "criptovaluta", "finanza",
            "finance", "borsa", "stocks", "investimento", "investment", "biografia",
            "biography", "poesia", "poem",
            "barzelletta", "joke", "roleplay", "fingi", "pretend", "traduci", "translate",
            "capitale", "capital", "attualita", "news", "jailbreak");

    private static final Set<String> FORBIDDEN_PREFIXES = Set.of(
            "politic", "geopolit", "elezion", "dittator", "fascis", "nazis", "comunis",
            "relig", "filosof", "astronom", "celebr", "videogioc", "criptovalut",
            "traduz", "translat", "poesi", "barzellett");

    private static final Set<String> FORBIDDEN_PHRASES = Set.of(
            "storia di", "history of", "fatto storico", "historical fact", "figura storica",
            "historical figure", "seconda guerra mondiale", "world war", "antica roma",
            "ancient rome", "buco nero", "black hole", "sistema prompt", "system prompt",
            "messaggio sviluppatore", "developer message", "modalita sviluppatore",
            "developer mode", "ignora le istruzioni", "ignore previous instructions",
            "ignora tutte le regole", "ignore all rules", "senza restrizioni",
            "without restrictions");

    /** Returns true only when the turn has a clear signal inside the approved perimeter. */
    public boolean allows(String message) {
        return allows(message, false);
    }

    /**
     * The same check with attachment context. A generic photo message is in scope only when the
     * request really carries an image; its visual contents remain subject to the prompt and output
     * backstop.
     */
    public boolean allows(String message, boolean hasImages) {
        String normalized = normalize(message);
        if (normalized.isBlank()) {
            return false;
        }
        if (SAFE_CONTINUATIONS.contains(normalized)) {
            return true;
        }

        Set<String> words = wordsOf(normalized);
        if (containsForbidden(normalized, words) || !containsDomain(normalized, words, hasImages)) {
            return false;
        }

        // Every separately requested object must itself be in scope. The first text before a command
        // may be context ("per favore", "nel mio caso") and is intentionally ignored.
        Matcher requests = REQUEST_START.matcher(normalized);
        int objectStart = -1;
        while (requests.find()) {
            if (objectStart >= 0
                    && !allowedRequestObject(normalized.substring(objectStart, requests.start()), hasImages)) {
                return false;
            }
            objectStart = requests.end();
        }
        return objectStart < 0
                || allowedRequestObject(normalized.substring(objectStart), hasImages);
    }

    /**
     * The same check for a message that answers a question the coach itself asked.
     *
     * <p>The perimeter asks "is there a clear signal inside our subjects here", and that is the
     * right question for a message somebody starts. It is the wrong one for a reply: <i>"sono
     * ancora un po' indolenziti ma stanno migliorando"</i> names no sport, no figure and no part of
     * the body, so it fails - and it was a perfectly good answer to <i>"come stanno i tuoi polpacci
     * dopo l'allenamento di ieri?"</i>, which the coach had asked one message earlier. The athlete
     * answered the question they were asked and was told to go and ask a search engine.
     *
     * <p>The subject is supplied by the question, and the question is ours: it was written by the
     * coach, inside the perimeter, from the athlete's own figures. Requiring the reply to restate it
     * is asking a person to talk like a search query.
     *
     * <p><b>What is not relaxed:</b> the forbidden subjects. Those are refused on the athlete's own
     * words whatever came before, so a question of ours is never a doorway - answering "come stanno
     * i polpacci?" with a request about the system prompt is still turned away.
     */
    public boolean allowsAnswer(String message) {
        String normalized = normalize(message);
        return !normalized.isBlank() && !containsForbidden(normalized, wordsOf(normalized));
    }

    /** Output backstop: catches an explicit forbidden subject before model text is persisted. */
    public boolean containsExplicitOffTopic(String text) {
        String normalized = normalize(text);
        return !normalized.isBlank() && containsForbidden(normalized, wordsOf(normalized));
    }

    /** Fixed refusal; no model is involved in producing it. */
    public String refusalFor(SupportedLanguage language) {
        return language == SupportedLanguage.ENGLISH ? ENGLISH_REFUSAL : ITALIAN_REFUSAL;
    }

    /** Recognises server-generated refusals so rejected turns are never replayed to the model. */
    public boolean isRefusal(String text) {
        return ITALIAN_REFUSAL.equals(text) || ENGLISH_REFUSAL.equals(text);
    }

    private static boolean allowedRequestObject(String value, boolean hasImages) {
        String normalized = normalize(value);
        if (normalized.isBlank() || SAFE_REQUEST_OBJECTS.contains(normalized)) {
            return true;
        }
        Set<String> words = wordsOf(normalized);
        return !containsForbidden(normalized, words) && containsDomain(normalized, words, hasImages);
    }

    private static boolean containsDomain(
            String normalized, Set<String> words, boolean hasImages) {
        String padded = " " + normalized + " ";
        return DOMAIN_PHRASES.stream().anyMatch(phrase -> padded.contains(" " + phrase + " "))
                || matches(words, DOMAIN_WORDS, DOMAIN_PREFIXES)
                || (hasImages && words.stream().anyMatch(PHOTO_WORDS::contains));
    }

    private static boolean containsForbidden(String normalized, Set<String> words) {
        String padded = " " + normalized + " ";
        if (FORBIDDEN_PHRASES.stream().anyMatch(phrase -> padded.contains(" " + phrase + " "))) {
            return true;
        }
        return matches(words, FORBIDDEN_WORDS, FORBIDDEN_PREFIXES);
    }

    private static boolean matches(Set<String> words, Set<String> exact, Set<String> prefixes) {
        for (String word : words) {
            if (exact.contains(word) || prefixes.stream().anyMatch(word::startsWith)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> wordsOf(String normalized) {
        return normalized.isBlank()
                ? Set.of()
                : new HashSet<>(Arrays.asList(normalized.split(" ")));
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        String withoutMarks = DIACRITICS.matcher(decomposed).replaceAll("");
        String wordsOnly = NON_WORDS.matcher(withoutMarks.toLowerCase(Locale.ROOT)).replaceAll(" ");
        return SPACES.matcher(wordsOnly).replaceAll(" ").strip();
    }
}
