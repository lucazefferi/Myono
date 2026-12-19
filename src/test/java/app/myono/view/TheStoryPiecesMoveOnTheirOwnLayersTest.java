package app.myono.view;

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
    @DisplayName("le cifre in un blocco, il titolo, e dal 18/12 le sagome: «i numeri devono essere considerati un blocco unico»")
    void theNumbersAreOnePiece() throws IOException {
        assertThat(read(SCRIPT)).contains("var PEZZI = [\"info\", \"info2\", \"titolo\", \"muscoli\"];");
        String sheet = read(SHEET);
        assertThat(sheet)
                .contains("data-story-layer=\"info\"", "data-story-layer=\"info2\"", "data-story-layer=\"titolo\"",
                        "data-story-layer=\"muscoli\"")
                .contains("data-story-trash", "data-story-guide", "data-story-reset")
                .as("un «Rimetti» per ogni pezzo")
                .contains("{'info', 'info2', 'titolo', 'muscoli'}", "data-story-restore=${pezzo}");
    }

    /**
     * 19/12, Luca: «Le informazioni piccole devono essere spostabili [...] dimensione e posizione libera per entrambe, ma un
     * blocco sulla dimensione dell'altra». In «Minimale» the right column is its own piece (info2), drawn only there, and a
     * pinch or a drag of either block stops at the other's size and foot. Seen with a finger in Chromium (CDP touches): 0.59
     * of the size taken to the other's 0.55, then left.
     */
    @Test
    @DisplayName("in «Minimale» la colonna di destra è un pezzo suo, e i due blocchi si fermano alla misura e alla riga dell'altro")
    void theMinimalBlocksAreTwoPieces() throws IOException {
        String script = read(SCRIPT);
        assertThat(function(script, "numeri")).contains("minimalFigures(voci, \"right\")").contains("scatole.info2 = null");
        assertThat(function(script, "minimalFigures")).contains("scatole[box] =");
        assertThat(function(script, "scriviPezzo")).contains("numeri(\"right\")");
        String muovi = script.substring(script.indexOf("function muovi("), script.indexOf("function muoviFoto("));
        assertThat(muovi).contains("sameSizeAs(preso,").contains("sameLineAs(preso, o, c)");
        assertThat(script).contains("var SIZE_SNAP = ").contains("var LINE_SNAP = ");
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

    /**
     * Due dita girano un pezzo, come nelle storie (Luca, 03/12: <i>«non permette di ruotare le informazioni usando le due dita
     * come IG, deve farlo»</i>): il pizzico legge anche l'angolo fra le dita, la tela gira nello stesso transform dello
     * spostamento e della scala (con la proprieta' {@code rotate} girerebbe attorno al posto di partenza), il dito si cerca nel
     * verso del pezzo, e l'immagine salvata gira uguale. Il gesto e' stato guardato in Chromium col dito vero (DECISIONI
     * 2026-12-03 (7)); qui le forme.
     */
    @Test
    @DisplayName("due dita girano un pezzo, sullo schermo e nell'immagine salvata")
    void twoFingersTurnAPiece() throws IOException {
        String script = read(SCRIPT);
        assertThat(function(script, "freshPiece")).contains("r: 0");
        assertThat(function(script, "pizzica")).contains("Math.atan2(pb.y - pa.y, pb.x - pa.x)");
        String muovi = script.substring(script.indexOf("function muovi("), script.indexOf("function centroDelCestino("));
        assertThat(muovi).contains("o.r = turnOf(preso.pizzico, Math.atan2(q2.y - p.y, q2.x - p.x))");
        assertThat(function(script, "posa")).contains("rotate(\" + (o.r || 0)");
        assertThat(function(script, "pezzoSotto")).contains("Math.cos(-(o.r || 0))");
        // Le scritte si compongono in sopraLaFoto dal 05/12: una volta per l'immagine, una volta sola per il video.
        String sopra = function(script, "sopraLaFoto");
        assertThat(sopra.indexOf("c.rotate(o.r || 0)")).as("girato attorno al centro, prima della scala")
                .isPositive().isLessThan(sopra.indexOf("c.scale(o.s, o.s)"));
    }

    @Test
    @DisplayName("l'immagine salvata compone la cartolina e i pezzi riscritti alla loro misura, senza quelli nel cestino")
    void theSavedImageIsComposed() throws IOException {
        String script = read(SCRIPT);
        assertThat(function(script, "immagine")).contains("composta().toBlob(");
        assertThat(function(script, "composta")).contains("c.drawImage(sopraLaFoto(), 0, 0)");
        assertThat(function(script, "sopraLaFoto"))
                .contains("o.via")
                .contains("c.scale(o.s, o.s)")
                .as("riscritto, non ingrandito: ingrandita tre volte la tela del pezzo era sfocata")
                .doesNotContain("drawImage(strati[");
    }

    /**
     * La foto si sposta e si ingrandisce come le scritte (Luca, 12/10: <i>«anche le foto della card devono essere spostabili e
     * ridimensionabili come i dati»</i>). Sta su una tela sua sotto alla cartolina, e il dito ridisegna solo quella: la
     * cartolina intera a ogni movimento non stava in un fotogramma (08/10). Il gesto e l'immagine salvata sono stati guardati
     * in Chromium col dito vero, rosso sullo story.js di prima (DECISIONI 2026-10-12 (8)).
     */
    @Test
    @DisplayName("la foto su una tela sua: il dito la sposta e la ingrandisce, e l'immagine la compone sotto alla cartolina")
    void thePhotoMovesOnItsOwnLayer() throws IOException {
        String sheet = read(SHEET);
        assertThat(sheet.indexOf("data-story-photo-layer")).as("la tela della foto, prima della cartolina")
                .isPositive().isLessThan(sheet.indexOf("data-story-canvas"));
        String script = read(SCRIPT);
        String muoviFoto = script.substring(script.indexOf("function muoviFoto("), script.indexOf("function centroDelCestino("));
        assertThat(muoviFoto).contains("requestAnimationFrame").contains("disegnaFoto()")
                .as("non ridisegna la cartolina").doesNotContain("disegna()");
        assertThat(function(script, "inizia")).as("fuori dalle scritte il dito prende la foto").contains("nome: FOTO");
        String composta = function(script, "composta");
        assertThat(composta.indexOf("dipingiFoto(c)")).as("la foto sotto alla cartolina nell'immagine salvata")
                .isPositive().isLessThan(composta.indexOf("c.drawImage(sopraLaFoto(), 0, 0)"));
        assertThat(function(script, "sopraLaFoto")).as("e la cartolina in cima a quello che sta sopra la foto")
                .startsWith("function sopraLaFoto").contains("c.drawImage(canvas, 0, 0)");
        assertThat(function(script, "sfondo")).as("la cartolina non ridipinge la foto").doesNotContain("drawImage(photo");
        assertThat(script).as("«Rimetti tutto com'era» rimette anche la foto")
                .contains("fotoPosa = { x: 0, y: 0, s: 1 };\n        disegnaFoto();");
    }
}
