package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Every message key a template asks for exists, in both languages.
 *
 * <p>Thymeleaf's answer to a key it cannot find is to print the key: an athlete on the goals screen was
 * shown <b>??field.targetWeight_it??</b> where the label for the target weight belongs, because the
 * template asked for {@code field.targetWeight} and the bundles call it {@code goals.targetWeight}. It
 * had been on screen since the screen shipped. The macro editor on the nutrition card had the same
 * defect for its calorie label, found by this test the first time it ran.
 *
 * <p>Nothing catches this at build time — a missing key is not a compile error and not a 500 — and
 * nothing catches it in review either, because the wrong key looks exactly like the right one. What
 * catches it is reading every template, collecting the keys, and looking them up.
 *
 * <p><b>Only the literal keys.</b> A key built at render time — {@code #{'sport.' + ${row.suffix}}} —
 * cannot be checked without knowing the value, and those are already covered where it matters: the enum
 * tests walk every value of {@code SportType}, {@code AthleteGoal}, {@code Accent} and the rest and fail
 * the build if either bundle is missing a label. Between them, the two kinds of key are all of them.
 */
class MessageKeyTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /**
     * Il markup senza commenti.
     *
     * <p>È la trappola scritta in {@code CLAUDE.md} — <i>"un'analisi testuale ingenua inciampa nei
     * commenti"</i> — e questa è la quarta volta che morde in questo progetto, stavolta qui. Un
     * commento Thymeleaf che spiega <i>perché</i> un {@code #{...}} annidato dentro un altro non è
     * un'espressione valida contiene, inevitabilmente, due {@code #{...}}. Questo test li leggeva
     * come chiavi, ne estraeva {@code "..."} e falliva su una pagina perfettamente corretta.
     *
     * <p>Tutte e due le forme: {@code <!--/* ... *&#47;-->} è il commento di Thymeleaf, che sparisce
     * dall'output, e {@code <!-- -->} quello ordinario, che ci resta. Nessuna delle due può contenere
     * una chiave da risolvere.
     */
    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", " ");
    }

    /**
     * A {@code #{...}} with no {@code ${...}} inside it and no concatenation: a literal key.
     *
     * <p>Arguments are stripped afterwards rather than excluded here, because {@code #{a.b(${x})}} is a
     * literal key with a parameter and is worth checking — it is the same lookup.
     */
    private static final Pattern MESSAGE = Pattern.compile("#\\{([^{}$]*?)}");

    private static final Pattern LITERAL_KEY = Pattern.compile("[A-Za-z0-9._-]+");

    @Test
    @DisplayName("no template asks for a message key that is missing from either bundle")
    void everyKeyResolves() throws IOException {
        Properties english = bundle("/messages.properties");
        Properties italian = bundle("/messages_it.properties");

        List<String> missing = new ArrayList<>();
        try (Stream<Path> templates = Files.walk(TEMPLATES)) {
            for (Path template : templates.filter(path -> path.toString().endsWith(".html")).toList()) {
                String markup = withoutComments(
                        Files.readString(template, StandardCharsets.UTF_8));
                Matcher found = MESSAGE.matcher(markup);
                while (found.find()) {
                    String key = keyOf(found.group(1));
                    if (key == null) {
                        continue;
                    }
                    if (!english.containsKey(key)) {
                        missing.add(key + " (English) in " + TEMPLATES.relativize(template));
                    }
                    if (!italian.containsKey(key)) {
                        missing.add(key + " (Italian) in " + TEMPLATES.relativize(template));
                    }
                }
            }
        }

        assertThat(missing)
                .as("Thymeleaf prints the key itself when it cannot resolve one, so each of these is"
                        + " ??key_it?? on somebody's screen")
                .isEmpty();
    }

    /** The key inside a {@code #{...}}, or null when it is built at render time rather than written. */
    private static String keyOf(String expression) {
        String key = expression.strip();
        int arguments = key.indexOf('(');
        if (arguments > 0) {
            key = key.substring(0, arguments).strip();
        }
        return LITERAL_KEY.matcher(key).matches() ? key : null;
    }

    private static Properties bundle(String resource) throws IOException {
        Properties properties = new Properties();
        try (InputStream stream = MessageKeyTest.class.getResourceAsStream(resource)) {
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
