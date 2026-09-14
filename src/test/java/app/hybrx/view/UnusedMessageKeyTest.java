package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
 * when any prefix or suffix of it appears as a string literal anywhere in the sources —
 * {@code 'dashboard.readiness.note.'} covers {@code dashboard.readiness.note.plan.ready}, and
 * {@code '.what'} covers {@code coach.tone.strict.what}. Deliberately generous: a false accusation
 * here costs somebody an afternoon, a missed one costs a line of dead copy.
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
        List<String> orphans = new ArrayList<>();

        for (String line : Files.readAllLines(BUNDLE, StandardCharsets.UTF_8)) {
            int equals = line.indexOf('=');
            if (equals <= 0 || line.startsWith("#") || !line.substring(0, equals).matches("[\\w.]+")) {
                continue;
            }
            String key = line.substring(0, equals);
            if (!named(key, sources)) {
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
    private static boolean named(String key, String sources) {
        if (namedInFull(key, sources)) {
            return true;
        }
        String[] parts = key.split("\\.");
        for (int cut = 1; cut < parts.length; cut++) {
            String prefix = String.join(".", java.util.Arrays.copyOfRange(parts, 0, cut)) + ".";
            String suffix = "." + String.join(".", java.util.Arrays.copyOfRange(parts, cut, parts.length));
            if (quoted(sources, prefix) || quoted(sources, suffix)) {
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

    private static boolean quoted(String sources, String fragment) {
        return sources.contains("'" + fragment + "'") || sources.contains("\"" + fragment + "\"");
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
