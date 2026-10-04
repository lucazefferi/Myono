package app.hybrx.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import app.hybrx.dto.CatalogExercise;

/**
 * Un esercizio chiesto per nome in chat, fra quelli dell'atleta: esatto, simile o niente (04/10,
 * `docs/lavoro/CATALOGO-ESERCIZI.md` §4.5).
 *
 * <p><b>Perché.</b> Luca: <i>«se al modello chiedo il record di panca piana, lo deve trovare sia se lo scrivo in
 * inglese o in italiano»</i>, e <i>«se non lo trova con match esatto deve dirlo e proporre il record con il nome
 * esercizio simile; prima meglio farlo in Java, il modello deve entrare solo se con Java non è possibile»</i>. Prima
 * lo strumento confrontava il testo così com'era: «bench press» non trovava la «Panca piana» della scheda.
 *
 * <p><b>La scala, tutta in Java fino all'ultimo gradino.</b>
 * <ol>
 *   <li><b>Esatto</b>: lo stesso nome, senza accenti e maiuscole; oppure uno dei nomi o dei sinonimi, nelle due
 *       lingue, degli esercizi del catalogo che la domanda vuol dire ({@link ExerciseCatalog#meaning}): «record panca»
 *       trova la «Panca piana» e la «Bench press» dell'atleta.</li>
 *   <li><b>Simile</b>: nessuno esatto, ma un esercizio dell'atleta con una parola in comune o che comincia allo stesso
 *       modo - «panca» e la «panca personal» che l'atleta ha scritto lui - o che contiene per intero un nome
 *       dell'esercizio chiesto, come «Bench press 1RM» chiedendo «panca». Al più tre, i più vicini prima, e una frase
 *       scritta qui, nella lingua dell'atleta, che il modello dice prima: non presenta il simile come quello chiesto.</li>
 *   <li><b>Niente</b>: allora l'elenco dei nomi dell'atleta va al modello, che è già nella conversazione e sceglie
 *       quello che vuol dire la stessa cosa («distensioni» e la «chest press» della scheda), o dice che non c'è.
 *       Nessuna chiamata in più: è un giro di strumenti dello stesso turno.</li>
 * </ol>
 *
 * <p>Il nome che arriva dal modello è un dato: si confronta in memoria, e le righe le hanno già lette i chiamanti,
 * con l'atleta dentro la query.
 */
@Component
public class ExerciseLookup {

    /** Come ha trovato. */
    public enum Match { EXACT, SIMILAR, NONE }

    /**
     * Quello che ha trovato.
     *
     * @param names    i nomi dell'atleta che rispondono, come li ha scritti: tutti gli esatti, o al più
     *                 {@value #MOST_SIMILAR} simili, i più vicini prima; vuoto per {@code NONE}
     * @param sayFirst la frase da dire prima, per i simili; null altrimenti
     */
    public record Found(Match match, List<String> names, String sayFirst) {
    }

    /** I simili: tre bastano a riconoscere quello giusto, di più è un elenco. */
    static final int MOST_SIMILAR = 3;

    /** Le parole che non dicono quale esercizio: articoli, preposizioni, e quello che si chiede di lui. */
    private static final Set<String> EMPTY_WORDS = Set.of("con", "del", "della", "dei", "delle", "per", "the", "with",
            "and", "for", "record", "massimale", "max", "best", "pr");

    private final ExerciseCatalog catalog;
    private final MessageSource messages;
    private final AthleteLanguage language;

    public ExerciseLookup(ExerciseCatalog catalog, MessageSource messages, AthleteLanguage language) {
        this.catalog = catalog;
        this.messages = messages;
        this.language = language;
    }

    /**
     * L'esercizio chiesto, fra i nomi dell'atleta.
     *
     * @param asked  il nome come l'ha passato il modello
     * @param theirs i nomi degli esercizi dell'atleta, come li ha scritti, già letti dal chiamante
     */
    public Found find(UUID userId, String asked, Collection<String> theirs) {
        // «record panca» chiede la panca: le parole che non dicono quale esercizio si tolgono prima di cercare.
        List<String> words = List.of(ExerciseCatalog.normalize(asked).split(" ")).stream()
                .filter(word -> !word.isEmpty() && !EMPTY_WORDS.contains(word))
                .toList();
        String wanted = String.join(" ", words);
        if (wanted.isEmpty()) {
            return new Found(Match.NONE, List.of(), null);
        }
        Map<String, String> byKey = new LinkedHashMap<>();
        for (String name : theirs) {
            if (name != null && !name.isBlank()) {
                byKey.putIfAbsent(ExerciseCatalog.normalize(name), name);
            }
        }

        Set<String> exactKeys = new HashSet<>();
        exactKeys.add(wanted);
        for (CatalogExercise meant : catalog.meaning(wanted)) {
            exactKeys.addAll(catalog.namesOf(meant));
        }
        List<String> exact = byKey.entrySet().stream()
                .filter(entry -> exactKeys.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .toList();
        if (!exact.isEmpty()) {
            return new Found(Match.EXACT, exact, null);
        }

        List<String> longWords = words.stream().filter(word -> word.length() >= 3).toList();
        record Scored(String name, int score) {
        }
        List<String> similar = byKey.entrySet().stream()
                .map(entry -> new Scored(entry.getValue(), score(longWords, entry.getKey(), exactKeys)))
                .filter(scored -> scored.score() > 0)
                .sorted(Comparator.comparingInt(Scored::score).reversed()
                        .thenComparingInt(scored -> scored.name().length())
                        .thenComparing(Scored::name))
                .limit(MOST_SIMILAR)
                .map(Scored::name)
                .toList();
        if (similar.isEmpty()) {
            return new Found(Match.NONE, List.of(), null);
        }
        return new Found(Match.SIMILAR, similar, sentence(userId, asked, similar));
    }

    /**
     * Quanto un nome somiglia alle parole chieste: due per una parola uguale, uno per una che comincia uguale, e tre
     * quando il nome contiene per intero un nome dell'esercizio chiesto - «Bench press 1RM» chiedendo «panca»: è
     * probabilmente lui, ma con altre parole, e lo dice l'atleta, non il server.
     */
    private static int score(List<String> words, String key, Set<String> meantNames) {
        String[] theirs = key.split(" ");
        String padded = " " + key + " ";
        int score = meantNames.stream().anyMatch(name -> padded.contains(" " + name + " ")) ? 3 : 0;
        for (String word : words) {
            int best = 0;
            for (String their : theirs) {
                if (their.equals(word)) {
                    best = 2;
                    break;
                }
                if (alike(word, their)) {
                    best = 1;
                }
            }
            score += best;
        }
        return score;
    }

    /**
     * Due parole che cominciano allo stesso modo: «pan» e «panca», «panche» e «panca», «trazioni» e «trazione». Le
     * prime quattro lettere, o tre quando la più corta ne ha tre.
     */
    private static boolean alike(String one, String other) {
        int shorter = Math.min(one.length(), other.length());
        if (shorter < 3) {
            return false;
        }
        int common = 0;
        while (common < shorter && one.charAt(common) == other.charAt(common)) {
            common++;
        }
        return common >= Math.min(4, shorter);
    }

    /** «Non ho un esercizio che si chiama "panca"; il più simile è "panca personal"», nella lingua dell'atleta. */
    private String sentence(UUID userId, String asked, List<String> similar) {
        java.util.Locale locale = language.of(userId).toLocale();
        String quoted = similar.stream().map(name -> "«" + name + "»").collect(Collectors.joining(", "));
        String key = similar.size() == 1 ? "coach.exercise.similar.one" : "coach.exercise.similar.many";
        return messages.getMessage(key, new Object[] {asked.strip(), quoted}, locale);
    }

    /** I nomi dell'atleta, al più {@code limit}, per l'ultimo gradino: li legge il modello. */
    public static List<String> namesFor(Collection<String> theirs, int limit) {
        List<String> names = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String name : theirs) {
            if (name != null && !name.isBlank() && seen.add(ExerciseCatalog.normalize(name)) && names.size() < limit) {
                names.add(name);
            }
        }
        return names;
    }
}
