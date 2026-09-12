package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La tavolozza predefinita e il marchio consegnato, misurati uno contro l'altro.
 *
 * <p>Il marchio è un PNG: i suoi colori sono fissi e non seguono niente. L'anello della condizione
 * fisica invece prende l'accento scelto dall'atleta — chiesto in quelle parole — e sulla tavolozza
 * predefinita i due finiscono affiancati sulla stessa schermata. Se non sono lo stesso rosa e lo
 * stesso celeste, si vede, ed è stato visto: <i>"i colori non matchano, nel logo sono più
 * accesi"</i>.
 *
 * <p>Perché un test e non un commento: è la quinta volta che il marchio e l'applicazione si
 * allontanano — prima la forma dei tagli, poi i colori, poi il font — e nessuna delle volte
 * precedenti è emersa da sola. Emergevano tutte da uno screenshot.
 *
 * <p>Misura <b>saturazione e tinta</b>, non i tre canali. La differenza riferita era esattamente
 * quella: il rosa del foglio di stile aveva la stessa tinta a occhio e saturazione 88 contro 100, e
 * in RGB distava meno di trenta su un canale solo. Un confronto per canale con una soglia larga
 * abbastanza da tollerare l'antialiasing l'avrebbe lasciato passare; "più acceso" è la saturazione,
 * quindi è la saturazione a essere fissata.
 *
 * <p>I campioni si prendono a <b>frazioni della larghezza</b> e non a colonne fisse, così il test
 * sopravvive a un marchio riesportato a un'altra dimensione. Per ogni colonna si prende il pixel
 * opaco più saturo, che è il cuore del tratto: i bordi sono sfumati sul trasparente e mentirebbero.
 */
class PaletteMatchesTheMarkTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path MARK = Path.of("src/main/resources/static/img/hybrx-mark.png");

    /** Dove comincia la parola, appena dopo l'anello: il capo caldo della corsa. */
    private static final double WORD_START = 0.335;

    /** La "x" finale, che è il punto indicato nello screenshot: il capo freddo. */
    private static final double WORD_END = 0.955;

    /** Gradi di tinta concessi. L'antialiasing ne sposta due o tre; il difetto riferito ne spostava sette. */
    private static final float HUE_TOLERANCE = 5f;

    /** Punti di saturazione concessi, sulla stessa scala: il difetto riferito ne valeva dodici. */
    private static final float SATURATION_TOLERANCE = 6f;

    @Test
    @DisplayName("il rosa della tavolozza è il rosa del marchio")
    void theWarmEndMatches() throws IOException {
        assertMatches("--accent-base", WORD_START);
    }

    @Test
    @DisplayName("il celeste della tavolozza è quello della \"x\" del marchio")
    void theCoolEndMatches() throws IOException {
        assertMatches("--accent-2", WORD_END);
    }

    /** Il token dichiarato su {@code :root} contro il pixel del file, in tinta e saturazione. */
    private static void assertMatches(String token, double fraction) throws IOException {
        Color declared = declared(token);
        Color drawn = mostSaturatedAt(fraction);

        float[] a = hsb(declared);
        float[] b = hsb(drawn);

        assertThat(hueDistance(a[0], b[0]))
                .as("%s è %s (tinta %.0f°), il marchio a %.0f%% della larghezza è %s (tinta %.0f°)",
                        token, hex(declared), a[0], fraction * 100, hex(drawn), b[0])
                .isLessThanOrEqualTo(HUE_TOLERANCE);

        assertThat(Math.abs(a[1] - b[1]))
                .as("%s è %s (saturazione %.0f), il marchio è %s (saturazione %.0f)"
                        + " — \"nel logo sono più accesi\"",
                        token, hex(declared), a[1], hex(drawn), b[1])
                .isLessThanOrEqualTo(SATURATION_TOLERANCE);
    }

    /**
     * La fermata di mezzo dell'anello non deve essere il grigio che sta fra i due capi.
     *
     * <p>È il difetto che {@code --ring-3} esiste per evitare, e che il token da solo non evitava:
     * fra due tinte lontane sulla ruota la mescola in sRGB passa per il centro, e il centro è
     * scolorito. Con il peso a 45 la metà dell'anello misurava 46 di saturazione contro 100 e 78 dei
     * suoi capi — su un anello di 156 px è quasi tutto quello che si vede.
     *
     * <p>Quindi la regola non è un numero ma un rapporto: il mezzo non può essere molto più spento
     * del più spento dei due capi. Chi domani riporta il peso verso la metà lo scopre qui invece che
     * da uno screenshot.
     */
    @Test
    @DisplayName("il mezzo dell'anello non scolorisce rispetto ai suoi capi")
    void theMiddleOfTheRunDoesNotGoGrey() throws IOException {
        Color warm = declared("--accent-base");
        Color cool = declared("--accent-2");
        Color middle = resolveMix(recipe("--ring-3"), warm, cool);

        float weakestEnd = Math.min(hsb(warm)[1], hsb(cool)[1]);
        float mid = hsb(middle)[1];

        assertThat(mid)
                .as("l'anello va da %s (saturazione %.0f) a %s (saturazione %.0f) passando per %s"
                        + " (saturazione %.0f)",
                        hex(warm), hsb(warm)[1], hex(cool), hsb(cool)[1], hex(middle), mid)
                .isGreaterThanOrEqualTo(weakestEnd - 20f);
    }

    /** La ricetta dichiarata per un token, presa dal foglio di stile. */
    private static String recipe(String token) throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        Matcher m = Pattern.compile(token + ":\\s*([^;]+);").matcher(css);
        assertThat(m.find()).as("%s è dichiarato", token).isTrue();
        return m.group(1).trim();
    }

    /**
     * {@code color-mix(in srgb, var(--accent) N%, var(--accent-2))}, risolto.
     *
     * <p>Solo questa forma: è quella che il token usa, e indovinare le altre darebbe un numero che
     * non è quello a schermo.
     */
    private static Color resolveMix(String recipe, Color accent, Color second) {
        Matcher m = Pattern.compile(
                        "color-mix\\(in srgb, var\\(--accent\\) (\\d+)%, var\\(--accent-2\\)\\)")
                .matcher(recipe);
        assertThat(m.matches())
                .as("--ring-3 è una mescola fra i due capi, ed è \"%s\"", recipe)
                .isTrue();

        double w = Integer.parseInt(m.group(1)) / 100d;
        return new Color(
                (int) Math.round(accent.getRed() * w + second.getRed() * (1 - w)),
                (int) Math.round(accent.getGreen() * w + second.getGreen() * (1 - w)),
                (int) Math.round(accent.getBlue() * w + second.getBlue() * (1 - w)));
    }

    /**
     * Il valore letto dal foglio di stile, non una copia tenuta qui.
     *
     * <p>Una copia sarebbe una seconda definizione della tavolozza: passerebbe questo test mentre
     * l'applicazione spedisce un altro colore, che è precisamente il difetto in questione.
     */
    private static Color declared(String token) throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        String root = css.substring(css.indexOf(":root {"), css.indexOf("\n}", css.indexOf(":root {")));
        Matcher m = Pattern.compile(token + ":\\s*(#[0-9a-fA-F]{6})\\s*;").matcher(root);
        assertThat(m.find()).as("%s è dichiarato in :root come esadecimale", token).isTrue();
        return new Color(Integer.parseInt(m.group(1).substring(1), 16));
    }

    /**
     * Il pixel opaco più saturo della colonna, che è il cuore del tratto.
     *
     * <p>Saturo per luminosità e non solo per saturazione: un pixel quasi nero può avere saturazione
     * piena e non è il colore che si vede.
     */
    private static Color mostSaturatedAt(double fraction) throws IOException {
        BufferedImage mark = ImageIO.read(MARK.toFile());
        int x = (int) Math.round(fraction * (mark.getWidth() - 1));

        Color best = null;
        float bestScore = -1f;
        for (int y = 0; y < mark.getHeight(); y++) {
            int argb = mark.getRGB(x, y);
            if (((argb >>> 24) & 0xff) < 250) {
                continue;
            }
            Color candidate = new Color(argb, false);
            float[] hsb = hsb(candidate);
            float score = (hsb[1] / 100f) * (hsb[2] / 100f);
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        assertThat(best).as("il marchio ha pixel opachi a %.1f%% della larghezza", fraction * 100)
                .isNotNull();
        return best;
    }

    /** Tinta in gradi, saturazione e luminosità in punti su cento. */
    private static float[] hsb(Color c) {
        float[] hsb = Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null);
        return new float[] {hsb[0] * 360f, hsb[1] * 100f, hsb[2] * 100f};
    }

    /** La ruota è circolare: fra 359° e 1° ci sono due gradi, non trecentocinquantotto. */
    private static float hueDistance(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180f ? 360f - d : d;
    }

    private static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }
}
