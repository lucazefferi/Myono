package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un'eccezione di SpotBugs per una query costruita vale solo se i dati passano come segnaposto (13/11). Luca, alla
 * domanda sulle nove query rimaste dopo il lotto della sicurezza: <i>«Approva le solo se usiamo dei segnaposto non
 * dobbiamo mai scatenare direttamente i dati dell'utente o input»</i>.
 *
 * <p>Quindi in un metodo che ha l'eccezione nessun parametro di testo ({@code String}, {@code CharSequence},
 * {@code Object}, una collezione) compare accanto a un {@code +}: quello che il metodo incolla nella query sono testi
 * del codice, scelti da un {@code boolean} o da un enum, e tutto quello che arriva passa come {@code ?}. È una
 * guardia sul sorgente, e lo dice: la proprietà vera è «nessun valore arrivato è nel testo», e la parte che si può
 * provare qui è che un parametro di testo non ci finisce incollato (src/test/CLAUDE.md). E l'elenco delle eccezioni è
 * scritto due volte, qui e in {@code spotbugs-exclude.xml}, apposta: chi ne aggiunge una deve passare anche da qui.
 */
class TheExceptedQueriesGlueNoTextTest {

    private static final Path EXCLUDE = Path.of("spotbugs-exclude.xml");
    private static final Path REPOSITORIES = Path.of("src/main/java/app/myono/repository");

    /** I metodi con l'eccezione, con la classe: gli stessi di {@code spotbugs-exclude.xml}. */
    private static final Set<String> EXCEPTED = Set.of(
            "AccountResetRepository.takeTheGates",
            "AccountResetRepository.deleteRecordedDataOf",
            "TrainingHistoryRepository.findPage",
            "TrainingHistoryRepository.findSince",
            "PhoneHistoryRepository.averages",
            "PhoneHistoryRepository.points",
            "NutritionHistoryRepository.points",
            "TelemetryQueryRepository.readSeries");

    private static final Pattern MATCH = Pattern.compile(
            "<Bug pattern=\"SQL_INJECTION_SPRING_JDBC\"/>\\s*<Class name=\"app\\.myono\\.repository\\.(\\w+)\"/>"
                    + "\\s*<Method name=\"(\\w+)\"/>");

    /** I tipi di parametro che possono portare un testo arrivato da fuori. */
    private static final Pattern TEXT_PARAMETER = Pattern.compile(
            "(?:String|CharSequence|Object|(?:java\\.util\\.)?(?:Collection|List|Set)<[^>]*>)\\s+(\\w+)\\s*[,)]");

    @Test
    @DisplayName("le eccezioni per le query costruite sono quelle scritte qui, né una di più né una di meno")
    void theListIsTheSameInBothPlaces() throws IOException {
        String filter = Files.readString(EXCLUDE, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        Set<String> written = new LinkedHashSet<>();
        Matcher match = MATCH.matcher(filter);
        while (match.find()) {
            written.add(match.group(1) + "." + match.group(2));
        }
        assertThat(written).as("un'eccezione nuova si scrive anche qui, dopo aver guardato il metodo")
                .containsExactlyInAnyOrderElementsOf(EXCEPTED);
    }

    @Test
    @DisplayName("in un metodo con l'eccezione nessun parametro di testo è incollato nella query")
    void noTextParameterIsGlued() throws IOException {
        List<String> glued = new ArrayList<>();
        for (String excepted : EXCEPTED) {
            String type = excepted.substring(0, excepted.indexOf('.'));
            String method = excepted.substring(excepted.indexOf('.') + 1);
            String source = withoutComments(Files.readString(REPOSITORIES.resolve(type + ".java"),
                    StandardCharsets.UTF_8));
            List<String> bodies = bodiesOf(source, method);
            assertThat(bodies).as("%s esiste", excepted).isNotEmpty();
            for (String body : bodies) {
                for (String parameter : textParameters(body)) {
                    if (Pattern.compile("\\+\\s*" + parameter + "\\b|\\b" + parameter + "\\s*\\+").matcher(
                            body.substring(body.indexOf('{'))).find()) {
                        glued.add(excepted + " incolla " + parameter);
                    }
                }
            }
        }
        assertThat(glued).as("un valore arrivato va nella query come «?», non nel testo").isEmpty();
    }

    @Test
    @DisplayName("la guardia vede un parametro di testo incollato, e lascia passare un segnaposto")
    void theGuardSeesTheGlue() {
        String glued = "public List<Row> findPage(UUID userId, String sport, int limit) {"
                + " return jdbc.query(\"SELECT * FROM x WHERE sport = '\" + sport + \"'\", MAPPER); }";
        String placeholder = "public List<Row> findPage(UUID userId, String sport, int limit) {"
                + " return jdbc.query(SQL, MAPPER, userId, sport, limit); }";
        assertThat(textParameters(glued)).containsExactly("sport");
        assertThat(Pattern.compile("\\+\\s*sport\\b|\\bsport\\s*\\+").matcher(glued).find()).isTrue();
        assertThat(Pattern.compile("\\+\\s*sport\\b|\\bsport\\s*\\+").matcher(placeholder).find()).isFalse();
        assertThat(withoutComments("    /** sport + */\n    String q = \" /* \" + sport + \" */\";"))
                .as("un /* dentro una stringa resta").contains("+ sport +").doesNotContain("/**");
    }

    /** I parametri di testo nella firma del metodo, cioè prima della prima graffa. */
    private static List<String> textParameters(String body) {
        String signature = body.substring(0, body.indexOf('{'));
        List<String> names = new ArrayList<>();
        Matcher parameter = TEXT_PARAMETER.matcher(signature);
        while (parameter.find()) {
            names.add(parameter.group(1));
        }
        return names;
    }

    /** Ogni metodo con quel nome (anche più d'uno, come i due findPage), dalla firma alla graffa che lo chiude. */
    private static List<String> bodiesOf(String source, String method) {
        List<String> bodies = new ArrayList<>();
        Matcher start = Pattern.compile("\\n    (?:public |private |protected |static |final )*[\\w<>.,? \\[\\]]+\\s"
                + method + "\\(").matcher(source);
        while (start.find()) {
            int open = source.indexOf('{', start.end());
            int depth = 0;
            int at = open;
            do {
                char c = source.charAt(at);
                depth += c == '{' ? 1 : c == '}' ? -1 : 0;
                at++;
            } while (depth > 0);
            bodies.add(source.substring(start.start(), at));
        }
        return bodies;
    }

    /**
     * Il sorgente senza i commenti, che spiegano e possono nominare un parametro accanto a un «+». Solo quelli che
     * cominciano la riga: un {@code /*} dentro una stringa non è un commento, e toglierlo nasconderebbe proprio quello
     * che si cerca ({@code " /* " + sport} spariva, e la guardia restava verde: vista il 13/11).
     */
    private static String withoutComments(String source) {
        return source.replaceAll("(?ms)^[ \\t]*/\\*.*?\\*/", "").replaceAll("(?m)^[ \\t]*//.*$", "");
    }
}
