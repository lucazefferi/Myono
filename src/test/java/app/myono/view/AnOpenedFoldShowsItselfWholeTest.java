package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quello che si apre si fa vedere fino in fondo (Luca, 08/10, aprendo «Dettagli alimentazione» sulla home: «quando e'
 * espansa qualsiasi box la schermata deve scorrere in modo da inquadrarla tutta [...] allineata al limite inferiore (sopra
 * la barra). Se il contenuto e' molto lungo, allineare la box al limite superiore»; e il 19/10, con un blocco che apriva la
 * pagina in cima: «in QUALSIASI caso in cui si apre una scheda, un box, un box di testo [...] solo nel caso in cui il limite
 * inferiore [...] vada a finire sotto il limite inferiore della schermata»).
 *
 * <p>Il comportamento si e' visto in Chromium col dito vero (CDP): la carta del cibo aperta finiva a 830 punti con la
 * barra a 764 - tagliata - e con il modulo a 752, dodici punti sopra la barra; a 360 per 640, 548 su 560; una piega piu'
 * alta dello spazio fra testata e barra (674 punti, contro 467) si ferma a 81, dodici sotto la testata. Qui si tengono
 * le forme su cui poggia, sul sorgente perche' le prove non hanno un motore JavaScript. Il 19/10, sempre col dito, il
 * blocco di una scheda nuova (la creazione, con la carta piu' alta dello schermo) e «Tue considerazioni» nel foglio del
 * check-up: i numeri sono in {@code docs/DECISIONI.md}, 2026-10-19 (2).
 */
class AnOpenedFoldShowsItselfWholeTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    private static String module() throws IOException {
        String js = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        int from = js.indexOf("function scarto(scatola, l)");
        assertThat(from).as("il modulo delle pieghe c'e'").isPositive();
        return js.substring(js.lastIndexOf("(function () {", from));
    }

    @Test
    @DisplayName("si muove solo se il fondo esce da sotto: allora il fondo sopra la barra, o la cima sotto la testata se e' troppo alta")
    void theRuleIsOneFunction() throws IOException {
        String js = module();
        assertThat(js.substring(js.indexOf("function scarto("), js.indexOf("function scatolaDi(")))
                .as("il fondo e' in vista: niente, anche con la cima sopra")
                .contains("if (r.bottom <= l.sotto) {\n      return 0;")
                .as("troppo alta: la cima sotto la testata, mai verso l'alto")
                .contains("return Math.max(0, r.top - l.sopra);")
                .as("esce da sotto: il fondo sopra la barra")
                .contains("return r.bottom - l.sotto;");
        assertThat(js.substring(js.indexOf("function limiti("), js.indexOf("function scarto(")))
                .as("i limiti sono la testata e la barra veri, misurati, o i bordi del riquadro che scorre")
                .contains("nav.top").contains(".bottom-bar").contains("getBoundingClientRect").contains("if (scorre) {");
        assertThat(js).as("e scorre il riquadro, se c'e' (il corpo di un foglio)").contains("(scorre || window).scrollBy(");
    }

    @Test
    @DisplayName("la carta intorno conta solo se ci sta tutta: il modulo dei blocchi mandava la pagina in cima (19/10)")
    void theCardCountsOnlyIfItFits() throws IOException {
        String js = module();
        assertThat(js.substring(js.indexOf("function scatolaDi("), js.indexOf("function inquadra(")))
                .contains("carta.getBoundingClientRect().height <= l.sotto - l.sopra")
                .as("e solo una carta dentro a quello che scorre: il foglio e' una carta, e il suo fondo e' sempre in vista")
                .contains("(!scorre || scorre.contains(carta))")
                .contains("return el;");
    }

    @Test
    @DisplayName("aprire un blocco o un esercizio chiude quello sopra, e il sommario toccato resta sotto al dito")
    void theTappedSummaryStaysPut() throws IOException {
        String js = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(js.substring(js.indexOf("window.myonoTieniFermo = function"))).contains("behavior: 'instant'");
        assertThat(js.split("window\\.myonoTieniFermo\\(", -1))
                .as("i blocchi, gli esercizi della creazione e, dal 04/12, le carte della scheda di palestra salvata").hasSize(4);
    }

    @Test
    @DisplayName("anche un elemento che perde `hidden` dopo un gesto, se comincia sullo schermo")
    void whatLosesHiddenCountsToo() throws IOException {
        String js = module();
        assertThat(js)
                .contains("attributeFilter: ['hidden'], attributeOldValue: true")
                .contains("m.oldValue === null || el.hidden")
                .as("una riga scoperta lontano non si insegue")
                .contains("r.top >= l.sotto")
                .as("e fisso o appiccicato sta gia' dove deve")
                .contains("posizione === 'fixed' || posizione === 'sticky'");
    }

    @Test
    @DisplayName("scatta solo per un tocco dentro la piega: caricamento, pieghe ricordate e barra non muovono la pagina")
    void onlyAGestureOnTheFoldMovesThePage() throws IOException {
        String js = module();
        assertThat(js)
                .contains("document.addEventListener('click', gesto, true);")
                .contains("document.addEventListener('keydown', gesto, true);")
                .contains("!piega.contains(dove)")
                .contains("performance.now() - ultimoGesto <= GESTO_MS")
                .as("`toggle` non risale: si ascolta in cattura")
                .contains("}, true);");
    }

    @Test
    @DisplayName("fuori: i fumetti del «?», il menu, le conversazioni, testata e barra; con «riduci movimento» senza animazione")
    void whatItLeavesAlone() throws IOException {
        String js = module();
        assertThat(js)
                .contains("el.closest('.explain, .menu-group, .bubble, #chat-scroll, nav.top, .bottom-bar')")
                .contains("prefers-reduced-motion: reduce")
                .contains("behavior: ridotto ? 'instant' : 'smooth'");
    }
}
