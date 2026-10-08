package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una piega che si apre si fa vedere tutta (Luca, 08/10, aprendo «Dettagli alimentazione» sulla home: «quando e' espansa
 * qualsiasi box la schermata deve scorrere in modo da inquadrarla tutta [...] allineata al limite inferiore (sopra la
 * barra). Se il contenuto e' molto lungo, allineare la box al limite superiore»).
 *
 * <p>Il comportamento si e' visto in Chromium col dito vero (CDP): la carta del cibo aperta finiva a 830 punti con la
 * barra a 764 - tagliata - e con il modulo a 752, dodici punti sopra la barra; a 360 per 640, 548 su 560; una piega piu'
 * alta dello spazio fra testata e barra (674 punti, contro 467) si ferma a 81, dodici sotto la testata. Qui si tengono
 * le forme su cui poggia, sul sorgente perche' le prove non hanno un motore JavaScript.
 */
class AnOpenedFoldShowsItselfWholeTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    private static String module() throws IOException {
        String js = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        int from = js.indexOf("function scarto(scatola)");
        assertThat(from).as("il modulo delle pieghe c'e'").isPositive();
        return js.substring(js.lastIndexOf("(function () {", from));
    }

    @Test
    @DisplayName("sta fra la testata e la barra; troppo alta, si allinea alla testata, altrimenti al fondo")
    void theRuleIsOneFunction() throws IOException {
        String js = module();
        assertThat(js.substring(js.indexOf("function scarto("), js.indexOf("function inquadra(")))
                .as("troppo alta: la cima sotto la testata")
                .contains("if (r.height > l.sotto - l.sopra) {\n      return r.top - l.sopra;")
                .as("esce da sotto: il fondo sopra la barra")
                .contains("if (r.bottom > l.sotto) {\n      return r.bottom - l.sotto;");
        assertThat(js.substring(js.indexOf("function limiti("), js.indexOf("function scarto(")))
                .as("i limiti sono la testata e la barra veri, misurati")
                .contains("nav.top").contains(".bottom-bar").contains("getBoundingClientRect");
    }

    @Test
    @DisplayName("scatta solo per un tocco dentro la piega: caricamento, pieghe ricordate e barra non muovono la pagina")
    void onlyAGestureOnTheFoldMovesThePage() throws IOException {
        String js = module();
        assertThat(js)
                .contains("document.addEventListener('click', gesto, true);")
                .contains("document.addEventListener('keydown', gesto, true);")
                .contains("!piega.contains(dove)")
                .as("`toggle` non risale: si ascolta in cattura")
                .contains("}, true);");
    }

    @Test
    @DisplayName("fuori: i fumetti del «?», il menu, le conversazioni e i fogli modali; con «riduci movimento» senza animazione")
    void whatItLeavesAlone() throws IOException {
        String js = module();
        assertThat(js)
                .contains("piega.closest('dialog, .explain, .menu-group, .bubble, #chat-scroll')")
                .contains("prefers-reduced-motion: reduce")
                .contains("behavior: ridotto ? 'instant' : 'smooth'");
    }
}
