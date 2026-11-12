package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.TextLimits;

/**
 * Ogni campo di testo ha un limite, e il limite della pagina e' quello del server.
 *
 * <p>Chiesto cosi': <i>«metti dei limiti a tutte le input di testo»</i> e <i>«tutti i controlli devono
 * essere speculari sia be che fe»</i>. Prima i numeri erano scritti due volte, uno nel template e uno
 * nel servizio: coincidevano per diligenza, e in tre punti il servizio non ne aveva nessuno, cosi'
 * una richiesta scritta a mano arrivava a una colonna troppo corta e faceva un 500.
 *
 * <p>Sono fatti sul sorgente, e una lettura del sorgente e' il modo giusto di guardarli: che il
 * template legga una costante di {@link TextLimits} e non un numero, e che ogni costante sia usata
 * dal codice del server. Che il server poi tagli o rifiuti davvero lo provano, a runtime,
 * {@code TheServerStopsWhereThePageStopsTest} per i punti che non lo facevano.
 */
class EveryTextFieldIsBoundOnBothSidesTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");
    private static final Path MAIN = Path.of("src/main/java");
    /**
     * I limiti di un campo che non parte mai verso il server, con il perche'. Il nome
     * dell'allenamento sulla cartolina (Luca, 01/10) si disegna sulla tela e resta sul telefono come
     * la foto: non ha un {@code name} e non sta in un modulo, quindi non c'e' un lato server che lo
     * possa applicare. I km del tapis roulant nel riepilogo della corsa dal vivo (lotto 1b, 10/10): il
     * testo resta sul telefono, e al server parte un numero che controlla da se'. La prova qui sotto
     * controlla che restino cosi'.
     */
    private static final Map<String, String> NEVER_SENT = Map.of(
            "STORY_NAME", "fragments/story.html",
            "TYPED_KM", "training/live-run.html");

    /** I tipi di input in cui si scrive testo. Numeri, date e caselle hanno i loro controlli. */
    private static final Pattern TEXT_FIELD = Pattern.compile(
            "<(input|textarea)\\b([^>]*)>", Pattern.DOTALL);
    private static final Pattern TYPE = Pattern.compile("\\btype=\"([^\"]+)\"");
    private static final List<String> TEXT_TYPES =
            List.of("text", "email", "search", "url", "password", "tel");
    private static final Pattern FROM_TEXT_LIMITS = Pattern.compile(
            "th:maxlength=\"\\$\\{T\\(app\\.myono\\.dto\\.TextLimits\\)\\.([A-Z_]+)\\}\"");

    @Test
    @DisplayName("ogni campo di testo prende il suo limite da TextLimits, mai da un numero scritto a mano")
    void everyFieldReadsTheSharedLimit() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path template : templates()) {
            String html = withoutComments(Files.readString(template, StandardCharsets.UTF_8));
            Matcher field = TEXT_FIELD.matcher(html);
            while (field.find()) {
                String attrs = field.group(2);
                if (!isText(field.group(1), attrs)) {
                    continue;
                }
                boolean shared = FROM_TEXT_LIMITS.matcher(attrs).find()
                        // Il foglio del check-up riceve il limite dal chiamante, che lo legge da
                        // TextLimits: vedi il controllo sui chiamanti qui sotto.
                        || attrs.contains("th:maxlength=\"${max}\"");
                if (!shared || attrs.matches("(?s).*(?<![:\\w])maxlength=\"\\d+\".*")) {
                    offenders.add(TEMPLATES.relativize(template) + " riga "
                            + (html.substring(0, field.start()).split("\n", -1).length) + ": "
                            + attrs.strip().replaceAll("\\s+", " "));
                }
            }
        }
        assertThat(offenders).as("campi di testo senza un limite condiviso con il server").isEmpty();
    }

    @Test
    @DisplayName("le considerazioni dell'atleta ricevono il loro limite da TextLimits")
    void theYourTakeCallersPassTheSharedLimit() throws IOException {
        for (Path template : templates()) {
            String html = withoutComments(Files.readString(template, StandardCharsets.UTF_8));
            int at = html.indexOf("your-take :: take(");
            while (at >= 0) {
                // Fino alla fine dell'attributo th:replace, ")}\"": un ")}" da solo compare gia'
                // dentro agli argomenti, in ${result.note()}.
                String call = html.substring(at, html.indexOf(")}\"", at) + 2);
                // Il tetto arriva come ${takeMost}, messo da un th:with subito prima: negli argomenti
                // di un frammento Thymeleaf 3.1 non permette T(...).
                String before = html.substring(Math.max(0, at - 400), at);
                assertThat(call).as(TEMPLATES.relativize(template) + ": " + call.replaceAll("\\s+", " "))
                        .contains("${takeMost}");
                assertThat(before).as(TEMPLATES.relativize(template) + ": il th:with prima della chiamata")
                        .containsPattern("th:with=\"takeMost=\\$\\{T\\(app\\.myono\\.dto\\.TextLimits\\)\\.[A-Z_]+\\}\"");
                at = html.indexOf("your-take :: take(", at + 1);
            }
        }
    }

    @Test
    @DisplayName("ogni limite e' usato sia da una pagina sia dal codice del server")
    void everyLimitIsEnforcedOnBothSides() throws IOException {
        StringBuilder pages = new StringBuilder();
        for (Path template : templates()) {
            pages.append(withoutComments(Files.readString(template, StandardCharsets.UTF_8)));
        }
        StringBuilder server = new StringBuilder();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path java : files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> !f.endsWith("TextLimits.java")).toList()) {
                server.append(withoutJavaComments(Files.readString(java, StandardCharsets.UTF_8)));
            }
        }
        for (Field limit : TextLimits.class.getDeclaredFields()) {
            if (!Modifier.isStatic(limit.getModifiers()) || limit.getType() != int.class) {
                continue;
            }
            // Nella pagina si legge con T(app.myono.dto.TextLimits).NOME, nel Java con TextLimits.NOME.
            Pattern onPage = Pattern.compile("\\bTextLimits\\)\\." + limit.getName() + "\\b");
            Pattern named = Pattern.compile("\\bTextLimits\\." + limit.getName() + "\\b");
            assertThat(onPage.matcher(pages).find())
                    .as("TextLimits." + limit.getName() + " non lo legge nessuna pagina").isTrue();
            if (NEVER_SENT.containsKey(limit.getName())) {
                continue;
            }
            assertThat(named.matcher(server).find())
                    .as("TextLimits." + limit.getName() + " non lo applica nessun codice del server")
                    .isTrue();
        }
    }

    @Test
    @DisplayName("un campo che resta sul telefono non ha un nome e non sta in un modulo")
    void aFieldThatStaysOnThePhoneIsNeverSent() throws IOException {
        for (Map.Entry<String, String> limit : NEVER_SENT.entrySet()) {
            String html = withoutComments(Files.readString(TEMPLATES.resolve(limit.getValue()),
                    StandardCharsets.UTF_8));
            Matcher field = Pattern.compile("<input[^>]*TextLimits\\)\\." + limit.getKey() + "\\b[^>]*>")
                    .matcher(html);
            assertThat(field.find()).as(limit.getKey() + " si legge in " + limit.getValue()).isTrue();
            assertThat(field.group()).as("senza name non parte con nessun modulo")
                    .doesNotContainPattern("(?<![-\\w])name=");
            String before = html.substring(0, field.start());
            assertThat(before.lastIndexOf("<form") < 0 || before.lastIndexOf("</form>") > before.lastIndexOf("<form"))
                    .as(limit.getKey() + " non sta dentro a un modulo, in " + limit.getValue()).isTrue();
        }
    }

    private static boolean isText(String tag, String attrs) {
        if (tag.equals("textarea")) {
            return true;
        }
        Matcher type = TYPE.matcher(attrs);
        return !type.find() || TEXT_TYPES.contains(type.group(1));
    }

    private static List<Path> templates() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            return files.filter(f -> f.toString().endsWith(".html")).sorted().toList();
        }
    }

    private static String withoutComments(String html) {
        return html.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String withoutJavaComments(String java) {
        return java.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }
}
