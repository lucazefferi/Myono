package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il nome di un esercizio va a capo dove lo si scrive, e non dove lo si scorre.
 *
 * <p>Su una riga sola «Distensioni sopra la testa con manubri» arrivava tagliato a metà parola, e il
 * resto si leggeva soltanto trascinando il dito dentro al campo: <i>"deve andare a capo, devo
 * leggere tutto il nome"</i>. Un {@code <input>} non si spezza mai, per definizione — quindi il
 * titolo del pannello è un {@code <textarea>}.
 *
 * <p>La riga chiusa invece resta a una riga sola con i puntini: <i>"solo il titolo che sta nella
 * input deve essere esteso, non della card"</i>. Il nome per intero si legge aprendo l'esercizio;
 * la lista serve a colpo d'occhio.
 */
class TheNameWrapsWhereItIsWrittenTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/TrainingPlanService.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String rule(String css, String selector) {
        int start = css.indexOf("\n" + selector + " {");
        assertThat(start).as(selector + " esiste come regola sua").isGreaterThan(0);
        return css.substring(start, css.indexOf('}', start));
    }

    @Test
    @DisplayName("il titolo del pannello e' un textarea, che e' l'unico campo che va a capo")
    void theTitleIsATextarea() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .contains("<textarea class=\"plan-exercise-title\"")
                .contains("data-plan-autogrow")
                .as("un input non si spezza mai, per quanto lungo sia il nome")
                .doesNotContain("<input class=\"plan-exercise-title\"");
        assertThat(rule(read(CSS), "textarea.plan-exercise-title"))
                .as("va a capo e non scorre: l'altezza la mette lo script")
                .contains("resize: none")
                .contains("overflow: hidden");
    }

    /**
     * Un {@code <textarea>} nasce alto quante righe dice {@code rows} e lì resta: senza l'altezza
     * riscritta sul contenuto, quello che avanza finisce di nuovo sotto una barra di scorrimento.
     */
    @Test
    @DisplayName("l'altezza segue il testo, e si rifa' anche dopo uno scambio HTMX")
    void theHeightFollowsTheText() throws IOException {
        String js = read(JS);

        assertThat(js)
                .contains("[data-plan-autogrow]")
                .as("prima a zero, altrimenti puo' solo crescere e cancellando una riga resta alto")
                .contains("field.style.height = 'auto';")
                .contains("field.style.height = field.scrollHeight + 'px';")
                .as("un campo appena inserito non ha ancora ricevuto nessun evento")
                .contains("htmx:afterSwap");
    }

    /**
     * <b>Un campo nascosto non si misura, e si rimisura quando si apre.</b>
     *
     * <p>Segnalato così: <i>"input nome esercizio è troppo piccola"</i> — ed era alta una fessura,
     * con il nome tagliato a metà riga. Un elemento che non è disegnato ha {@code scrollHeight}
     * zero, quindi misurarlo lì vuol dire scrivergli {@code height: 0px} addosso; e poi non succede
     * più niente, perché l'unico momento in cui l'altezza veniva scritta era il caricamento della
     * pagina. Qui i campi nascono <b>tutti</b> nascosti — dentro a un {@code <dialog>} chiuso, e
     * dentro a un {@code <details>} chiuso a sua volta — quindi era la regola, non il caso raro.
     *
     * <p>Tre cose, e servono tutte e tre: non misurare quello che non si vede, rimisurare quando si
     * apre, e un pavimento nel foglio di stile per quando lo script non è arrivato affatto.
     */
    @Test
    @DisplayName("un campo non disegnato non viene misurato, e si rimisura quando si apre")
    void aHiddenFieldIsNotMeasured() throws IOException {
        String js = read(JS);

        assertThat(js)
                .as("niente rettangoli vuol dire non disegnato: misurarlo darebbe zero")
                .contains("if (!field.getClientRects().length) return;")
                .as("il toggle di <details> non risale: si ascolta in cattura")
                .contains("document.addEventListener('toggle'")
                .contains("if (piega && piega.open && piega.querySelectorAll) growAll(piega);")
                .as("e il foglio, che fino a un attimo prima era un <dialog> chiuso")
                .contains("growAll(dialog);");
        assertThat(rule(read(CSS), "textarea.plan-exercise-title"))
                .as("il pavimento: una riga intera, non zero")
                .contains("min-height: calc(1.4em + 20px)");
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
                .contains("if (event.key !== 'Enter') return;");
        assertThat(read(SERVICE))
                .as("gli spazi bianchi si incollano in uno solo, a capo compresi")
                .contains("value.replaceAll(\"\\\\s+\", \" \")");
    }

    @Test
    @DisplayName("la riga chiusa resta a una riga sola, con i puntini")
    void theClosedRowStaysOnOneLine() throws IOException {
        assertThat(rule(read(CSS), ".plan-exercise-summary-name"))
                .contains("white-space: nowrap")
                .contains("text-overflow: ellipsis");
    }

    /**
     * Il bottone sta in fondo alla lista: su una scheda da cinque esercizi, aprirlo dispiega mezzo
     * schermo di modulo sotto al bordo inferiore e quello che si vede non cambia.
     */
    @Test
    @DisplayName("aprendo il modulo, la pagina ci si porta sopra, sotto la barra in cima")
    void openingTheFormScrollsToIt() throws IOException {
        String js = read(JS);
        int fn = js.indexOf("function scorriFinoAlModulo(");
        assertThat(fn).isGreaterThan(0);
        String body = js.substring(fn, js.indexOf("\n  }", fn));

        assertThat(body)
                .as("la barra in cima e' sticky: scrollIntoView lo incollerebbe sotto di lei")
                .contains("nav.top")
                .contains("window.scrollTo")
                .doesNotContain("scrollIntoView");
        assertThat(js)
                .as("toggle non risale: va ascoltato sull'elemento")
                .contains("fold.addEventListener('toggle'")
                .contains("if (fold.open) scorriFinoAlModulo(fold);");
    }
}
