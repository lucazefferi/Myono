package app.myono.view;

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
 * nelle scatole del tracker, sempre disegnate (la sera stessa la carta ha preso il disegno di quella
 * dell'allenamento), la nota è un campo con il suo bordo, e il nome e il titolo si leggono
 * come titoli - a dire come si cambiano è la riga «Premi «Modifica» per cambiare nomi, serie e carichi» (11/12) in cima
 * alla carta (la matita accanto a ogni nome è stata tolta la sera stessa). La prova segue quel disegno, e chiede
 * alla cascata (non a una regola) che niente di tutto questo aspetti un puntatore.
 */
class AFieldLooksLikeAFieldTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** La carta di un esercizio, com'è nella pagina della scheda. */
    private static List<Cascade.El> inTheCard(String... rest) {
        String[] chain = new String[7 + rest.length];
        String[] head = {"html", "body", "main.app-shell", "div#plan-builder", "section#plan-read.plan-read",
                "ol.plan-read-list", "li.card.plan-read-item"};
        System.arraycopy(head, 0, chain, 0, head.length);
        System.arraycopy(rest, 0, chain, head.length, rest.length);
        return Cascade.chain(chain);
    }

    /** I campi che si vedono come campi, con la loro catena. */
    private static final Map<String, List<Cascade.El>> FIELDS = Map.of(
            "la scatola di un numero", inTheCard("form.plan-line", "div.session-grid.session-grid-kg",
                    "input.session-box"),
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
     * Il nome si legge come un titolo, e che si tocca lo dice la riga in cima alla carta, una volta per la pagina. C'era
     * anche una matita accanto a ogni nome: tolta il 05/10 (Luca: <i>«togli l'icona modificare davanti ai nomi»</i>), e
     * su Android il campo, misurato sul testo per tenerla accanto al nome, tagliava il nome a metà («Military pre»).
     * Adesso il nome prende la riga, e la sua larghezza non dipende da come il telefono misura il testo.
     */
    @Test
    @DisplayName("che il nome si tocca lo dice la riga in cima, e il nome prende la riga")
    void theHintSaysItAndTheNameTakesTheRow() throws IOException {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));
        // Dal 26/10 lo dice il «?» accanto a «Esercizi», una volta per la pagina (la parte alta della scheda, mock A).
        assertThat(TemplatePages.element(page, "class=\"plan-exercise-list-title\""))
                .contains("Premi «Modifica» per cambiare nomi, serie e carichi");
        assertThat(page.split("Premi «Modifica» per cambiare nomi, serie e carichi", -1)).as("una volta").hasSize(2);
        assertThat(page).as("nessuna matita accanto ai nomi").doesNotContain("plan-line-pen");

        List<Cascade.El> name = inTheCard("form.plan-line", "div.plan-read-top", "div.plan-line-name",
                "label.plan-line-name-field", "textarea.plan-line-name-input");
        Cascade sheet = Cascade.app();
        assertThat(sheet.winner(name, "flex-grow", Cascade.Context.PHONE).value()).isEqualTo("1");
        Cascade.Winner sizing = sheet.winner(name, "field-sizing", Cascade.Context.PHONE);
        assertThat(sizing == null ? "fixed" : sizing.value()).as("il campo non si misura sul testo").isNotEqualTo("content");
    }

    /**
     * Il bordo dietro a {@code :hover} è il difetto da cui si torna: su un telefono non c'è nessun
     * puntatore che passi, quindi quella regola non si accende mai e il campo resta invisibile.
     */
    @Test
    @DisplayName("nessun campo della scheda nasconde il bordo dietro al passaggio del puntatore")
    void noneOfThemHidesBehindHover() throws IOException {
        String css = css();

        for (String field : List.of(".session-box", ".plan-line-notes", ".plan-line-name-input", ".plan-title-input")) {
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

        assertThat(rule(css, "input.session-box:focus"))
                .as("la scatola, quella del tracker").contains("border-color: var(--accent-line)");
        assertThat(css).as("il nome e il titolo, che senza fuoco si leggono come titoli")
                .contains(".plan-title-input:focus,\n.plan-line-name-input:focus {");
        assertThat(rule(css, ".plan-line-name-input:focus")).contains("border-color: var(--accent-text)")
                .contains("outline: none");
        assertThat(css).as("la nota, con la regola di ogni campo di testo")
                .contains("input:focus, textarea:focus, select:focus { border-color: var(--accent-line); }");
    }
}
