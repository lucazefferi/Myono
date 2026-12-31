package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.Accent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I colori della cartolina sono quelli delle tavolozze dell'app, codice per codice.
 *
 * <p><b>Chiesto così</b> (23/11, Luca): <i>«i colori bianco, nero, verde fluo, giallo fluo, arancione atomico, magenta, ciano e
 * Tiffany per le informazioni e i titoli, per il logo le rispettive varianti con sfumatura tra accenti e dettaglio come appaiono
 * nell'app cambiando palette»</i>. Lo script ha i suoi numeri ({@code TAVOLOZZE}, {@code TINTE}) e il foglio di stile i suoi
 * ({@code --accent-base}, {@code --accent-2} di ogni tavolozza): un legame fra due file, che si prova sui due lati. Una tavolozza
 * che cambia colore in app.css va rossa qui, invece di lasciare la cartolina con il colore di prima. Prende il posto della prova
 * che rimisurava il gradiente delle scritte sul PNG del marchio: dal 23/11 le scritte sono piene, e il logo si tinge dalle
 * tavolozze.
 */
class TheStoryColoursAreTheAppsTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/story.js");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("il logo di ogni tavolozza ha l'accento e il dettaglio di app.css")
    void theLogoWearsEachPalette() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        for (Accent tavolozza : Accent.values()) {
            Matcher scritta = Pattern.compile("\\n    " + tavolozza.id() + ": \\[\"(\\d+, \\d+, \\d+)\", \"(\\d+, \\d+, \\d+)\"\\]")
                    .matcher(script);
            assertThat(scritta.find()).as("TAVOLOZZE ha " + tavolozza.id()).isTrue();
            String blocco = blocco(css, tavolozza);
            String accento = rgb(variabile(blocco, "--accent-base"));
            // Il viola cromato l'app lo scrive schiarito (--accent-ink, il 55% con il bianco), e cosi' appare il marchio.
            String atteso = tavolozza == Accent.CHROME ? schiarito(variabile(blocco, "--accent-base")) : accento;
            assertThat(scritta.group(1)).as(tavolozza.id() + ": l'accento").isEqualTo(atteso);
            assertThat(scritta.group(2)).as(tavolozza.id() + ": il dettaglio").isEqualTo(rgb(variabile(blocco, "--accent-2")));
        }
    }

    @Test
    @DisplayName("le tinte delle scritte che una tavolozza ha sono il suo codice")
    void theTextInksAreThePalettesColours() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        assertThat(tinta(script, "verde")).isEqualTo(rgb(variabile(blocco(css, Accent.NEON), "--accent-base")));
        assertThat(tinta(script, "arancio")).isEqualTo(rgb(variabile(blocco(css, Accent.ATOMIC), "--accent-base")));
        assertThat(tinta(script, "magenta")).isEqualTo(rgb(variabile(blocco(css, Accent.PINK), "--accent-base")));
        assertThat(tinta(script, "ciano")).isEqualTo(rgb(variabile(blocco(css, Accent.PINK), "--accent-2")));
        assertThat(tinta(script, "tiffany")).isEqualTo(rgb(variabile(blocco(css, Accent.TIFFANY), "--accent-base")));
        // E il campione nel foglio e' la stessa tinta che si disegna.
        for (String nome : new String[] {"verde", "giallo", "arancio", "magenta", "ciano", "tiffany"}) {
            Matcher campione = Pattern.compile("\\.story-ink-" + nome + " \\{ background: (#[0-9a-f]{6}); }").matcher(css);
            assertThat(campione.find()).as("il campione di " + nome).isTrue();
            assertThat(rgb(campione.group(1))).as("il campione di " + nome + " e' la tinta").isEqualTo(tinta(script, nome));
        }
    }

    /**
     * 22/12, Luca, on the Racing card: <i>«linea battito [...] colore della palette selezionata e anche icona alta»</i>. The accent
     * of each palette, as app.css writes it; the chrome violet is lightened there ({@code --accent-ink}), and its swatch says so.
     */
    @Test
    @DisplayName("la carta Racing prende l'accento della tavolozza scelta")
    void theRacingCardWearsThePalettesAccent() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        String accents = script.substring(script.indexOf("var CARD_ACCENTS = {"), script.indexOf("};", script.indexOf("var CARD_ACCENTS = {")));
        for (Accent tavolozza : Accent.values()) {
            Matcher colour = Pattern.compile("[ {]" + tavolozza.id() + ": \"(#[0-9a-f]{6})\"").matcher(accents);
            assertThat(colour.find()).as("CARD_ACCENTS ha " + tavolozza.id()).isTrue();
            if (tavolozza == Accent.CHROME) {
                assertThat(css).contains(".story-logo-ink-chrome { background: linear-gradient(90deg, " + colour.group(1));
            } else {
                assertThat(colour.group(1)).as(tavolozza.id()).isEqualTo(variabile(blocco(css, tavolozza), "--accent-base"));
            }
        }
    }

    /**
     * <b>Una tinta delle scritte è sempre piena, anche quando si chiama come una tavolozza</b> (23/11, Luca, con la cattura:
     * <i>«Tiffany non è pieno ma è sfumato nelle info»</i>). «tiffany» è sia una tinta delle scritte sia una tavolozza del
     * logo, e il colore di una scritta guardava prima le tavolozze: le informazioni in Tiffany prendevano la sfumatura
     * Tiffany-corallo del logo. Sfuma solo l'inchiostro che una scritta porta con sé, quello del marchio (il claim); quello
     * delle scritte, mai. Nessun motore JavaScript qui: la prova guarda il ramo esatto, e la resa l'ha guardata Chromium.
     */
    @Test
    @DisplayName("le scritte in Tiffany sono piene: sfuma solo l'inchiostro del marchio")
    void aTextInkNamedLikeAPaletteStaysSolid() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        int colore = script.indexOf("function colore(");
        String corpo = script.substring(colore, script.indexOf("\n  }\n", colore));
        assertThat(corpo).as("la sfumatura chiede l'inchiostro portato dalla scritta, non quello delle scritte")
                .contains("TAVOLOZZE[opzioni.inchiostro] && opzioni.sfuma")
                .doesNotContain("TAVOLOZZE[tinta]");
        assertThat(script).as("e Tiffany e' davvero in tutti e due gli elenchi: e' il caso che si prova")
                .containsPattern("\\n    tiffany: \"\\d+, \\d+, \\d+\"")
                .containsPattern("\\n    tiffany: \\[");
    }

    /** Il blocco di una tavolozza: il rosa sta in :root, le altre in :root[data-accent="…"]. */
    private static String blocco(String css, Accent tavolozza) {
        int inizio = tavolozza == Accent.PINK ? css.indexOf(":root {")
                : css.indexOf(":root[data-accent=\"" + tavolozza.id() + "\"] {\n");
        assertThat(inizio).as("il blocco di " + tavolozza.id()).isNotNegative();
        return css.substring(inizio, css.indexOf("\n}", inizio));
    }

    private static String variabile(String blocco, String nome) {
        Matcher m = Pattern.compile("\\n  " + nome + ": (#[0-9a-fA-F]{6});").matcher(blocco);
        assertThat(m.find()).as(nome).isTrue();
        return m.group(1);
    }

    private static String tinta(String script, String nome) {
        Matcher m = Pattern.compile("\\n    " + nome + ": \"(\\d+, \\d+, \\d+)\"").matcher(script);
        assertThat(m.find()).as("TINTE ha " + nome).isTrue();
        return m.group(1);
    }

    private static String rgb(String esadecimale) {
        int v = Integer.parseInt(esadecimale.substring(1), 16);
        return ((v >> 16) & 0xff) + ", " + ((v >> 8) & 0xff) + ", " + (v & 0xff);
    }

    /** color-mix(in srgb, colore 55%, white), arrotondato. */
    private static String schiarito(String esadecimale) {
        int v = Integer.parseInt(esadecimale.substring(1), 16);
        int[] c = {(v >> 16) & 0xff, (v >> 8) & 0xff, v & 0xff};
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            out.append(i > 0 ? ", " : "").append(Math.round(c[i] * 0.55 + 255 * 0.45));
        }
        return out.toString();
    }
}
