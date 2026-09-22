package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il recupero parte da solo quando si spunta una serie, e la pillola sopravvive alla spunta dopo.
 *
 * <p>Chiesto così: <i>«farei partire un mini timer quando spunti la check, dopo 3/5 secondi, con
 * tempo di recupero segnato per quella riga — ovviamente puoi stoppare. Perché altrimenti devo
 * vedere timer sopra, scomodo, o usare altro.»</i>
 *
 * <p>Qui ci sono i fatti sul sorgente, che è l'unica cosa per cui una scansione di testo è lo
 * strumento giusto — e sono i tre che, saltati, spengono la funzione senza rompere niente: la
 * pillola dentro al bersaglio di scambio, l'attributo {@code hidden} che perde contro il
 * {@code display:flex}, e il numero della serie che l'occhiello non ha da nessun'altra parte.
 *
 * <p>Il comportamento — quattro secondi di grazia, il conto che scala, il {@code +30}, la fine — è
 * stato misurato rendendo la pagina in Chromium e i numeri stanno in {@code docs/DECISIONS.md},
 * dove si possono rifare. Una scansione del sorgente non li vedrebbe.
 */
class TheRestStartsByItselfTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/session/index.html");
    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** I commenti via: spiegano perché una cosa NON c'è, e un `doesNotContain` li trova. */
    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @DisplayName("la pillola sta sulla pagina e FUORI da quello che HTMX rimpiazza")
    void thePillIsOutsideEverySwapTarget() throws IOException {
        assertThat(withoutComments(read(PAGE)))
                .as("la pillola è resa dal server insieme alla pagina")
                .contains("data-rest-timer");

        // Spuntare una serie fa rimpiazzare a HTMX la carta di quell'esercizio
        // (#session-exercise-<id>, e il tracker intero quando si salva): un timer che vivesse lì
        // dentro si azzererebbe da solo alla serie dopo, cioè proprio quando serve.
        assertThat(withoutComments(read(TRACKER)))
                .as("dentro al frammento che viene scambiato la pillola non c'è")
                .doesNotContain("data-rest-timer");
    }

    @Test
    @DisplayName("hidden ha la sua regola, o la pillola è sullo schermo dal primo istante")
    void hiddenBeatsTheDisplay() throws IOException {
        String css = read(CSS);
        // L'attributo hidden vale display:none, che è una dichiarazione dell'autore come le altre e
        // perde contro il display:flex della classe. Senza questa riga la pillola si vede sempre,
        // ferma sul tempo di nessuno.
        assertThat(css).contains(".rest-timer[hidden] { display: none; }");
        assertThat(css).contains(".rest-timer {");
    }

    @Test
    @DisplayName("la pillola si misura come i due comandi sotto, e non si mette sopra di loro")
    void theTwoFixedThingsAreMeasuredTheSameWay() throws IOException {
        String css = read(CSS);
        String pillola = rule(css, "\n.rest-timer {");
        String comandi = rule(css, "\n.session-actions-float {");

        // Due oggetti fissi nello stesso angolo misurati in due modi si sovrappongono il giorno che
        // uno dei due cresce: stessa formula, e la pillola in più ci somma l'altezza dei comandi.
        for (String pezzo : new String[] {"var(--bar-h)", "var(--viewport-bottom, 0px)",
                                          "env(safe-area-inset-bottom, 0px)"}) {
            assertThat(pillola).as("il fondo della pillola tiene conto di " + pezzo).contains(pezzo);
            assertThat(comandi).as("il fondo dei comandi tiene conto di " + pezzo).contains(pezzo);
        }
        assertThat(alzata(pillola))
                .as("la pillola sta più in alto dei due comandi, che sono alti 58")
                .isGreaterThanOrEqualTo(alzata(comandi) + 58);

        // Nessun transform verticale: un elemento fisso composto viene riposizionato un fotogramma
        // tardi durante lo scorrimento, ed è la regola che vale per la barra e per i comandi.
        assertThat(pillola).contains("transform: translateX(-50%);");
        assertThat(pillola).doesNotContain("translateY");
    }

    @Test
    @DisplayName("l'anello si svuota, e il vuoto si vede")
    void theRingEmptiesVisibly() throws IOException {
        String anello = rule(read(CSS), "\n.rest-timer-ring {");

        // "Il cerchio deve svuotarsi mano mano": l'arco e' --rest-progress, che lo script riscrive
        // da 1 a 0.
        assertThat(anello).contains("calc(var(--rest-progress, 1) * 360deg)");

        // E la pista dietro all'arco e' l'accento spento, non una riga di grigio: con --line-soft -
        // sei centesimi di bianco sul tema scuro - l'anello sembrava pieno per meta' recupero e poi
        // finiva di colpo, cioe' il contrario di uno che si svuota.
        assertThat(anello).contains("color-mix(in srgb, var(--accent)");
        assertThat(anello).doesNotContain("var(--line-soft)");
    }

    @Test
    @DisplayName("la spunta si porta dietro il numero della serie, che l'occhiello scrive")
    void theTickCarriesTheSetNumber() throws IOException {
        // "Recupero · serie 2": il numero ce l'ha solo la riga, e l'aria-label non si legge con
        // un'espressione regolare per ricavarlo.
        assertThat(read(TRACKER)).contains("data-set-n=${set.position()}");
        assertThat(read(JS)).contains("premuto.dataset.setN");
    }

    @Test
    @DisplayName("si conta da un istante, non a scalare")
    void theCountdownIsComputedFromAnInstant() throws IOException {
        String js = read(JS);
        // Uno schermo bloccato, una scheda in secondo piano o un setInterval strozzato dal browser
        // - tutti e tre la norma su un telefono in palestra - farebbero perdere secondi a un
        // contatore che si decrementa da solo.
        assertThat(js).contains("finisceA = Date.now() + GRAZIA + secondi * 1000;");
        assertThat(js).contains("var restano = Math.max(0, finisceA - Date.now()) / 1000;");
    }

    /** Il blocco di una regola, dall'intestazione alla prima graffa chiusa. */
    private static String rule(String css, String header) {
        int from = css.indexOf(header);
        assertThat(from).as("la regola " + header.trim() + " esiste").isNotNegative();
        return css.substring(from, css.indexOf('}', from) + 1);
    }

    /** I pixel che una regola fissa somma a --bar-h per staccarsi dalla barra. */
    private static int alzata(String regola) {
        var m = java.util.regex.Pattern.compile("var\\(--bar-h\\) \\+ (\\d+)px").matcher(regola);
        assertThat(m.find()).as("la regola alza il suo fondo di un numero di pixel").isTrue();
        return Integer.parseInt(m.group(1));
    }
}
