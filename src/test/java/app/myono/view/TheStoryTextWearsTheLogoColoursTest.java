package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il gradiente delle scritte è quello del marchio, colore per colore.
 *
 * <p><b>Chiesto così:</b> <i>«i colori del font in magenta-ciano devono essere identici a quelli del
 * logo, stesso codice colore»</i>. Erano due tappe scritte a mano, e il marchio non è fatto così:
 * passa per un magenta più freddo, per un viola e un azzurro prima del ciano, e i due marchi non
 * passano per gli stessi.
 *
 * <p>Questa prova non si fida dei numeri in {@code story.js}: li <b>rimisura sui PNG</b> dei due
 * marchi con lo stesso metodo con cui sono stati presi — la mediana dei pixel pieni della parola
 * a cinque punti della sua larghezza — e li confronta. Se un marchio cambia file, il gradiente delle scritte va
 * rosso qui invece di restare quello del marchio di prima in silenzio.
 */
class TheStoryTextWearsTheLogoColoursTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/story.js");
    /**
     * Dal 09/11 i marchi sono un file solo, la parola «myono» ufficiale, per il carattere pulito e per il pennello
     * (TheMaskAlwaysCarriesTheLogoTest). Con il nome di prima erano due, con l'anello davanti (il primo 30% della larghezza, fuori
     * dalla misura) e il sottolineato del pennello sotto; myono non ha ne' l'uno ne' l'altro, e si misura tutta.
     */
    private static final Path PULITO = Path.of("src/main/resources/static/img/myono-story.png");
    private static final Path PENNELLO = PULITO;

    /** La parola comincia dal bordo: myono non ha l'anello. */
    private static final double INIZIO_PAROLA = 0.0;
    /** E finisce in fondo: nessun sottolineato da lasciar fuori. */
    private static final double FINE_PAROLA_PENNELLO = 1.0;
    /** Un colore arrotondato in due modi diversi può differire di uno: due di margine. */
    private static final int TOLLERANZA = 2;

    @Test
    @DisplayName("le scritte col carattere pulito hanno il gradiente del marchio pulito")
    void cleanTextWearsTheCleanMark() throws IOException {
        confronta("GRADIENTE_PULITO", misura(PULITO, 1.0));
    }

    @Test
    @DisplayName("le scritte a pennello hanno il gradiente del marchio a pennello")
    void brushTextWearsTheBrushMark() throws IOException {
        confronta("GRADIENTE_PENNELLO", misura(PENNELLO, FINE_PAROLA_PENNELLO));
    }

    @Test
    @DisplayName("e il gradiente del testo si costruisce proprio da quelle tappe")
    void theGradientIsBuiltFromThem() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        assertThat(script)
                .contains("return carattereScelto === \"pennello\" ? GRADIENTE_PENNELLO : GRADIENTE_PULITO;")
                .contains("var tappe = tappeDi(tinta);")
                .contains("sfumatura.addColorStop(i / (tappe.length - 1), \"rgb(\" + rgb + \")\");");
    }

    private static void confronta(String nome, List<int[]> misurati) throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        Matcher riga = Pattern.compile("var " + nome + " = \\[([^\\]]*)\\];").matcher(script);
        assertThat(riga.find()).as(nome + " e' scritto nello script").isTrue();
        Matcher colore = Pattern.compile("\"(\\d+), (\\d+), (\\d+)\"").matcher(riga.group(1));
        List<int[]> scritti = new ArrayList<>();
        while (colore.find()) {
            scritti.add(new int[] {Integer.parseInt(colore.group(1)),
                    Integer.parseInt(colore.group(2)), Integer.parseInt(colore.group(3))});
        }
        assertThat(scritti).as("cinque tappe, come quelle misurate").hasSize(misurati.size());
        for (int i = 0; i < scritti.size(); i++) {
            for (int c = 0; c < 3; c++) {
                assertThat(Math.abs(scritti.get(i)[c] - misurati.get(i)[c]))
                        .as(nome + ", tappa " + i + ": scritto " + Arrays.toString(scritti.get(i))
                                + ", misurato sul marchio " + Arrays.toString(misurati.get(i)))
                        .isLessThanOrEqualTo(TOLLERANZA);
            }
        }
    }

    /** Le cinque tappe della parola, misurate sul file. */
    private static List<int[]> misura(Path marchio, double fineAltezza) throws IOException {
        BufferedImage im = ImageIO.read(marchio.toFile());
        int w = im.getWidth();
        int h = im.getHeight();
        int yMax = (int) Math.floor(h * fineAltezza);
        int xMin = (int) (w * INIZIO_PAROLA);

        int x0 = Integer.MAX_VALUE;
        int x1 = Integer.MIN_VALUE;
        for (int y = 0; y < Math.min(h, yMax); y++) {
            for (int x = xMin; x < w; x++) {
                if (pieno(im.getRGB(x, y))) {
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x);
                }
            }
        }
        List<int[]> tappe = new ArrayList<>();
        for (double f : new double[] {0.0, 0.25, 0.5, 0.75, 1.0}) {
            double centro = x0 + f * (x1 - x0);
            List<Integer> r = new ArrayList<>();
            List<Integer> g = new ArrayList<>();
            List<Integer> b = new ArrayList<>();
            for (int y = 0; y < Math.min(h, yMax); y++) {
                for (int x = Math.max(xMin, (int) Math.ceil(centro - 12));
                        x <= Math.min(w - 1, (int) Math.floor(centro + 12)); x++) {
                    int argb = im.getRGB(x, y);
                    if (pieno(argb)) {
                        r.add((argb >> 16) & 0xff);
                        g.add((argb >> 8) & 0xff);
                        b.add(argb & 0xff);
                    }
                }
            }
            tappe.add(new int[] {mediana(r), mediana(g), mediana(b)});
        }
        return tappe;
    }

    private static boolean pieno(int argb) {
        return (argb >>> 24) > 235;
    }

    private static int mediana(List<Integer> valori) {
        Integer[] v = valori.toArray(new Integer[0]);
        Arrays.sort(v);
        int n = v.length;
        return n % 2 == 1 ? v[n / 2] : (int) Math.round((v[n / 2 - 1] + v[n / 2]) / 2.0);
    }
}
