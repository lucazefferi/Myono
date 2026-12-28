package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Chi include un frammento gli passa tutti i suoi argomenti.
 *
 * <p>Il 28/12 {@code muscle-map :: mini(map)} è diventato {@code mini(map, themed)} su un ramo, e su un altro «Nuovo piano» l'ha
 * chiamato con uno solo: due rami verdi, nessun conflitto, e in produzione la pagina cadeva a chi aveva schede di palestra.
 * Thymeleaf lo dice solo rendendo la pagina, e la prova della pagina non aveva la sagoma. Qui si guardano i due lati di ogni
 * inclusione.
 */
class EveryFragmentGetsItsArgumentsTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    private static final Pattern DECLARED = Pattern.compile("th:fragment=\"\\s*([\\w-]+)\\s*(?:\\(([^)]*)\\))?\\s*\"");

    /** {@code ~{fragments/x :: name(} or {@code ~{:: name}}; a selector ({@code ::.class}) has no arguments to count. */
    private static final Pattern CALLED = Pattern.compile("~\\{\\s*([\\w/-]*)\\s*::\\s*([\\w-]+)\\s*([(}])");

    @Test
    @DisplayName("ogni inclusione dà al frammento quanti argomenti dichiara")
    void everyCallMatchesItsDeclaration() throws IOException {
        Map<String, String> pages = new HashMap<>();
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(one -> one.toString().endsWith(".html")).toList()) {
                pages.put(TEMPLATES.relativize(file).toString().replace('\\', '/').replace(".html", ""),
                        Files.readString(file, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", ""));
            }
        }
        Map<String, Integer> declared = new HashMap<>();
        pages.forEach((page, markup) -> DECLARED.matcher(markup).results().forEach(found ->
                declared.put(page + " :: " + found.group(1), count(found.group(2) == null ? "" : found.group(2)))));

        List<String> wrong = new ArrayList<>();
        int calls = 0;
        for (Map.Entry<String, String> page : pages.entrySet()) {
            for (Call call : calls(page.getValue())) {
                String owner = call.page().isEmpty() ? page.getKey() : call.page();
                String target = owner + " :: " + call.name();
                Integer wants = declared.get(target);
                calls++;
                if (wants == null && call.given() == 0 && pages.getOrDefault(owner, "").contains("<" + call.name())) {
                    continue; // A tag, not a fragment: the layout takes the page's own <title> and <main>.
                }
                if (wants == null || wants != call.given()) {
                    wrong.add(page.getKey() + ": " + target + " ne vuole " + wants + ", ne riceve " + call.given());
                }
            }
        }
        assertThat(calls).as("le inclusioni si vedono").isGreaterThan(500);
        assertThat(wrong).as("con un argomento in meno la pagina si tronca, e solo chi ha quel pezzo la vede cadere").isEmpty();
    }

    @Test
    @DisplayName("la guardia conta gli argomenti e non le virgole che ci stanno dentro")
    void theGuardCountsArguments() {
        assertThat(calls("<a th:replace=\"~{fragments/x :: one(${map})}\">").getFirst().given()).isEqualTo(1);
        assertThat(calls("<a th:replace=\"~{x :: two(${f(a, b)}, #{k(${c}, 'd, e')})}\">").getFirst().given()).isEqualTo(2);
        assertThat(calls("<a th:replace=\"~{x :: shell(~{::.head}, ~{::.body})}\">").getFirst().given()).isEqualTo(2);
        assertThat(calls("<a th:replace=\"~{x :: none}\">").getFirst().given()).isZero();
        assertThat(calls("<a th:replace=\"~{x :: none()}\">").getFirst().given()).isZero();
        assertThat(count("map, themed")).isEqualTo(2);
    }

    private record Call(String page, String name, int given) {
    }

    private static List<Call> calls(String markup) {
        List<Call> found = new ArrayList<>();
        Matcher call = CALLED.matcher(markup);
        while (call.find()) {
            String arguments = call.group(3).equals("(") ? inside(markup, call.end()) : "";
            found.add(new Call(call.group(1), call.group(2), count(arguments)));
        }
        return found;
    }

    /** What is between an open parenthesis and its own closing one. */
    private static String inside(String markup, int from) {
        int depth = 1;
        boolean quoted = false;
        for (int at = from; at < markup.length(); at++) {
            char c = markup.charAt(at);
            if (c == '\'') {
                quoted = !quoted;
            } else if (!quoted && c == '(') {
                depth++;
            } else if (!quoted && c == ')' && --depth == 0) {
                return markup.substring(from, at);
            }
        }
        throw new AssertionError("una parentesi che non si chiude: " + markup.substring(from, Math.min(markup.length(), from + 80)));
    }

    /** How many there are, split at the commas that are in no bracket and in no quote. */
    private static int count(String arguments) {
        if (arguments.isBlank()) {
            return 0;
        }
        int depth = 0;
        int commas = 0;
        boolean quoted = false;
        for (char c : arguments.toCharArray()) {
            if (c == '\'') {
                quoted = !quoted;
            } else if (!quoted) {
                depth += "([{".indexOf(c) >= 0 ? 1 : ")]}".indexOf(c) >= 0 ? -1 : 0;
                commas += c == ',' && depth == 0 ? 1 : 0;
            }
        }
        return commas + 1;
    }
}
