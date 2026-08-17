package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * An apostrophe in a message with a placeholder in it, which is a trap Italian walks straight into.
 *
 * <p>Spring runs a message through {@code MessageFormat} as soon as it is given arguments, and
 * {@code MessageFormat} reads a single quote as the start of a literal section. So
 * {@code "durante l'allenamento ... in \"{0}\""} renders as <i>durante lallenamento … in "{0}"</i> —
 * the apostrophe vanishes and the placeholder is printed rather than substituted.
 *
 * <p>It was caught in a browser, not here: a card asking which exercises to keep in a schedule said
 * <i>restare in "{0}"</i> where the schedule's name belonged. Nothing fails at build time, nothing
 * fails at render time, and the English bundle is unaffected — English rarely needs an apostrophe
 * mid-sentence, so the fault only ever shows in the language most of the users read.
 *
 * <p>The fix is to double it: {@code l''allenamento}. This is the guard that says so.
 */
class MessageFormatQuotingTest {

    private static final List<Path> BUNDLES = List.of(
            Path.of("src/main/resources/messages.properties"),
            Path.of("src/main/resources/messages_it.properties"));

    @Test
    @DisplayName("a message with a placeholder doubles every apostrophe it contains")
    void placeholdersSurviveApostrophes() throws IOException {
        List<String> offenders = new ArrayList<>();

        for (Path bundle : BUNDLES) {
            // Line by line, because a .properties file is what a translator edits and a line is what
            // they see. Continuations are joined first, since a message may wrap.
            String joined = Files.readString(bundle, StandardCharsets.UTF_8).replace("\\\n", "");
            for (String line : joined.split("\n")) {
                if (line.isBlank() || line.startsWith("#") || !line.contains("=")) {
                    continue;
                }
                String key = line.substring(0, line.indexOf('='));
                String value = line.substring(line.indexOf('=') + 1);
                // Only a message that takes arguments goes through MessageFormat. One without them is
                // returned as written, apostrophes and all, which is why most of the bundle is fine.
                if (!value.contains("{")) {
                    continue;
                }
                if (singleQuoted(value)) {
                    offenders.add(bundle.getFileName() + ": " + key);
                }
            }
        }

        assertThat(offenders)
                .as("MessageFormat reads ' as quoting, so the placeholder after it is printed "
                        + "literally and the apostrophe disappears. Double it: l''allenamento.")
                .isEmpty();
    }

    /** Whether the value holds an apostrophe that is not doubled. */
    private static boolean singleQuoted(String value) {
        for (int at = 0; at < value.length(); at++) {
            if (value.charAt(at) != '\'') {
                continue;
            }
            boolean doubled = at + 1 < value.length() && value.charAt(at + 1) == '\'';
            if (!doubled) {
                return true;
            }
            at++;   // step over the pair
        }
        return false;
    }
}
