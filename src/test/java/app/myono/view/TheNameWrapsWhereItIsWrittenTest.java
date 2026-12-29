package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il nome di un esercizio va a capo dove lo si scrive, e non dove lo si scorre.
 *
 * <p>Su una riga sola «Distensioni sopra la testa con manubri» arrivava tagliato a metà parola, e il
 * resto si leggeva soltanto trascinando il dito dentro al campo: <i>"deve andare a capo, devo
 * leggere tutto il nome"</i>. Un {@code <input>} non si spezza mai, per definizione — quindi il
 * nome è un {@code <textarea>}, e dal 05/10 anche il titolo della scheda, che si scrivono dove si
 * leggono.
 *
 * <p>La riga corta invece resta a una riga sola con i puntini: <i>"solo il titolo che sta nella
 * input deve essere esteso, non della card"</i>. Dal 05/10 la riga corta è quella della vista che
 * riordina, dove il nome serve a colpo d'occhio.
 */
class TheNameWrapsWhereItIsWrittenTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path SERVICE =
            Path.of("src/main/java/app/myono/service/TrainingPlanService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static List<Cascade.El> inThePage(String... rest) {
        String[] head = {"html", "body", "main.app-shell", "div#plan-builder"};
        String[] chain = java.util.Arrays.copyOf(head, head.length + rest.length);
        System.arraycopy(rest, 0, chain, head.length, rest.length);
        return Cascade.chain(chain);
    }

    @Test
    @DisplayName("il nome e il titolo sono textarea, che e' l'unico campo che va a capo")
    void theNamesAreTextareas() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .contains("<textarea th:fragment=\"nameField(oob)\" class=\"plan-line-name-input\"")
                .contains("<textarea class=\"plan-title-input\"")
                .as("un input non si spezza mai, per quanto lungo sia il nome")
                .doesNotContainPattern("<input[^>]*class=\"plan-(line-name|title)-input\"");
        assertThat(markup.split("data-plan-autogrow", -1).length - 1)
                .as("tutti e due crescono con il testo (piu' la riga del commento che lo dice)")
                .isGreaterThanOrEqualTo(2);

        Cascade sheet = Cascade.app();
        for (List<Cascade.El> field : List.of(
                inThePage("header.page-top", "form.plan-title-form", "h1.page-title", "textarea.plan-title-input"),
                inThePage("section#plan-read.plan-read", "ol.plan-read-list", "li.card.plan-read-item", "form.plan-line",
                        "div.plan-read-top", "div.plan-line-name", "label.plan-line-name-field",
                        "textarea.plan-line-name-input"))) {
            assertThat(sheet.winner(field, "resize", Cascade.Context.PHONE).value())
                    .as("va a capo e non si tira: l'altezza la mette lo script").isEqualTo("none");
            assertThat(sheet.winner(field, "overflow", Cascade.Context.PHONE).value())
                    .as("e non scorre").isEqualTo("hidden");
        }
    }

    /**
     * Un {@code <textarea>} nasce alto quante righe dice {@code rows} e lì resta: senza l'altezza
     * riscritta sul contenuto, quello che avanza finisce di nuovo sotto una barra di scorrimento.
     */
    @Test
    @DisplayName("l'altezza segue il testo, e si rifa' anche dopo uno scambio HTMX o un nome arrivato fuori banda")
    void theHeightFollowsTheText() throws IOException {
        String js = read(JS);

        assertThat(js)
                .contains("[data-plan-autogrow]")
                .as("prima a zero, altrimenti puo' solo crescere e cancellando una riga resta alto")
                .contains("field.style.height = 'auto';")
                .contains("field.style.height = field.scrollHeight + field.offsetHeight - field.clientHeight + 'px';")
                .as("un campo appena inserito non ha ancora ricevuto nessun evento")
                .contains("htmx:afterSwap")
                .as("il nome standard del catalogo arriva fuori banda dopo un salvataggio")
                .contains("htmx:oobAfterSwap");
    }

    /**
     * <b>Un campo non disegnato non si misura.</b>
     *
     * <p>Segnalato così: <i>"input nome esercizio è troppo piccola"</i> — ed era alta una fessura,
     * con il nome tagliato a metà riga. Un elemento che non è disegnato ha {@code scrollHeight}
     * zero, quindi misurarlo lì vuol dire scrivergli {@code height: 0px} addosso. Fino al 05/10 i
     * campi nascevano tutti nascosti, in un {@code <dialog>} e in un {@code <details>} chiusi; ora
     * stanno nella pagina, e la guardia resta.
     */
    @Test
    @DisplayName("un campo non disegnato non viene misurato")
    void aHiddenFieldIsNotMeasured() throws IOException {
        assertThat(read(JS))
                .as("niente rettangoli vuol dire non disegnato: misurarlo darebbe zero")
                .contains("if (!field.getClientRects().length) return;");
    }

    /**
     * Resta un nome su una riga sola nel senso che conta: niente a capo dentro al valore. Lo script
     * rifiuta l'Invio e il server incolla comunque gli spazi bianchi in uno solo, perché un nome
     * incollato da fuori può portarsene dietro qualunque campo lo raccolga.
     */
    @Test
    @DisplayName("nel valore non entra un a capo, ne' dal tasto ne' da un incolla")
    void noNewlineSurvivesInTheName() throws IOException {
        assertThat(read(JS))
                .contains("if (event.key !== 'Enter' || event.isComposing) return;");
        assertThat(read(SERVICE))
                .as("gli spazi bianchi si incollano in uno solo, a capo compresi")
                .contains("value.replaceAll(\"\\\\s+\", \" \")");
    }

    @Test
    @DisplayName("la riga corta, quella che riordina, resta a una riga sola con i puntini")
    void theShortRowStaysOnOneLine() throws IOException {
        // Le righe di «Riordina» sono le tessere della libreria (.record-tile .record-what), con i loro puntini.
        List<Cascade.El> name = inThePage("section#plan-read.plan-read", "div.card.plan-order-card",
                "ul.record-list.plan-order-list", "li.record-tile.plan-row.plan-order-row", "span.record-open",
                "span.record-head", "span.record-what");
        Cascade sheet = Cascade.app();
        for (String[] wanted : new String[][] {{"white-space", "nowrap"}, {"text-overflow", "ellipsis"},
                {"overflow", "hidden"}}) {
            Cascade.Winner winner = sheet.winner(name, wanted[0], Cascade.Context.PHONE);
            assertThat(winner).as(wanted[0]).isNotNull();
            assertThat(winner.value()).as("%s: vince «%s»", wanted[0], winner.selector()).isEqualTo(wanted[1]);
        }
    }
}
