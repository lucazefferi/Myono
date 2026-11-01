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
        assertThat(function(script, "immagine")).as("subito, dentro al tocco: toBlob risponde fuori")
                .contains("composta().toDataURL(").doesNotContain("toBlob(");
        assertThat(function(script, "composta"))
                .contains("o.via")
                .contains("c.scale(o.s, o.s)")
                .as("riscritto, non ingrandito: ingrandita tre volte la tela del pezzo era sfocata")
                .doesNotContain("drawImage(strati[");
    }

    /**
     * Preso, il pezzo resta sotto al dito e grande com'era, e lasciato resta dove l'ha lasciato (Luca, 01/11: <i>«quando
     * selezionate cambiano dimensione e quando rilasciate scartano verso il basso di qualche pixel»</i>). Lo scarto stava in
     * {@code transform} con la misura, e lo {@code scale: 1.04} della presa si faceva attorno al posto di partenza: 15 px di
     * salto su 380 di trascinamento, misurati col dito (CDP) a 390 punti, e 0 con lo scarto in {@code translate}
     * (DECISIONI 2026-11-01 (4)).
     */
    @Test
    @DisplayName("lo scarto in translate, la misura in transform, e nessun ingrandimento alla presa")
    void aHeldPieceStaysUnderTheFinger() throws IOException {
        String posa = function(read(SCRIPT), "posa");
        assertThat(posa).contains("tela.style.translate = ").contains("tela.style.transform = \"scale(")
                .as("lo scarto non torna in transform").doesNotContain("\"translate(");
        String css = read(Path.of("src/main/resources/static/css/app.css"));
        assertThat(css).doesNotContain(".story-layer.is-held");
        assertThat(read(SCRIPT)).doesNotContain("is-held");
    }

    /**
     * «Salva l'immagine» nell'app: la vista web di Capacitor ignora un {@code <a download>} senza un errore, e il tasto era
     * morto (Luca, 01/11: <i>«Salva immagine non funziona più»</i>). Li' l'immagine va al foglio di sistema, che su iPhone
     * la salva in Foto. Guardato in Chromium col ponte simulato: nel browser un file scaricato, nell'app un JPEG al foglio,
     * dentro al tocco (DECISIONI 2026-11-01 (4)).
     */
    @Test
    @DisplayName("nell'app «Salva l'immagine» apre il foglio di sistema, nel browser scarica")
    void savingInTheAppGoesToTheSystemSheet() throws IOException {
        String salva = function(read(SCRIPT), "salva");
        assertThat(salva.indexOf("window.hybrxNellApp()")).as("prima chiede se e' l'app")
                .isPositive().isLessThan(salva.indexOf("a.download"));
        assertThat(salva).contains("alFoglio(blob)");
        assertThat(read(Path.of("src/main/resources/static/js/app.js"))).as("una domanda sola, quella di app.js")
                .contains("window.hybrxNellApp = nellApp;");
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
                .isPositive().isLessThan(composta.indexOf("c.drawImage(canvas, 0, 0)"));
        assertThat(function(script, "sfondo")).as("la cartolina non ridipinge la foto").doesNotContain("drawImage(photo");
        assertThat(script).as("«Rimetti tutto com'era» rimette anche la foto")
                .contains("fotoPosa = { x: 0, y: 0, s: 1 };\n        disegnaFoto();");
    }
}
