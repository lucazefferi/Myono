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
 * settimana proposta. Per mesi hanno fatto due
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
                .as("la libreria, la scheda e la settimana proposta: tre liste, tre chiamate."
                        + " E' un pavimento, non un numero: una quarta lista che si riordina"
                        + " trascinando deve chiamarlo anche lei")
                .isGreaterThanOrEqualTo(3);
        // Tolto il corpo dell'aiutante, che la trasformazione la scrive per mestiere: una verifica
        // di assenza va ristretta a cio' di cui parla, e qui parla dei due che lo chiamano.
        int lift = js.indexOf("window.hybrxLift = function");
        String callers = js.substring(0, lift) + js.substring(js.indexOf("};", lift));
        assertThat(callers)
                .as("nessuna delle due si scrive la trasformazione per conto suo")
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
                .contains("startBox = dragging.getBoundingClientRect();")
                .contains("startBox: exercise.getBoundingClientRect(),");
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

        int library = css.indexOf(".plan-row.is-dragging {");
        int exercise = css.indexOf(".plan-builder-exercise.is-dragging {");
        assertThat(library).isGreaterThan(0);
        assertThat(exercise).isGreaterThan(0);
        assertThat(css.substring(library, css.indexOf('}', library)))
                .contains("pointer-events: none");
        assertThat(css.substring(exercise, css.indexOf('}', exercise)))
                .contains("pointer-events: none");
    }

    /**
     * «Aggiungi esercizio» è una riga in fondo alla stessa carta degli esercizi, quindi un
     * trascinamento potrebbe scambiarcisi: <i>"il contenitore di aggiungi esercizio non deve poter
     * essere scambiato"</i>. Non può, perché il bersaglio si cerca risalendo a
     * {@code .plan-builder-exercise}, che lui non è.
     */
    @Test
    @DisplayName("aggiungi esercizio non e' mai un bersaglio")
    void theAddFormIsNeverADropTarget() throws IOException {
        String js = read(JS);

        int under = js.indexOf("function exerciseUnder(");
        String body = js.substring(under, js.indexOf("\n  }", under));
        assertThat(body)
                .as("solo un esercizio puo' essere il vicino su cui si lascia")
                .contains("closest('.plan-builder-exercise')");
        assertThat(withoutComments(js))
                .as("e nessuno appende piu' in fondo al contenitore, che finirebbe dopo la piega")
                .doesNotContain("parent.appendChild(dragged)");
    }
}
