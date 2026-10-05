package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un campo si vede che è un campo, e si vede sempre.
 *
 * <p>Il nome della scheda, il nome di un esercizio e la sua nota sono passati per un giro in cui il
 * bordo compariva solo <b>al passaggio del puntatore</b>: l'idea era che un campo che sembra un
 * campo, in cima a una pagina che si apre per leggere, la faccia sembrare un modulo. Su un telefono
 * però non si passa sopra a niente — non esiste un puntatore che passa — quindi il bordo non
 * compariva mai e i tre campi sembravano un titolo e due paragrafi. <i>"Sia il titolo che le note si
 * deve capire che è un input, devono avere lo stesso stile delle input dove metti kg rip
 * recupero"</i>, e poi <i>"stessa cosa per il titolo della scheda"</i>.
 *
 * <p><b>Dal 05/10 la scheda si modifica dove si legge</b> (il mock approvato da Luca): i numeri stanno
 * in scatole sempre disegnate, la nota è un campo con il suo bordo, e il nome e il titolo si leggono
 * come titoli - a dire che si toccano sono la matita accanto al nome, sempre visibile, e la riga
 * «Tocca un nome o un numero per cambiarlo» in cima alla carta. La prova segue quel disegno, e chiede
 * alla cascata (non a una regola) che niente di tutto questo aspetti un puntatore.
 */
class AFieldLooksLikeAFieldTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** La carta di un esercizio, com'è nella pagina della scheda. */
    private static List<Cascade.El> inTheCard(String... rest) {
        String[] chain = new String[7 + rest.length];
        String[] head = {"html", "body", "main.app-shell", "div#plan-builder", "div#plan-read.card.plan-read",
                "ol.plan-read-list", "li.plan-read-item"};
        System.arraycopy(head, 0, chain, 0, head.length);
        System.arraycopy(rest, 0, chain, head.length, rest.length);
        return Cascade.chain(chain);
    }

    /** I campi che si vedono come campi, con la loro catena. */
    private static final Map<String, List<Cascade.El>> FIELDS = Map.of(
            "la scatola di un numero", inTheCard("form.plan-line", "div.plan-read-grid", "label.plan-box"),
            "la nota", inTheCard("form.plan-line", "details.plan-read-how", "textarea.plan-line-notes"));

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8);
    }

    private static String rule(String css, String selector) {
        int start = css.indexOf("\n" + selector + " {");
        assertThat(start).as(selector + " esiste come regola sua").isGreaterThan(0);
        return css.substring(start, css.indexOf('}', start));
    }

    @Test
    @DisplayName("le scatole dei numeri e la nota hanno un bordo e un fondo, senza un dito sopra")
    void theyAreDrawnWithoutAPointer() throws IOException {
        Cascade sheet = Cascade.app();
        for (Map.Entry<String, List<Cascade.El>> field : FIELDS.entrySet()) {
            Cascade.Winner border = sheet.winner(field.getValue(), "border", Cascade.Context.PHONE);
            assertThat(border).as(field.getKey() + " ha un bordo").isNotNull();
            assertThat(border.value()).as("%s: vince «%s»", field.getKey(), border.selector())
                    .startsWith("1px solid").as("un bordo trasparente e' un bordo che non c'e'")
                    .doesNotMatch("1px solid\\s+transparent\\s*");
            Cascade.Winner fondo = sheet.winner(field.getValue(), "background", Cascade.Context.PHONE);
            assertThat(fondo).as(field.getKey() + " ha un fondo").isNotNull();
            assertThat(fondo.value()).as("%s: vince «%s»", field.getKey(), fondo.selector())
                    .isNotIn("none", "transparent");
        }
    }

    /**
     * Il nome si legge come un titolo, e la matita dice che si tocca: sempre, non al passaggio del puntatore.
     * Sparisce solo mentre ci si scrive, quando il campo acceso lo dice da sé.
     */
    @Test
    @DisplayName("la matita accanto al nome si vede sempre")
    void thePenIsAlwaysThere() throws IOException {
        List<Cascade.El> pen = inTheCard("form.plan-line", "div.plan-read-top", "div.plan-line-name",
                "label.plan-line-name-field", "span.plan-line-pen");
        Cascade sheet = Cascade.app();
        Cascade.Winner display = sheet.winner(pen, "display", Cascade.Context.PHONE);
        assertThat(display).isNotNull();
        assertThat(display.value()).as("vince «%s»", display.selector()).isNotEqualTo("none");
        Cascade.Winner opacity = sheet.winner(pen, "opacity", Cascade.Context.PHONE);
        if (opacity != null) {
            assertThat(Double.parseDouble(opacity.value())).as("vince «%s»", opacity.selector()).isGreaterThan(0.5);
        }
    }

    /**
     * Il bordo dietro a {@code :hover} è il difetto da cui si torna: su un telefono non c'è nessun
     * puntatore che passi, quindi quella regola non si accende mai e il campo resta invisibile.
     */
    @Test
    @DisplayName("nessun campo della scheda nasconde il bordo dietro al passaggio del puntatore")
    void noneOfThemHidesBehindHover() throws IOException {
        String css = css();

        for (String field : List.of(".plan-box", ".plan-line-notes", ".plan-line-name-input", ".plan-title-input",
                ".plan-line-pen")) {
            assertThat(css)
                    .as(field + " non ha una regola :hover che scopre il bordo")
                    .doesNotContainPattern("\\" + field + "(?![\\w-])[^{,]*:hover");
        }
    }

    /**
     * Le micro-etichette sono maiuscole per regola, non per eredità.
     *
     * <p>Sono {@code <span>}, e finora uscivano maiuscole soltanto perché stavano dentro a una
     * {@code <label>}, che il maiuscolo ce l'ha dalla regola globale. La prima messa fuori da una —
     * quella dell'esercizio, che divide la riga con la crocetta e quindi non può avvolgere il campo
     * — è uscita in minuscolo accanto a «NOTE».
     */
    @Test
    @DisplayName("l'etichetta di un campo e' maiuscola per conto suo, anche fuori da una <label>")
    void theLabelIsUppercaseOnItsOwn() throws IOException {
        assertThat(rule(css(), ".plan-field-label"))
                .contains("text-transform: uppercase")
                // Con un blocco suo: stava in un elenco di selettori con un vicino, e togliendo il vicino
                // e' rimasta appesa alla regola dopo, che se l'e' presa (la prova era in
                // PlanExerciseFoldStyleTest, andata con la piega dell'esercizio il 05/10).
                .contains("font-family: var(--cond)");
    }

    @Test
    @DisplayName("e tutti si accendono in accento mentre ci si scrive")
    void theyLightUpWhileTyping() throws IOException {
        String css = css();

        assertThat(rule(css, ".plan-box:focus-within"))
                .as("la scatola, che ha il campo dentro").contains("border-color: var(--accent-text)");
        assertThat(css).as("il nome e il titolo, che senza fuoco si leggono come titoli")
                .contains(".plan-title-input:focus,\n.plan-line-name-input:focus {");
        assertThat(rule(css, ".plan-line-name-input:focus")).contains("border-color: var(--accent-text)")
                .contains("outline: none");
        assertThat(css).as("la nota, con la regola di ogni campo di testo")
                .contains("input:focus, textarea:focus, select:focus { border-color: var(--accent-line); }");
    }
}
