package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A row of a list opens its own sheet, never the one another row left in the page.
 *
 * <p>The script opens the sheet named by {@code data-sheet-open} when the page holds it, and follows the link when it does
 * not. In «Utenti» every row named the same sheet: the first tap loaded the page with that person's sheet, and from then on
 * every other row opened that one again, with «Salva» and «Elimina l'account» of the wrong person (28/12, Davide:
 * <i>«apre sempre info dello stesso dopo averne aperto uno»</i>). So inside a {@code th:each} the name carries the row.
 */
class EachRowOpensItsOwnSheetTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** A tag, open or closed; a {@code >} inside a quoted value does not end it. */
    private static final Pattern TAG = Pattern.compile("<(/?)([a-zA-Z][\\w:-]*)((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>");
    /** The name written in the markup, the same for every row. */
    private static final Pattern FIXED = Pattern.compile("(?<![\\w:-])data-sheet-open=\"");
    /** One sheet for all the rows on purpose: the script keeps the row tapped, and nothing in the sheet is a row's (29/12). */
    private static final Pattern SHARED = Pattern.compile("data-sheet-open=\"quale-scheda\"");
    private static final List<String> NEVER_CLOSED = List.of("input", "img", "br", "hr", "meta", "link", "source", "path",
            "circle", "rect", "line", "use", "col", "wbr");

    @Test
    @DisplayName("dentro un elenco il nome del foglio porta la riga: uno uguale per tutte riaprirebbe quello di prima")
    void aRowNamesItsOwnSheet() throws IOException {
        List<String> offenders = new ArrayList<>();
        int rows = 0;
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".html")).toList()) {
                String html = Files.readString(file, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
                Deque<String[]> open = new ArrayDeque<>();
                Matcher tag = TAG.matcher(html);
                while (tag.find()) {
                    String name = tag.group(2);
                    String attributes = tag.group(3);
                    if (!tag.group(1).isEmpty()) {
                        close(open, name);
                        continue;
                    }
                    boolean loops = attributes.contains("th:each=");
                    if (attributes.contains("data-sheet-open=")
                            && (loops || open.stream().anyMatch(parent -> !parent[1].isEmpty()))) {
                        rows++;
                        if (FIXED.matcher(attributes).find() && !SHARED.matcher(attributes).find()) {
                            offenders.add(TEMPLATES.relativize(file) + ": <" + name + attributes.replaceAll("\\s+", " ") + ">");
                        }
                    }
                    if (!attributes.endsWith("/") && !NEVER_CLOSED.contains(name)) {
                        open.push(new String[] {name, loops ? "th:each" : ""});
                    }
                }
            }
        }
        assertThat(rows).as("le righe che aprono un foglio: utenti, dolori, infortuni, gare, record, sedute").isGreaterThan(6);
        assertThat(offenders).as("una riga che apre un foglio con lo stesso nome delle altre").isEmpty();
    }

    private static void close(Deque<String[]> open, String name) {
        if (open.stream().noneMatch(parent -> parent[0].equals(name))) {
            return;
        }
        for (Iterator<String[]> each = open.iterator(); each.hasNext(); ) {
            String[] parent = each.next();
            each.remove();
            if (parent[0].equals(name)) {
                return;
            }
        }
    }
}
