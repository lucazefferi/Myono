package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il mezzo dell'anello non scolorisce, qualunque sia la tavolozza di partenza.
 *
 * <p>Era «la tavolozza predefinita e il marchio, misurati uno contro l'altro»: il marchio e' un PNG dai colori fissi, e l'anello della
 * condizione prendeva l'accento scelto, che sulla tavolozza predefinita doveva essere lo stesso rosa e lo stesso celeste (<i>"i colori
 * non matchano, nel logo sono piu' accesi"</i>). <b>Dal 29/09 non piu'</b>: le tavolozze sono quattro, con i codici colore di Luca, e
 * il logo resta il nostro (<i>«il logo deve rimanere il nostro»</i>) - l'arancio non e' il rosa del marchio, e non deve esserlo. Le due
 * prove che lo pretendevano sono tolte; resta quella sul mezzo, che non parla del marchio.
 */
class TheRingMiddleStaysColouredTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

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

    /** Tinta in gradi, saturazione e luminosità in punti su cento. */
    private static float[] hsb(Color c) {
        float[] hsb = Color.RGBtoHSB(c.getRed(), c.getGreen(), c.getBlue(), null);
        return new float[] {hsb[0] * 360f, hsb[1] * 100f, hsb[2] * 100f};
    }

    private static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }
}
