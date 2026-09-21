package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Qualunque caricamento rimette la pagina dov'era.
 *
 * <p><b>Chiesto così:</b> <i>«Se cambio mese la pagina viene ricaricata qua, è orribile. In
 * qualsiasi punto sia visualizzata la pagina, QUALSIASI caricamento deve memorizzare com'era la
 * schermata e mostrarla nella stessa identica posizione. Sembra una roba da dilettanti se ogni
 * caricamento scrolla la view.»</i>
 *
 * <p>Qui dentro quasi tutto si fa con una navigazione vera — le frecce del calendario sono
 * collegamenti, «salta» ed «elimina» rispondono con un redirect — quindi il browser riparte
 * dall'alto, o dal bordo della carta se l'indirizzo porta un'ancora. Su una pagina più alta dello
 * schermo è mezzo schermo di salto a ogni tocco.
 *
 * <p><b>Il comportamento l'ho misurato in un browser</b>, che è l'unico posto in cui una posizione
 * di scorrimento è un fatto, con un iPhone emulato e quattro casi:
 *
 * <pre>
 * 1. l'atleta guarda le sedute:        scrollY = 900
 * 2. tocca la freccia del mese:        scrollY = 900   (stesso percorso, ?mese=1#mese)
 * 3. arriva da un'altra schermata:     scrollY = 0     (schermata nuova, si riparte dall'alto)
 * 4. tasto indietro del browser:       scrollY = 700   (lo fa il browser, non noi)
 * </pre>
 *
 * <p>e la posizione era già giusta a {@code DOMContentLoaded}, cioè prima del primo disegno: non si
 * vede nessuno scatto.
 *
 * <p>Quello che questo test tiene sono i fatti sulla sorgente senza i quali quei numeri tornano
 * sbagliati — ognuno è una riga che si può togliere senza accorgersene, e nessuno fa rumore quando
 * cade.
 */
class ThePageComesBackWhereItWasTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    /**
     * Il modulo <b>senza i suoi commenti</b>, ed è la lezione che questo file mi ha ridato in
     * faccia mentre lo scrivevo: la prima stesura cercava {@code behavior: 'instant'} nel testo
     * così com'è, e restava verde anche togliendolo dal codice — perché la frase compare anche nel
     * commento che spiega <em>perché</em> serve. Un controllo che passa sulla spiegazione invece
     * che sul comportamento è un controllo che non c'è. È scritto in {@code CLAUDE.md} e ci sono
     * cascato lo stesso: l'ho scoperto solo togliendo la riga e guardando il test restare verde.
     */
    private static String modulo() throws IOException {
        String js = Files.readString(JS, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", " ")
                .replaceAll("(?m)//[^\n]*", " ");
        int da = js.indexOf("var CHIAVE = 'hybrx.dove';");
        assertThat(da).as("il modulo che rimette la pagina dov'era").isGreaterThan(0);
        return js.substring(da, js.indexOf("\n})();", da));
    }

    /**
     * <b>La cosa più facile da sbagliare, e l'ho sbagliata.</b> Il foglio di stile mette
     * {@code html { scroll-behavior: smooth }}, quindi un {@code scrollTo} normale <b>anima</b>: la
     * pagina parte dall'alto e ci scivola sopra in mezzo secondo, che è esattamente lo scorrimento
     * che si sta togliendo, solo con una curva più elegante.
     *
     * <p>Misurato mentre succedeva: {@code scrollTo(0, 900)} e a duecento millisecondi la pagina
     * era a 299, cioè a metà strada. Un'animazione in corso si legge come una posizione sbagliata.
     */
    @Test
    @DisplayName("si rimette a posto di colpo, non scorrendo: il foglio ha scroll-behavior smooth")
    void itSnapsBackInsteadOfSlidingBack() throws IOException {
        assertThat(modulo())
                .as("senza 'instant' il ripristino diventa l'animazione che l'atleta odia")
                .contains("behavior: 'instant'");
        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css"),
                        StandardCharsets.UTF_8))
                .as("e la ragione per cui serve: se un giorno questa riga sparisse, 'instant' non"
                        + " servirebbe piu' - ma finche' c'e', toglierlo rompe tutto")
                .contains("html { scroll-behavior: smooth; }");
    }

    /**
     * Si riprende solo se è <b>la stessa schermata</b>: la query sta fuori dal confronto, perché è
     * proprio quella che cambia quando si sfoglia il mese. Arrivare qui da un'altra pagina è una
     * schermata nuova e comincia dall'inizio.
     */
    @Test
    @DisplayName("stesso percorso si', percorso diverso no")
    void onlyTheSameScreenComesBack() throws IOException {
        String modulo = modulo();

        assertThat(modulo)
                .as("il percorso senza la query: ?mese=11 e ?mese=12 sono la stessa schermata")
                .contains("window.location.pathname")
                .contains("era.p === qui");
        assertThat(modulo)
                .as("e una posizione in cima non e' una posizione da ripristinare")
                .contains("era.y > 0");
    }

    /**
     * Avanti e indietro li fa il browser, e li fa meglio: ha la posizione di <em>ogni</em> voce
     * della cronologia, questo modulo una sola.
     *
     * <p>Per la stessa ragione {@code history.scrollRestoration} non si tocca: metterlo a
     * {@code 'manual'} spegne il ripristino del browser su tutta la cronologia per sostituirlo con
     * uno peggiore. È una riga che verrebbe naturale aggiungere «per sicurezza», ed è il motivo per
     * cui qui c'è scritto che non va aggiunta.
     */
    @Test
    @DisplayName("indietro col tasto del browser lo fa il browser")
    void backAndForwardBelongToTheBrowser() throws IOException {
        String modulo = modulo();

        assertThat(modulo)
                .as("il tipo di navigazione decide, e back_forward non ci riguarda")
                .contains("'back_forward'");
        assertThat(Files.readString(JS, StandardCharsets.UTF_8)
                        .replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//[^\n]*", " "))
                .as("scrollRestoration resta com'e': a 'manual' si spegne il ripristino del"
                        + " browser su tutta la cronologia, in cambio di uno peggiore")
                .doesNotContain("scrollRestoration");
    }

    /**
     * Si segna mentre si scorre e non solo all'uscita: su iOS {@code pagehide} non è garantito, e
     * una posizione persa vale come non averla mai avuta. E ogni accesso alla memoria in un
     * {@code try}, come per le pieghe: in navigazione privata leggere può lanciare, e una pagina
     * che non si ricorda dov'era è un fastidio mentre una pagina che non parte è un guasto.
     */
    @Test
    @DisplayName("si segna durante lo scorrimento, e la memoria puo' sempre rifiutarsi")
    void itSavesAsItGoesAndSurvivesARefusalToStore() throws IOException {
        String modulo = modulo();

        assertThat(modulo)
                .as("tre momenti: mentre scorre, all'uscita, e quando la scheda passa in fondo")
                .contains("addEventListener('scroll'")
                .contains("addEventListener('pagehide'")
                .contains("visibilityState === 'hidden'");
        assertThat(modulo)
                .as("una volta per fotogramma: scroll arriva a decine al secondo")
                .contains("requestAnimationFrame");
        assertThat(modulo)
                .as("sessionStorage e non localStorage: e' una cosa di questa visita")
                .contains("window.sessionStorage")
                .doesNotContain("localStorage");

        // Ogni accesso alla memoria dentro a un try. Contati: due (leggere e scrivere), piu'
        // quello sul tipo di navigazione, che su un browser vecchio puo' non esserci.
        assertThat(modulo.split("try \\{", -1).length - 1)
                .as("leggere, scrivere e misurare la navigazione: tre, tutti protetti")
                .isGreaterThanOrEqualTo(3);
    }

    /**
     * E dal primo gesto in poi la posizione è dell'atleta: si smette di rimetterla a posto.
     *
     * <p>Il ripristino si ripete — a caratteri pronti, a pagina caricata — perché finché la pagina
     * non ha la sua altezza definitiva una posizione più in basso viene troncata dal browser senza
     * dire niente. Ma una pagina che continua a correggersi sotto il dito è peggio del difetto che
     * cura.
     */
    @Test
    @DisplayName("al primo tocco la posizione diventa dell'atleta")
    void theFirstGestureHandsThePositionOver() throws IOException {
        String modulo = modulo();

        assertThat(modulo)
                .as("basta un gesto qualunque, e uno solo per tipo: serve sapere SE ha toccato")
                .contains("'touchstart'")
                .contains("once: true");
        assertThat(modulo)
                .as("e da li' in poi non si tocca piu' niente")
                .contains("if (meta === null || suo)");
        assertThat(modulo)
                .as("si riprova quando l'altezza puo' essere cambiata, non una volta sola")
                .contains("document.fonts.ready")
                .contains("addEventListener('load', rimetti)");
    }
}
