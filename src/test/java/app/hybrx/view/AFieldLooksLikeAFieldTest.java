package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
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
 * <p>La prova non fissa dei numeri: guarda che i tre usino gli stessi <b>token</b> della scatola di
 * una serie ({@code .set-field}), che è il campo di riferimento dell'applicazione, e che nessuno dei
 * tre torni a nascondere il bordo dietro a {@code :hover}.
 */
class AFieldLooksLikeAFieldTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /** I tre campi di testo che si scrivono guardando una scheda. */
    /**
     * I campi che devono vedersi come campi.
     *
     * <p>Erano tre: il primo era {@code input.plan-title-input}, e nessun elemento lo portava piu'.
     * La regola e' stata tolta con il resto del foglio morto, e questa riga con lei — <b>era questo
     * test a tenerla in vita</b>, che e' il modo in cui una regola per un elemento che non esiste
     * sopravvive a un giro di pulizia.
     */
    private static final List<String> FIELDS = List.of(
            "textarea.plan-exercise-title",
            ".plan-edit-field-notes > textarea");

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8);
    }

    private static String rule(String css, String selector) {
        int start = css.indexOf("\n" + selector + " {");
        assertThat(start).as(selector + " esiste come regola sua").isGreaterThan(0);
        return css.substring(start, css.indexOf('}', start));
    }

    @Test
    @DisplayName("i tre campi portano il bordo e il fondo della scatola di una serie")
    void theyWearTheSameBoxAsASet() throws IOException {
        String css = css();
        String reference = rule(css, ".set-field");

        assertThat(reference)
                .as("la scatola di riferimento, che e' quella di rip/kg/recupero")
                .contains("border: 1px solid var(--line)")
                .contains("border-radius: var(--r-sm)")
                .contains("background: var(--surface-2)");

        for (String field : FIELDS) {
            assertThat(rule(css, field))
                    .as(field + " si vede che e' un campo")
                    .contains("border: 1px solid var(--line)")
                    .contains("border-radius: var(--r-sm)")
                    .contains("background: var(--surface-2)");
        }
    }

    /**
     * Il bordo dietro a {@code :hover} è il difetto da cui si torna: su un telefono non c'è nessun
     * puntatore che passi, quindi quella regola non si accende mai e il campo resta invisibile.
     */
    @Test
    @DisplayName("nessuno dei tre nasconde il bordo dietro al passaggio del puntatore")
    void noneOfThemHidesBehindHover() throws IOException {
        String css = css();

        for (String field : FIELDS) {
            assertThat(css)
                    .as(field + " non ha una regola :hover che scopre il bordo")
                    .doesNotContain("\n" + field + ":hover");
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
                .contains("text-transform: uppercase");
    }

    @Test
    @DisplayName("e tutti e tre si accendono in accento mentre ci si scrive")
    void theyLightUpWhileTyping() throws IOException {
        String css = css();

        for (String field : FIELDS) {
            String focus = rule(css, field + ":focus");
            assertThat(focus)
                    .as(field + " mentre ci si scrive")
                    .contains("border-color: var(--accent-line)")
                    .contains("outline: none");
        }
        assertThat(rule(css, ".set-field:focus-within"))
                .as("come la scatola di una serie, che ha il campo dentro")
                .contains("border-color: var(--accent-line)");
    }
}
