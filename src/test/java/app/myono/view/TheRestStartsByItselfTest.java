package app.myono.view;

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
 * <p>Il comportamento — il conto che scala, il {@code +30}, la fine — è
 * stato misurato rendendo la pagina in Chromium e i numeri stanno in {@code docs/DECISIONI.md},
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
    @DisplayName("hidden vince sul display della pillola, o la pillola è sullo schermo dal primo istante")
    void hiddenBeatsTheDisplay() throws IOException {
        String css = read(CSS);
        // L'attributo hidden vale display:none dal foglio del browser, e perde contro il display:flex
        // della classe. Lo vince la regola in cima ad app.css, [hidden] con !important, per ogni
        // classe: senza, la pillola si vede sempre, ferma sul tempo di nessuno. Una regola
        // .rest-timer[hidden] c'era, e non serviva (src/main/resources/static/CLAUDE.md; tolta il 03/10).
        assertThat(css).contains("\n[hidden] { display: none !important; }");
        assertThat(css).contains(".rest-timer {");
    }

    @Test
    @DisplayName("la pillola si misura come la barra, ed e' l'unica cosa fissa sopra di lei")
    void thePillIsMeasuredLikeTheBar() throws IOException {
        String css = read(CSS);
        String pillola = rule(css, "\n.rest-timer {");

        // Stessa formula della barra in basso: il suo fondo (--barra-giu, che porta l'inserto di sicurezza di iOS), la
        // tastiera e la sua altezza. Due oggetti nello stesso angolo misurati in due modi si sovrappongono il giorno che uno
        // dei due cresce - o restano lontani: con la zona sicura intera più trenta, su iPhone c'erano quaranta punti vuoti
        // fra la pillola e la barra (Davide, 20/11: «più bassa, vicino alla barra comandi»).
        assertThat(rule(css, "\n.bottom-bar {")).contains("var(--barra-giu)");
        for (String pezzo : new String[] {"var(--bar-h)", "var(--viewport-bottom, 0px)", "var(--barra-giu)"}) {
            assertThat(pillola).as("il fondo della pillola tiene conto di " + pezzo).contains(pezzo);
        }

        // Nessun transform verticale: un elemento fisso composto viene riposizionato un fotogramma
        // tardi durante lo scorrimento, ed e' la regola che vale per la barra.
        assertThat(pillola).contains("transform: translateX(-50%);");
        assertThat(pillola).doesNotContain("translateY");

        // Ed e' rimasta sola lassu': "non mi piace molto che si sovrappongono timer e chiudi
        // allenamento / fine". I due comandi della seduta sono saliti nella carta in cima
        // (TheSessionCommandsStayInViewTest), quindi sopra la barra c'e' questa e basta.
        assertThat(rule(css, "\n.session-actions-head {")).doesNotContain("position: fixed");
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
        // finiva di colpo, cioe' il contrario di uno che si svuota. Su --accent-text, l'arco e la
        // pista, dal 26/09: con volt nel chiaro l'accento pieno era giallo chiaro su una pillola
        // bianca, e il vuoto che avanza non si vedeva (critica della pagina al ridisegno, E8).
        assertThat(anello).contains("conic-gradient(var(--accent-text)")
                .contains("color-mix(in srgb, var(--accent-text)");
        assertThat(anello).doesNotContain("var(--line-soft)");
    }

    @Test
    @DisplayName("la pillola dice di quale esercizio e' il recupero, e di quale serie")
    void theTickCarriesTheNameAndTheSet() throws IOException {
        String tracker = read(TRACKER);
        String js = read(JS);

        // "Il timer deve riportare il nome esercizio": su una scheda da otto esercizi "serie 2" da
        // solo non dice di cosa e' il recupero che sta scorrendo. Il nome sta sul MODULO - una
        // volta per esercizio invece di una per serie - e lo scrive il server: un nome ricavato
        // risalendo il markup sbaglia il giorno che il markup cambia.
        assertThat(tracker).contains("data-exercise-name=${exercise.exerciseName()}");
        assertThat(js).contains("modulo ? modulo.dataset.exerciseName : null");

        // Il numero della serie ce l'ha solo la riga, e l'aria-label non si legge con
        // un'espressione regolare per ricavarlo. Che sia il numero che si vede accanto alla serie lo
        // dice la pagina resa, non il sorgente: TheExerciseCardHeadTest.theSetsCountFromOne (dal
        // 26/09 e' il posto nell'elenco, non la posizione salvata, che la vista non porta piu').
        assertThat(tracker).contains("data-set-n=");
        assertThat(js).contains("premuto.dataset.setN");

        // Since the mock B (21/12) the seconds are inside the ring, first; then «Recupero» over what comes next, on two
        // lines of their own: on one they would cut each other.
        String pagina = withoutComments(read(PAGE));
        assertThat(pagina).contains("data-rest-what");
        assertThat(pagina).contains("data-rest-set");
        assertThat(pagina.indexOf("data-rest-left")).isLessThan(pagina.indexOf("data-rest-what"));
        assertThat(pagina.indexOf("data-rest-what")).isLessThan(pagina.indexOf("data-rest-set"));
    }

    @Test
    @DisplayName("si conta da un istante, non a scalare")
    void theCountdownIsComputedFromAnInstant() throws IOException {
        String js = read(JS);
        // Uno schermo bloccato, una scheda in secondo piano o un setInterval strozzato dal browser
        // - tutti e tre la norma su un telefono in palestra - farebbero perdere secondi a un
        // contatore che si decrementa da solo.
        assertThat(js).contains("finisceA = Date.now() + secondi * 1000;");
        assertThat(js).contains("var restano = Math.max(0, finisceA - Date.now()) / 1000;");
    }

    /**
     * Il recupero scala dalla spunta, senza attesa (Luca, 19/10, con la pillola ferma su 1:30: <i>«Il timer rest in
     * esecuzione scheda ha un delay di qualche secondo, deve essere immediato appena spunto una serie»</i>). Erano quattro
     * secondi di grazia sul tempo intero, chiesti il 22/09 («dopo 3/5 secondi»): da fuori, un timer in ritardo.
     */
    @Test
    @DisplayName("il recupero comincia a scalare alla spunta, senza i quattro secondi di grazia")
    void theRestStartsAtTheTick() throws IOException {
        assertThat(read(JS)).doesNotContain("GRAZIA");
    }

    /** Il blocco di una regola, dall'intestazione alla prima graffa chiusa. */
    private static String rule(String css, String header) {
        int from = css.indexOf(header);
        assertThat(from).as("la regola " + header.trim() + " esiste").isNotNegative();
        return css.substring(from, css.indexOf('}', from) + 1);
    }
}
