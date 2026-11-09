package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La cartolina porta il marchio, sempre, e porta <em>quello</em>.
 *
 * <p><b>Chiesto così:</b> <i>"la maschera DEVE TASSATIVAMENTE avere questo logo SEMPRE"</i>, con il
 * file allegato.
 *
 * <p>Ed è una regola che non aveva niente che la tenesse. Il marchio era già quello giusto — il PNG
 * allegato è identico, pixel per pixel, a quello in {@code static/img} — ma tre strade portavano
 * altrove e nessuna delle tre sarebbe andata in rosso:
 *
 * <ul>
 *   <li>il foglio poteva tornare a puntare all'SVG del sito, che <em>è</em> un marchio Hybrx e non è
 *       questo: ha un margine attorno e un alone suo, ed era già stato segnalato — <i>"il logo è
 *       diverso"</i>;
 *   <li>il file poteva essere sostituito con un altro che si chiama uguale;
 *   <li>e se non fosse arrivato, la cartolina si disegnava lo stesso, senza. Un ripiego silenzioso
 *       è il modo in cui un "sempre" diventa un "quasi sempre" senza che nessuno se ne accorga.
 * </ul>
 *
 * <p>L'impronta qui sotto è un vincolo, non una costante che si muove: è esattamente la cosa che non
 * deve cambiare. Cambiarla è un atto deliberato — si sostituisce il file e si riscrive l'impronta,
 * e a quel punto qualcuno se n'è accorto, che è tutto ciò che questa classe chiede.
 */
class TheMaskAlwaysCarriesTheLogoTest {

    private static final Path FOGLIO =
            Path.of("src/main/resources/templates/fragments/story.html");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/story.js");
    private static final Path MARCHIO =
            Path.of("src/main/resources/static/img/myono-story.png");

    /**
     * I pixel del marchio approvato, RGBA, in SHA-256. Dal 09/11 e' la parola «myono» ufficiale (tools/render-myono.mjs):
     * Luca, mandando il rebranding, <i>«Anche nella maschera della condivisione»</i>.
     */
    private static final String IMPRONTA = "8a42d757aa5d3ba69f60c029440423a3";

    @Test
    @DisplayName("il foglio punta al marchio della cartolina, non all'SVG del sito")
    void theSheetPointsAtTheStoryMark() throws IOException {
        String html = Files.readString(FOGLIO, StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");

        assertThat(html).contains("th:data-logo=\"@{/img/myono-story.png}\"");
        assertThat(html)
                .as("il marchio della barra e' un'altra cosa: una maschera, senza colori suoi")
                .doesNotContain("myono-mark.svg");
    }

    @Test
    @DisplayName("il file c'e', e' quello approvato, ed e' davvero ritagliato e trasparente")
    void theFileIsTheApprovedOne() throws Exception {
        assertThat(MARCHIO).exists();
        BufferedImage marchio = ImageIO.read(MARCHIO.toFile());

        assertThat(marchio.getColorModel().hasAlpha())
                .as("su una foto un marchio senza trasparenza e' un rettangolo bianco")
                .isTrue();
        assertThat(trasparenteAgliAngoli(marchio))
                .as("ritagliato al suo inchiostro: le frazioni in story.js contano su questo")
                .isTrue();

        assertThat(impronta(marchio))
                .as("e' un altro marchio: sostituirlo e' una decisione, non un ritocco")
                .isEqualTo(IMPRONTA);
    }

    /**
     * <b>Se il marchio non arriva, non esce nessuna cartolina.</b> Disegnarla senza sarebbe una foto
     * con dei numeri sopra e nessun nome, pubblicata nella storia di qualcuno — peggio di un errore.
     *
     * <p>I commenti si tolgono prima di cercare: quello accanto al gestore <em>spiega</em> che il
     * ripiego silenzioso se n'è andato, quindi lo nomina. È la trappola scritta in {@code
     * CLAUDE.md}, e morde sempre sulle verifiche di assenza come questa.
     */
    @Test
    @DisplayName("senza marchio la cartolina non si disegna affatto")
    void nothingIsDrawnWithoutTheMark() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");

        assertThat(script)
                .contains("senzaMarchio = true")
                .as("e il disegno si ferma prima di toccare la tela")
                .contains("if (senzaMarchio) {");
        assertThat(script.indexOf("if (senzaMarchio) {"))
                .as("il controllo viene prima di qualunque cosa venga dipinta")
                .isLessThan(script.indexOf("ctx.clearRect"));
    }

    /**
     * Il pennello non ha ancora una sua «myono» (09/11): con Hybrx aveva il marchio scritto a pennello (<i>«se cambio
     * stile di font deve cambiare anche il logo, e usare questo»</i>), e quel marchio diceva Hybrx. Intanto il carattere a
     * pennello e la sola parola portano il marchio ufficiale, lo stesso file: un marchio a pennello nuovo e' un file nuovo
     * in questi tre posti, e questa prova si riscrive con lui.
     */
    @Test
    @DisplayName("finche' non c'e' una «myono» a pennello, ogni marchio della cartolina e' quello ufficiale")
    void everyMarkIsTheOfficialOne() throws Exception {
        String html = Files.readString(FOGLIO, StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");
        assertThat(html)
                .contains("th:data-logo-brush=\"@{/img/myono-story.png}\"")
                .contains("th:data-wordmark=\"@{/img/myono-story.png}\"")
                .contains("th:data-wordmark-brush=\"@{/img/myono-story.png}\"")
                .doesNotContain("hybrx-story");
    }

    /**
     * <b>E senza il secondo marchio la cartolina non si disegna comunque.</b> Tutti e due si
     * aspettano sempre, anche quello non scelto: si cambia carattere dopo aver aperto il foglio, e
     * scoprire allora che il marchio a pennello non c'è vorrebbe dire una cartolina già disegnata
     * che all'improvviso non ha più il nome.
     */
    @Test
    @DisplayName("il marchio a pennello passa dalla stessa porta dell'altro")
    void theBrushMarkFollowsTheSameRule() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");

        int carica = script.indexOf("function carica(");
        assertThat(carica).as("un caricatore solo per i marchi").isGreaterThan(0);
        assertThat(script.substring(carica, script.indexOf("\n  }\n", carica)))
                .as("se non arriva, e' un guasto come per l'altro")
                .contains("senzaMarchio = true");
        assertThat(script)
                .as("e si aspetta sempre, non solo quando e' scelto")
                .contains("carica(sheet.dataset.logoBrush");
    }

    private static boolean trasparenteAgliAngoli(BufferedImage image) {
        int[] angoliX = {0, image.getWidth() - 1};
        int[] angoliY = {0, image.getHeight() - 1};
        for (int x : angoliX) {
            for (int y : angoliY) {
                if ((image.getRGB(x, y) >>> 24) != 0) {
                    return false;
                }
            }
        }
        return true;
    }

    /** L'impronta dei pixel, non del file: ricomprimere il PNG non la muove, ridisegnarlo sì. */
    private static String impronta(BufferedImage image) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int argb = image.getRGB(x, y);
                sha.update(new byte[] {
                        (byte) (argb >>> 16), (byte) (argb >>> 8), (byte) argb, (byte) (argb >>> 24)});
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : sha.digest()) {
            hex.append(String.format("%02x", b));
        }
        return hex.substring(0, 32);
    }
}
