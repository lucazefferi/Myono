package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nessun template porta codice o stile in linea: la Content-Security-Policy li scarterebbe in
 * silenzio.
 *
 * <p>La policy e' {@code script-src 'self'; style-src 'self'}. Un {@code style="..."}, un
 * {@code onclick}, uno {@code <script>} scritto dentro alla pagina o un {@code hx-on} <b>non
 * falliscono</b>: il browser li ignora, scrive una riga nella console e la pagina resta com'e'. E'
 * successo con le conferme prima di ogni cancellazione, sparite tutte insieme per un {@code onclick}.
 *
 * <p>Nata con il foglio «Fissa una gara o un evento» (pagina C di {@code /programma}): il foglio a
 * passi e' fatto di campi che lo script nasconde e mostra, e la tentazione di un
 * {@code style="display:none"} o di un {@code th:style} per il passo iniziale e' esattamente quella
 * che questa guardia chiude. Le regole di casa sono {@code hidden}, una classe, o un attributo che
 * lo script legge.
 *
 * <p>Solo i file {@code *.html} sotto {@code templates}, e senza i commenti: i commenti di questo
 * progetto spiegano proprio perche' {@code onclick} qui non si scrive, e una guardia su
 * un'assenza che legge anche la spiegazione fallisce sulla spiegazione.
 */
class NoTemplateCarriesInlineCodeTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /**
     * Un attributo {@code style}, anche scritto da Thymeleaf ({@code th:style},
     * {@code th:styleappend}, che rende {@code style="..."}) o dentro a un {@code th:attr}.
     */
    private static final Pattern STYLE = Pattern.compile(
            "(?<![\\w-])(?:th:|data-th-)?style(?:append)?\\s*=|th:attr\\s*=\\s*\"[^\"]*(?<![\\w-])style\\s*=");

    /**
     * Un elemento {@code <style>}: e' stile in linea quanto un attributo, e {@code style-src 'self'} lo
     * scarta allo stesso modo. Il pattern dell'attributo non lo vedeva, e la guardia falliva aperta.
     */
    private static final Pattern STYLE_TAG = Pattern.compile("<style\\b", Pattern.CASE_INSENSITIVE);

    /** Un gestore in linea: {@code onclick=}, {@code th:onclick=}, {@code hx-on:...}, {@code hx-on=}. */
    private static final Pattern HANDLER = Pattern.compile(
            "(?<![\\w-])(?:th:|data-th-)?on[a-z]+\\s*=|(?<![\\w-])(?:data-)?hx-on(?:[:\\-][\\w:.-]+)?\\s*=");

    /** Uno {@code <script>} senza {@code src}: il codice sta dentro alla pagina. */
    private static final Pattern SCRIPT_TAG = Pattern.compile("<script\\b([^>]*)>", Pattern.CASE_INSENSITIVE);

    /** Un collegamento che e' codice. */
    private static final Pattern JAVASCRIPT_URL = Pattern.compile("javascript:", Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("nessun template ha stile, gestori o script in linea")
    void noTemplateCarriesInlineCode() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(one -> one.toString().endsWith(".html")).toList()) {
                String markup = withoutComments(Files.readString(file, StandardCharsets.UTF_8));
                for (String offence : offences(markup)) {
                    found.add(TEMPLATES.relativize(file) + ": " + offence);
                }
            }
        }
        assertThat(found)
                .as("la CSP li scarta senza dire niente: si usa hidden, una classe, o un attributo"
                        + " che app.js legge")
                .isEmpty();
    }

    /**
     * La guardia vede ogni grafia che promette di vedere, e lascia passare quello che non e' codice.
     * Una guardia su un'assenza che non vede la forma che si scrive davvero fallisce aperta: niente
     * diventa rosso, ed e' gia' successo con {@code UnescapedOutputTest}.
     */
    @Test
    @DisplayName("la guardia vede ogni grafia, e lascia passare i nomi che le somigliano")
    void theGuardSeesEverySpelling() {
        for (String bad : List.of(
                "<div style=\"color:red\">",
                "<div th:style=\"'color:red'\">",
                "<div data-th-style=\"'x'\">",
                "<div th:attr=\"data-x=${a}, style='color:red'\">",
                "<div th:styleappend=\"'display:none'\">",
                "<div data-th-styleappend=\"'x'\">",
                "<style>.event-step{display:none}</style>",
                "<STYLE media=\"all\">p{}</STYLE>",
                "<button onclick=\"go()\">",
                "<button th:onclick=\"'go()'\">",
                "<body onload=\"x()\">",
                "<form hx-on:submit=\"x()\">",
                "<form hx-on::after-request=\"x()\">",
                "<form hx-on=\"htmx:load: x()\">",
                "<script>alert(1)</script>",
                "<script type=\"module\">x()</script>",
                "<a href=\"javascript:void(0)\">")) {
            assertThat(offences(bad)).as(bad).isNotEmpty();
        }
        for (String fine : List.of(
                "<script th:src=\"@{/js/app.js}\" defer></script>",
                "<script src=\"/vendor/htmx.min.js\"></script>",
                "<div data-sheet-open=\"event-sheet\" class=\"stylesheet-note\">",
                "<link rel=\"stylesheet\" th:href=\"@{/css/app.css}\">",
                "<button data-confirm-no=\"No\" class=\"btn\">",
                "<input name=\"onboarding\" th:attr=\"data-step-label=#{x}\">",
                "<p class=\"session-note\">",
                "<span th:text=\"#{event.kind.surgery}\">",
                "<div class=\"styled\" data-styleguide=\"x\">")) {
            assertThat(offences(fine)).as(fine).isEmpty();
        }
        assertThat(withoutComments("<!-- style=\"x\" --><!--/* onclick= */--><p>"))
                .as("i commenti si tolgono, tutti e due i tipi")
                .isEqualTo("<p>");
    }

    private static List<String> offences(String markup) {
        List<String> found = new ArrayList<>();
        add(found, STYLE.matcher(markup), "stile in linea");
        add(found, STYLE_TAG.matcher(markup), "elemento style");
        add(found, HANDLER.matcher(markup), "gestore in linea");
        add(found, JAVASCRIPT_URL.matcher(markup), "javascript:");
        Matcher script = SCRIPT_TAG.matcher(markup);
        while (script.find()) {
            if (!script.group(1).matches("(?s).*(?<![\\w-])(?:th:)?src\\s*=.*")) {
                found.add("script senza src: " + script.group());
            }
        }
        return found;
    }

    private static void add(List<String> found, Matcher matcher, String what) {
        while (matcher.find()) {
            found.add(what + ": " + matcher.group());
        }
    }

    /** Toglie {@code <!-- -->} e {@code <!--/* * /-->}: tutti e due cominciano con {@code <!--}. */
    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }
}
