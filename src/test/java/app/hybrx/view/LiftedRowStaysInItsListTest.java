package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le due liste che si riordinano trascinando si comportano allo stesso modo.
 *
 * <p>Sono tre: le schede nella libreria, gli esercizi dentro a una scheda e le sedute della
 * settimana proposta. Gli esercizi si trascinano dal 05/10 in «Riordina», una vista di righe corte,
 * perche' una carta piena di campi non si trascina con un dito che intanto scorre la pagina - e con la
 * presa di sempre: <i>«il riordina non mi piace deve avere il solito simbolo per trascinare»</i>. Per
 * mesi le prime due hanno fatto due
 * cose diverse — la scheda seguiva il dito <b>dovunque</b>, fin fuori dalla sua carta e sopra al
 * resto della pagina, e l'esercizio non si muoveva affatto, si limitava a schiarirsi mentre la lista
 * gli si riordinava intorno. Segnalato guardandole una dopo l'altra: <i>"quando cambio posizione
 * delle schede riesco a trascinare ovunque, invece gli esercizi la card non sembra fluttuare"</i>.
 *
 * <p>La prova non guarda <i>come</i> si solleva una riga: guarda che il calcolo del sollevamento sia
 * uno solo e che lo chiamino tutte e due. Una prova su come si solleva sarebbe verde anche con due
 * copie che il giorno dopo divergono di nuovo — che è esattamente lo stato da cui si torna.
 */
class LiftedRowStaysInItsListTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Il sorgente senza i commenti: qui si parla di assenze, e il commento le nomina. */
    private static String withoutComments(String js) {
        return js.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test
    @DisplayName("il sollevamento e' scritto una volta sola, e lo chiamano tutti e due")
    void oneLiftForBothLists() throws IOException {
        String js = withoutComments(read(JS));

        assertThat(js.split("window\\.hybrxLift = function", -1).length - 1)
                .as("una sola definizione")
                .isEqualTo(1);
        assertThat(js.split("window\\.hybrxLift\\(", -1).length - 1)
                .as("la libreria, la settimana proposta e «Riordina» della scheda: tre liste, tre chiamate."
                        + " E' un pavimento, non un numero: una quarta lista che si riordina"
                        + " trascinando deve chiamarlo anche lei")
                .isGreaterThanOrEqualTo(3);
        // Tolto il corpo dell'aiutante, che la trasformazione la scrive per mestiere: una verifica
        // di assenza va ristretta a cio' di cui parla, e qui parla dei due che lo chiamano.
        int lift = js.indexOf("window.hybrxLift = function");
        String callers = js.substring(0, lift) + js.substring(js.indexOf("};", lift));
        assertThat(callers)
                .as("nessuna si scrive la trasformazione per conto suo")
                .doesNotContain("translateY(");
    }

    /**
     * Il limite si calcola sulla posizione che la riga aveva quando è stata presa: durante il
     * trascinamento è già spostata dalla trasformazione, e rimisurarla vorrebbe dire inseguire se
     * stessa.
     */
    @Test
    @DisplayName("la riga non esce dalla lista, e il limite si misura alla presa")
    void theRowCannotLeaveItsList() throws IOException {
        String js = read(JS);

        int lift = js.indexOf("window.hybrxLift = function");
        String body = js.substring(lift, js.indexOf("};", lift));
        assertThat(body)
                .as("sopra il bordo alto e sotto quello basso, non oltre")
                .contains("listBox.top - startBox.top")
                .contains("listBox.bottom - startBox.bottom")
                .contains("Math.max")
                .contains("Math.min");
        assertThat(js)
                .as("i rettangoli si prendono quando il dito scende, non a ogni movimento")
                .contains("startBox = dragging.getBoundingClientRect();");
    }

    /**
     * La riga in aria non deve essere il bersaglio di se stessa: senza
     * {@code pointer-events: none} il browser restituisce lei a ogni movimento e il vicino non si
     * illumina mai. Nella libreria la regola sta sulla riga nuova ({@code .plan-row}, dal 26/09): il
     * gancio che lo script legge resta {@code .plan-card-row}, ma la forma la decide la riga.
     */
    @Test
    @DisplayName("la riga sollevata e' invisibile al puntatore in tutte e due le liste")
    void theLiftedRowIsTransparentToThePointer() throws IOException {
        String css = read(CSS);

        for (String lifted : java.util.List.of(".plan-row.is-dragging {", ".proposal-item.is-dragging {",
                ".plan-order-row.is-dragging {")) {
            int at = css.indexOf(lifted);
            assertThat(at).as(lifted).isGreaterThan(0);
            assertThat(css.substring(at, css.indexOf('}', at))).as(lifted).contains("pointer-events: none");
        }
    }

    /**
     * In «Riordina» la presa c'e' con lo script, e senza no: senza non si trascina, e al suo posto ci sono le frecce,
     * che con lo script spariscono. Chiesto alla cascata, con e senza script: la vista arriva con gli scambi HTMX, e
     * per questo lo dice il foglio di stile e non uno script che le nasconde una volta.
     */
    @Test
    @DisplayName("in «Riordina» la presa con lo script, le frecce senza")
    void theGripWithAScriptTheArrowsWithout() throws IOException {
        Cascade sheet = Cascade.app();
        java.util.List<Cascade.El> grip = Cascade.chain("html", "body", "main.app-shell", "div#plan-builder",
                "section#plan-read.plan-read", "div.card.plan-order-card", "ol.plan-order-list", "li.plan-order-row", "span.plan-grip");
        java.util.List<Cascade.El> arrows = Cascade.chain("html", "body", "main.app-shell", "div#plan-builder",
                "section#plan-read.plan-read", "div.card.plan-order-card", "ol.plan-order-list", "li.plan-order-row", "span.plan-order-move");
        assertThat(sheet.winner(grip, "display", Cascade.Context.PHONE).value()).isNotEqualTo("none");
        assertThat(sheet.winner(arrows, "display", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(sheet.winner(grip, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT).value()).isEqualTo("none");
        assertThat(sheet.winner(arrows, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT).value()).isNotEqualTo("none");
    }
}
