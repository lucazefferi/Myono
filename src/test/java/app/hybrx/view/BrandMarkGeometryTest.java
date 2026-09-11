package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il riquadro con la H e' disegnato due volte, e le due copie devono restare lo stesso disegno.
 *
 * <p>Deve stare in due file e non c'e' modo di evitarlo: {@code /favicon.svg} il browser se lo va a
 * prendere da solo, per nome, senza nessuna pagina attorno — non puo' essere un frammento Thymeleaf.
 * Il frammento invece serve perche' dentro alla pagina il marchio prende il colore scelto
 * dall'atleta, cosa che un file fermo non sa fare.
 *
 * <p>Quindi due copie, e la regola di questo progetto per le regole che vivono in due posti: un test
 * che li tiene in riga — lo stesso schema di {@code NoteAgeingTest}. Le <b>forme</b> devono
 * combaciare; i <b>colori</b> no, ed e' voluto: nel file sono scritti a mano perche' li' un
 * {@code var(--accent)} risolverebbe a nero, nel frammento escono dai token dell'accento.
 */
class BrandMarkGeometryTest {

    private static final Path FAVICON = Path.of("src/main/resources/static/favicon.svg");
    private static final Path FRAGMENT = Path.of("src/main/resources/templates/fragments/brand.html");

    /** Le tre forme che fanno la H: i due montanti e la banda che li attraversa, piu' il riquadro. */
    private static final List<String> SHAPES = List.of(
            "x=\"7\" y=\"7\" width=\"50\" height=\"50\" rx=\"15\"",
            "x=\"20\" y=\"16\" width=\"7.5\" height=\"32\" rx=\"1.5\"",
            "x=\"36.5\" y=\"16\" width=\"7.5\" height=\"32\" rx=\"1.5\"",
            "d=\"M20 39 L44 23 L44 30.5 L20 46.5 Z\"");

    private static String read(Path path) throws IOException {
        // Commenti via prima: quello accanto al disegno nomina l'altro file, quindi una ricerca
        // ingenua troverebbe la spiegazione invece della forma. E' la trappola in cui questo
        // progetto e' gia' caduto sette volte.
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @DisplayName("la favicon e il frammento disegnano la stessa H, forma per forma")
    void theTwoCopiesAreTheSameDrawing() throws IOException {
        String favicon = read(FAVICON);
        String fragment = read(FRAGMENT);

        for (String shape : SHAPES) {
            assertThat(favicon).as("la favicon ha %s", shape).contains(shape);
            assertThat(fragment).as("il frammento ha %s", shape).contains(shape);
        }
    }

    /**
     * I colori restano diversi, e questa meta' e' la ragione per cui i due file esistono entrambi.
     *
     * <p>Senza, "tenerli in riga" scivolerebbe prima o poi nel copiare anche i colori, e il marchio
     * dentro l'applicazione smetterebbe di seguire l'accento — che e' l'unica cosa che il frammento
     * sa fare in piu' del file.
     */
    @Test
    @DisplayName("ma il colore no: fermo nel file, dall'accento nel frammento")
    void theColoursAreDeliberatelyNotShared() throws IOException {
        assertThat(read(FAVICON))
                .as("una favicon si scarica da sola: un var() li' risolverebbe a nero")
                .contains("#ff2d95")
                .contains("#6ea8ff")
                .doesNotContain("var(--");

        assertThat(read(FRAGMENT))
                .as("in pagina il marchio prende l'accento scelto dall'atleta, dai token --mark-*")
                .contains("class=\"mark-stop-foot\"")
                .contains("class=\"mark-stop-head\"")
                .doesNotContain("#ff2d95");
    }

    /**
     * L'anello ha due tacche, e sono due archi.
     *
     * <p>Un {@code <circle>} e' un altro disegno: l'anello dell'artwork e' interrotto due volte, e
     * per tre versioni del marchio qui c'era un cerchio pieno. {@code pathLength="100"} su tutti e
     * due perche' sono lunghi 182 e 161 gradi — senza, il tratteggio che li disegna all'ingresso
     * avrebbe dovuto essere due numeri diversi, e il foglio di stile ne scrive uno.
     */
    @Test
    @DisplayName("l'anello e' due archi con le sue due tacche, non un cerchio")
    void theRingIsBrokenTwice() throws IOException {
        String fragment = read(FRAGMENT);

        assertThat(fragment)
                .as("un cerchio pieno e' il marchio di prima")
                .doesNotContain("<circle");
        assertThat(fragment.split("pathLength=\"100\"", -1).length - 1)
                .as("i due archi, ognuno con la sua lunghezza dichiarata")
                .isEqualTo(2);
    }
}
