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
 * <p>Sono due: le schede nella libreria e gli esercizi dentro a una scheda (la terza, le sedute della
 * settimana proposta, e' andata il 09/10 con L7). Gli esercizi si trascinano dal 05/10 in «Riordina», una vista di righe corte,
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
                .as("la libreria e «Riordina» della scheda: due liste, due chiamate (la terza, la settimana"
                        + " proposta, e' andata il 09/10). E' un pavimento, non un numero: una lista nuova che si"
                        + " riordina trascinando deve chiamarlo anche lei")
                .isGreaterThanOrEqualTo(2);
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
    @DisplayName("la riga sollevata e' invisibile al puntatore")
    void theLiftedRowIsTransparentToThePointer() throws IOException {
        String css = read(CSS);

        // «Riordina» della scheda ha le righe della libreria (.plan-row), e con loro questa regola.
        // Erano due liste: la seconda, la settimana proposta, e' andata il 09/10 (L7).
        for (String lifted : java.util.List.of(".plan-row.is-dragging {")) {
            int at = css.indexOf(lifted);
            assertThat(at).as(lifted).isGreaterThan(0);
            assertThat(css.substring(at, css.indexOf('}', at))).as(lifted).contains("pointer-events: none");
        }
    }

    /**
     * «Riordina» ha la logica della libreria (Luca, 05/10: «stessa logica e stile che c'e' qui»): le frecce di chi non
     * ha lo script le nasconde lo script, e allora la presa torna (la regola {@code .plan-row:has(...)} della
     * libreria); il rilascio non spedisce niente, scopre la barra «Salva modifiche» con un input da un campo
     * dell'ordine. Sono fatti dello script e si guardano sullo script, senza i commenti; come si comporta lo dicono le
     * catture (il trascinamento provato in Chromium, 05/10).
     */
    @Test
    @DisplayName("in «Riordina» lo script nasconde le frecce e il rilascio scopre il salva, come in libreria")
    void theReorderViewWorksLikeTheLibrary() throws IOException {
        String js = withoutComments(read(JS));
        int module = js.indexOf("closest('.plan-order-list .plan-grip')");
        assertThat(module).as("la presa di «Riordina»").isPositive();
        String body = js.substring(module, js.indexOf("})();", module));
        assertThat(body)
                .contains("querySelectorAll('.plan-order-list .plan-move')").contains("frecce.hidden = true;")
                .contains("campo.dispatchEvent(new Event('input', { bubbles: true }));")
                .as("il rilascio non spedisce niente").doesNotContain("requestSubmit").doesNotContain("htmx.ajax");
        assertThat(read(CSS)).contains(".plan-row:has(> .plan-move:not([hidden])) > .plan-grip { display: none; }");
    }
}
