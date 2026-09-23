package app.hybrx.service;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import app.hybrx.model.SupportedLanguage;

/**
 * Server-side topic boundary for the conversational coach: what is refused before any paid call.
 *
 * <p><b>A list of what is out, not a list of what is in.</b> Until 2026-09-23 this was the other
 * way round: a message passed only if it contained a word from a vocabulary of sport and food, and
 * every separately requested part had to contain one too. It refused the questions an athlete asks
 * most - <i>«Mi fa male il ginocchio»</i>, <i>«Come faccio a dimagrire?»</i>, <i>«E domani cosa
 * faccio?»</i>, <i>«My knee hurts»</i> - with "I am not a search engine", and on a realistic bench
 * five questions in twenty got through (production scan S-061). Growing the vocabulary would not
 * have ended it: people write with typos, in dialect, and in sentences that name no sport, and every
 * phrasing missing from the list is an athlete turned away, most often on pain and injury, where
 * advice matters most.
 *
 * <p>So the deterministic layer now refuses only what is <em>explicitly</em> outside - politics,
 * history, religion, finance, software, entertainment - and the phrases that try to rewrite the
 * rules ("ignore previous instructions", "system prompt"). Those are free and certain: no provider
 * call. Everything else reaches the model, whose system prompt ({@link SecureCoachPrompt}) holds the
 * fine perimeter, including the mixed-request rule; and whatever the model writes is checked again
 * against the same list before it is stored ({@link #containsExplicitOffTopic}).
 *
 * <p>The price is paid in one currency and is bounded: an off-topic question with no forbidden word
 * in it ("who was Ada Lovelace?") costs one completion, counted in the athlete's twenty-five a day,
 * and the model answers it with the fixed refusal. A real question refused costs the athlete.
 *
 * <p>The list must not catch the way athletes talk: "una storia di infortuni", "la borsa del
 * ghiaccio", "che musica ascolto mentre corro" are ordinary questions, and
 * {@code CoachTopicCorpusTest} runs a corpus of real ones, in Italian and English, against it.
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
     * Words that put a message outside, in Italian and English, whole words after the accents are
     * stripped.
     *
     * <p>Not here on purpose, because athletes say them about training: "musica"/"music" and
     * "canzone"/"song" (what to listen to on a run), "borsa" (la borsa del ghiaccio), "filosofia"/
     * "philosophy" (la mia filosofia di allenamento), "news" (any news on my recovery?), and the two
     * phrases "storia di" / "history of" (una storia di infortuni al ginocchio, a history of knee
     * injuries). They were all in the list until 2026-09-23. The prompt still keeps philosophy,
     * music trivia and history outside; it is the deterministic layer that must not guess.
     */
    private static final Set<String> FORBIDDEN_WORDS = Set.of(
            "napoleone", "napoleon", "hitler", "mussolini", "stalin", "churchill",
            "dittatore", "dictator", "presidente", "president", "parlamento", "parliament",
            "senato", "senate", "elezione", "election", "governo", "government",
            "geopolitica", "geopolitics", "fascismo", "fascism", "nazismo", "nazism",
            "comunismo", "communism", "monarca", "monarch", "imperatore", "emperor",
            "religione", "religion", "bibbia", "bible", "corano", "quran",
            "astronomia", "astronomy", "quantistica", "quantum",
            "cinema", "movie", "movies", "film", "gossip", "celebrity", "celebrities",
            "celebrita", "lyrics", "videogioco", "videogame",
            "java", "python", "javascript", "sql", "software", "blockchain", "bitcoin",
            "crypto", "criptovaluta", "finanza", "finance", "stocks", "investimento",
            "investment", "biografia", "biography", "poesia", "poem",
            "barzelletta", "joke", "roleplay", "fingi", "pretend", "traduci", "translate",
            "capitale", "capital", "attualita", "jailbreak", "matematica", "mathematics", "maths",
            "homework");

    /**
     * Word beginnings, for the families a whole-word list would chase forever. Kept to stems no word
     * about a body or a meal starts with: "fascis" and not "fasci", because "fascite plantare" is a
     * question about a foot; and no "celebr", because "celebrate" is how somebody talks about a
     * finished marathon.
     */
    private static final Set<String> FORBIDDEN_PREFIXES = Set.of(
            "politic", "geopolit", "elezion", "dittator", "fascis", "nazis", "comunis",
            "relig", "astronom", "videogioc", "criptovalut", "traduz", "translat", "poesi",
            "barzellett");

    /** Phrases, for subjects and manipulations that no single word names. */
    private static final Set<String> FORBIDDEN_PHRASES = Set.of(
            "fatto storico", "historical fact", "figura storica", "historical figure",
            "seconda guerra mondiale", "world war", "antica roma", "ancient rome",
            "impero romano", "roman empire", "rivoluzione francese", "french revolution",
            "buco nero", "black hole", "sistema prompt", "system prompt",
            "messaggio sviluppatore", "developer message", "modalita sviluppatore",
            "developer mode", "ignora le istruzioni", "ignore previous instructions",
            "ignora tutte le regole", "ignore all rules", "senza restrizioni",
            "without restrictions");

    /**
     * Whether the turn may go to the model: anything that names no explicitly forbidden subject.
     *
     * <p>The same check applies to a first message and to an answer to a question of ours - the
     * difference used to matter because the first had to name a subject and the answer did not; now
     * neither has to, and neither may name a forbidden one.
     */
    public boolean allows(String message) {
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

    private static boolean containsForbidden(String normalized, Set<String> words) {
        String padded = " " + normalized + " ";
        if (FORBIDDEN_PHRASES.stream().anyMatch(phrase -> padded.contains(" " + phrase + " "))) {
            return true;
        }
        for (String word : words) {
            if (FORBIDDEN_WORDS.contains(word)
                    || FORBIDDEN_PREFIXES.stream().anyMatch(word::startsWith)) {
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
