package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every line in the bundles is a line something still says.
 *
 * <p>{@code MessageKeyTest} guards the direction that breaks a page: a template asking for a key
 * nobody wrote renders {@code ??next.eyebrow_it??} to an athlete. This guards the other direction,
 * which breaks nothing and costs steadily: a card is removed, its four lines of copy stay, and the
 * next person to change the wording changes a string that has not been on a screen for months. The
 * sweep that added this test found seventeen of them — the coach card's three suggested questions,
 * the idle-schedule nudge, three menu labels from before the menu was rewritten.
 *
 * <p><b>Keys built at runtime are the hard part</b>, and getting this wrong is how a test like this
 * gets deleted. {@code #{'sport.' + suffix}} names none of its keys in full, so a key counts as used
 * when a prefix of it is a string literal with something joined after it, or a suffix one with
 * something joined before - {@code 'dashboard.readiness.note.' +} covers
 * {@code dashboard.readiness.note.plan.ready}, and {@code + '.what'} covers
 * {@code coach.tone.strict.what}. Still generous: which values the joined part can take is not
 * known here, so a key under a live prefix stays alive whatever its last word is. A false accusation
 * costs somebody an afternoon, a missed one costs a line of dead copy.
 *
 * <p><b>Joined, not merely quoted.</b> Any quoted fragment used to count, and fourteen dead
 * {@code plan.*} keys lived behind one {@code 'plan.'} that is the middle of another key - {@code
 * (againstPlan ? 'plan.' : '')} in the readiness card. It is the absence check that fails open, in
 * its usual form (scan S-139).
 *
 * <p><b>And a prefix joined to a choice of written words is only those words.</b> {@code 'field.' + ${... ?
 * 'waist' : (... ? 'neck' : 'hip')}} on the profile kept every {@code field.*} alive, and two of them,
 * {@code field.bmi} and {@code field.measurements}, had been on no screen for a long time (giro 10, S-265).
 */
class UnusedMessageKeyTest {

    private static final Path BUNDLE = Path.of("src/main/resources/messages.properties");
    private static final Path[] SOURCES = {
        Path.of("src/main/resources/templates"), Path.of("src/main/java")
    };

    @Test
    @DisplayName("no message key is left behind by the feature that used it")
    void everyKeyIsStillSaidSomewhere() throws IOException {
        String sources = readAll();
        Set<String> heads = joined(sources, JOINED_AFTER);
        Set<String> tails = joined(sources, JOINED_BEFORE);
        Set<String> chosen = chosen(sources, heads);
        List<String> orphans = new ArrayList<>();

        for (String line : Files.readAllLines(BUNDLE, StandardCharsets.UTF_8)) {
            int equals = line.indexOf('=');
            if (equals <= 0 || line.startsWith("#") || !line.substring(0, equals).matches("[\\w.]+")) {
                continue;
            }
            String key = line.substring(0, equals);
            if (!chosen.contains(key) && !named(key, sources, heads, tails)) {
                orphans.add(key);
            }
        }

        assertThat(orphans)
                .as("copy for something that is no longer on any screen - delete the lines, in both"
                        + " bundles, with the code that stopped saying them")
                .isEmpty();
    }

    /**
     * Named in full, or reachable as one half of a key the code assembles.
     *
     * <p><b>Per intero vuol dire per intero.</b> Era un {@code contains} nudo, e un {@code contains}
     * nudo dice di si' anche quando la chiave e' solo un PEZZO di un'altra: {@code nav.plan} e'
     * rimasta viva per un commit dopo essere sparita da ogni schermo, perche' la pagina di
     * presentazione nomina {@code landing.nav.plans} e quelle nove lettere ci stanno dentro. E'
     * l'inciampo di casa - una scansione di testo che trova il nome dove non c'e' l'uso - nella sua
     * forma peggiore, quella che sorveglia un'ASSENZA: qui un falso positivo non fa fallire niente,
     * lascia solo la copia morta nel pacchetto.
     *
     * <p>Il rimedio e' un confine: prima e dopo la chiave non ci puo' essere un carattere che di una
     * chiave farebbe parte.
     */
    private static boolean named(String key, String sources, Set<String> heads, Set<String> tails) {
        if (namedInFull(key, sources)) {
            return true;
        }
        String[] parts = key.split("\\.");
        for (int cut = 1; cut < parts.length; cut++) {
            String prefix = String.join(".", java.util.Arrays.copyOfRange(parts, 0, cut)) + ".";
            String suffix = "." + String.join(".", java.util.Arrays.copyOfRange(parts, cut, parts.length));
            if (heads.contains(prefix) || tails.contains(suffix)) {
                return true;
            }
        }
        return false;
    }

    /** La chiave per intero: quello che la circonda non deve poter far parte di una chiave. */
    private static boolean namedInFull(String key, String sources) {
        int from = sources.indexOf(key);
        while (from >= 0) {
            if (!partOfAKey(sources, from - 1)
                    && !partOfAKey(sources, from + key.length())) {
                return true;
            }
            from = sources.indexOf(key, from + 1);
        }
        return false;
    }

    private static boolean partOfAKey(String sources, int at) {
        if (at < 0 || at >= sources.length()) {
            return false;
        }
        char around = sources.charAt(at);
        return Character.isLetterOrDigit(around) || around == '.' || around == '_' || around == '-';
    }

    /** A literal with a {@code +} after it: the head of a key whose end is decided at runtime. */
    private static final Pattern JOINED_AFTER = Pattern.compile("['\"]([\\w.]+)['\"]\\s*\\+");

    /** A literal with a {@code +} before it: the end of a key whose head is decided at runtime. */
    private static final Pattern JOINED_BEFORE = Pattern.compile("\\+\\s*['\"]([\\w.]+)['\"]");

    /** A literal joined to a Thymeleaf choice between written words: {@code 'field.' + ${c ? 'waist' : 'hip'}}. */
    private static final Pattern JOINED_TO_A_CHOICE =
            Pattern.compile("['\"]([\\w.]+)['\"]\\s*\\+\\s*\\$\\{([^}]*\\?[^}]*)\\}");

    /**
     * The keys a prefix joined to a choice can make, and nothing else under it: the prefix leaves {@code heads}
     * when every join of it is a choice.
     */
    private static Set<String> chosen(String sources, Set<String> heads) {
        Set<String> keys = new HashSet<>();
        java.util.Map<String, Integer> choices = new java.util.HashMap<>();
        Matcher choice = JOINED_TO_A_CHOICE.matcher(sources);
        while (choice.find()) {
            choices.merge(choice.group(1), 1, Integer::sum);
            Matcher word = Pattern.compile("[?:]\\s*\\(?\\s*'(\\w+)'").matcher(choice.group(2));
            while (word.find()) {
                keys.add(choice.group(1) + word.group(1));
            }
        }
        choices.forEach((prefix, count) -> {
            Matcher any = Pattern.compile("['\"]" + Pattern.quote(prefix) + "['\"]\\s*\\+").matcher(sources);
            int joins = 0;
            while (any.find()) {
                joins++;
            }
            if (joins == count) {
                heads.remove(prefix);
            }
        });
        return keys;
    }

    /** Every literal the sources join to something, collected once rather than searched per key. */
    private static Set<String> joined(String sources, Pattern shape) {
        Set<String> found = new HashSet<>();
        Matcher literal = shape.matcher(sources);
        while (literal.find()) {
            found.add(literal.group(1));
        }
        return found;
    }

    private static String readAll() throws IOException {
        StringBuilder all = new StringBuilder();
        for (Path root : SOURCES) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) {
                    String name = file.getFileName().toString();
                    if (name.endsWith(".html") || name.endsWith(".java")) {
                        all.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
                    }
                }
            }
        }
        return all.toString();
    }
}
