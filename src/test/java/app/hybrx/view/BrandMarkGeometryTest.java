package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
     * L'anello è interrotto due volte, e i due tagli sono obliqui.
     *
     * <p>Un cerchio intero è il marchio di prima. Ma nemmeno due archi bastavano: tagliati di netto
     * lungo il raggio lasciavano due smarginature anonime, e il marchio non si riconosceva —
     * <i>"il logo non è ancora quello nuovo"</i>, tre volte di fila. Nell'artwork i tagli sono
     * <b>obliqui</b>, e sono loro a fare le due punte che si riconoscono.
     *
     * <p>Quindi: un cerchio a cui una maschera toglie due barre inclinate. Il test guarda che le
     * barre ci siano e che siano <b>ruotate</b> — una rotazione che tornasse a essere radiale
     * rifarebbe esattamente il difetto segnalato.
     */
    @Test
    @DisplayName("l'anello è interrotto due volte, e i tagli sono cunei")
    void theRingIsCutTwiceOnTheSlant() throws IOException {
        String fragment = read(FRAGMENT);

        assertThat(fragment.split("<polygon fill=\"black\"", -1).length - 1)
                .as("due tagli tolti dalla maschera: un cerchio intero e' il marchio di prima")
                .isEqualTo(2);

        // E sono cunei, non barre. Un taglio a facce parallele lascia estremita' squadrate; e'
        // l'apertura verso l'esterno a fare la punta lunga che si riconosce - chiesta guardando il
        // disegno, "cuneiformi leggermente sfalsate". Il controllo: i quattro vertici di ogni
        // taglio non stanno su un rettangolo, cioe' i due lati corti hanno lunghezze diverse.
        Matcher shapes = Pattern.compile("<polygon fill=\"black\" points=\"([^\"]+)\"")
                .matcher(fragment);
        int checked = 0;
        while (shapes.find()) {
            List<double[]> p = new ArrayList<>();
            for (String pair : shapes.group(1).trim().split("\\s+")) {
                String[] xy = pair.split(",");
                p.add(new double[] {Double.parseDouble(xy[0]), Double.parseDouble(xy[1])});
            }
            assertThat(p).as("quattro vertici per taglio").hasSize(4);
            double apex = distance(p.get(0), p.get(3));
            double mouth = distance(p.get(1), p.get(2));
            assertThat(mouth)
                    .as("la bocca del cuneo e' piu' larga dell'apice, o e' una barra")
                    .isGreaterThan(apex * 2);
            checked++;
        }
        assertThat(checked).isEqualTo(2);
    }

    private static double distance(double[] a, double[] b) {
        return Math.hypot(a[0] - b[0], a[1] - b[1]);
    }
}
