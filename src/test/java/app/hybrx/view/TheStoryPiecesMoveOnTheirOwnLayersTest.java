package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La cartolina a mano libera (Luca, 08/10, dal mockup «La cartolina a mano libera»): il titolo e i numeri si spostano e si
 * ridimensionano come nelle storie, si buttano nel cestino e si rimettono, e il dito muove una tela loro invece di
 * ridisegnare la cartolina («ora il movimento delle informazioni e' poco fluido e molto grezzo»).
 *
 * <p>Il gesto e la composizione sono stati guardati in Chromium col dito vero (CDP), a 360 punti: numeri trascinati sul
 * cestino, «Rimetti», il titolo allargato con due dita, l'immagine salvata a 1080 per 1920 con il titolo nitido (DECISIONI
 * 2026-10-08 (2)). Qui si tengono le forme su cui quel comportamento poggia, sul sorgente perche' le prove non hanno un
 * motore JavaScript.
 */
class TheStoryPiecesMoveOnTheirOwnLayersTest {

    private static final Path SHEET = Path.of("src/main/resources/templates/fragments/story.html");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/story.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String function(String script, String name) {
        int from = script.indexOf("function " + name + "(");
        assertThat(from).as("function %s", name).isPositive();
        int next = script.indexOf("\n  function ", from + 1);
        return script.substring(from, next < 0 ? script.length() : next);
    }

    @Test
    @DisplayName("due pezzi soli, le cifre in un blocco: «i numeri devono essere considerati un blocco unico»")
    void theNumbersAreOnePiece() throws IOException {
        assertThat(read(SCRIPT)).contains("var PEZZI = [\"info\", \"titolo\"];");
        String sheet = read(SHEET);
        assertThat(sheet)
                .contains("data-story-layer=\"info\"", "data-story-layer=\"titolo\"")
                .contains("data-story-trash", "data-story-guide", "data-story-reset")
                .as("un «Rimetti» per ogni pezzo")
                .contains("th:each=\"pezzo : ${ {'info', 'titolo'} }\"", "data-story-restore=${pezzo}");
    }

    @Test
    @DisplayName("il dito sposta la tela del pezzo, una volta per fotogramma, e non ridisegna la cartolina")
    void aMoveDoesNotRedrawTheCard() throws IOException {
        String script = read(SCRIPT);
        String muovi = script.substring(script.indexOf("function muovi("), script.indexOf("function centroDelCestino("));
        assertThat(muovi)
                .contains("requestAnimationFrame")
                .contains("posa(preso.nome)")
                .doesNotContain("disegna()");
    }

    @Test
    @DisplayName("l'immagine salvata compone la cartolina e i pezzi riscritti alla loro misura, senza quelli nel cestino")
    void theSavedImageIsComposed() throws IOException {
        String script = read(SCRIPT);
        assertThat(function(script, "immagine")).contains("composta().toBlob(");
        assertThat(function(script, "composta"))
                .contains("o.via")
                .contains("c.scale(o.s, o.s)")
                .as("riscritto, non ingrandito: ingrandita tre volte la tela del pezzo era sfocata")
                .doesNotContain("drawImage(strati[");
    }
}
