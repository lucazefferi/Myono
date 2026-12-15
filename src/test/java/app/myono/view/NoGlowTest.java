package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nessun alone nei fogli di stile: niente ombra colorata e sfocata, niente {@code drop-shadow} di luce.
 *
 * <p>Luca, 28/10: <i>«elimina tutti gli effetti glow dall'app»</i>. Erano una quarantina: i tre gettoni
 * {@code --glow-accent*} sui bottoni pieni, i punti accesi, le barre delle zone, il microfono che ascolta, le
 * fasce della giornata, l'anello della condizione con due {@code drop-shadow} e un arco che pulsava di luce. Restano
 * le ombre nere del rilievo (la tessera) e gli anelli netti, senza sfocatura ({@code 0 0 0 1px}). E la luce delle carte, il
 * velo dell'accento dall'angolo in alto a sinistra sulla faccia: tolta il 28/10 con gli aloni e rimessa il 29/10 (Luca:
 * <i>«Le luci delle card e le ombre rimettile come erano»</i>). E' un fondo, non un'ombra, e questa prova non la guarda.
 *
 * <p>Tre eccezioni. L'alone arancione degli anelli dei macro oltre l'obiettivo ({@link #OVER_RING}, 01/12). L'alone neon dei bottoni della vetrina (Luca, 08/11: <i>«Cta grassettate con alone neon»</i>), che va solo
 * in landing.css, scritto qui sotto strato per strato: un alone che non c'e' piu' esce anche dall'elenco. E Galassia (13/11), il
 * secondo stile che l'atleta sceglie: le regole il cui selettore nomina Galassia in ogni sua parte ({@code data-style="galassia"},
 * o il pallino {@code style-dot-galassia} del selettore) stanno fuori dalla guardia, e dal 15/12 anche quelle di Bento, che è
 * il Galassia dei mock ({@code data-style="bento"}); una regola che ne nomina anche un'altra no, e
 * Bento - tutto il resto - resta senza aloni.
 *
 * <p>Una scansione del sorgente, perche' il fatto e' del sorgente - una forma di valore che non deve esserci - e
 * senza commenti, che sono il posto dove la parola deve comparire per dire perche' manca.
 */
class NoGlowTest {

    private static final List<Path> SHEETS = List.of(
            Path.of("src/main/resources/static/css/app.css"),
            Path.of("src/main/resources/static/css/checkin.css"),
            Path.of("src/main/resources/static/css/footer.css"),
            Path.of("src/main/resources/static/css/health-sync.css"),
            Path.of("src/main/resources/static/css/landing.css"),
            Path.of("src/main/resources/static/css/live.css"));

    /** L'alone neon dei bottoni della vetrina, strato per strato: il pieno e quello con il bordo nell'accento. */
    private static final Path LANDING = Path.of("src/main/resources/static/css/landing.css");
    private static final Set<String> NEON = Set.of(
            "box-shadow: 0 0 6px color-mix(in srgb, var(--accent) 90%, transparent)",
            "box-shadow: 0 0 22px color-mix(in srgb, var(--accent) 60%, transparent)",
            "box-shadow: 0 0 44px color-mix(in srgb, var(--accent) 30%, transparent)");

    /**
     * La terza eccezione (01/12): l'alone arancione degli anelli dei macro oltre l'obiettivo, in Bento come in Galassia (Luca:
     * <i>«rimetti i colori e fai un alone arancione agli anelli fuori limite»</i>). Un anello fermo, che non si ridisegna.
     */
    private static final Path APP = Path.of("src/main/resources/static/css/app.css");
    private static final List<String> OVER_RING = List.of(
            "filter: drop-shadow(0 0 2px var(--over)) drop-shadow(0 0 6px color-mix(in srgb, var(--over) 70%, transparent))");

    private static final Pattern SHADOW = Pattern.compile(
            "(box-shadow|text-shadow|filter|--[a-z0-9-]+)\\s*:\\s*([^;{}]*)");
    private static final Pattern LENGTH = Pattern.compile("(?:^|\\s)(-?[\\d.]+)(?:px)?(?=\\s|$)");

    @Test
    @DisplayName("nessuna regola dei fogli ha un'ombra colorata e sfocata, fuori da Galassia")
    void noRuleGlows() throws IOException {
        for (Path sheet : SHEETS) {
            String css = withoutGalassia(Files.readString(sheet, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", ""));
            List<String> found = glows(css);
            if (sheet.equals(APP)) {
                assertThat(found).as("l'alone arancione degli anelli dei macro fuori limite c'e' ancora").containsAll(OVER_RING);
                found.removeAll(OVER_RING);
            }
            if (sheet.equals(LANDING)) {
                assertThat(found).as("l'alone neon dei bottoni della vetrina c'e' ancora, strato per strato").containsAll(NEON);
                found.removeAll(NEON);
            }
            assertThat(found).as(sheet + ": un alone e' un'ombra colorata e sfocata").isEmpty();
        }
    }

    /** La guardia vede ogni forma di alone che promette di vedere, e lascia passare il rilievo e gli anelli netti. */
    @Test
    @DisplayName("la guardia vede l'alone in ogni grafia, e lascia passare le ombre nere e gli anelli")
    void theGuardSeesEverySpelling() {
        assertThat(glows(".a { box-shadow: 0 0 12px color-mix(in srgb, var(--accent) 35%, transparent); }")).hasSize(1);
        assertThat(glows(".a { box-shadow: inset 0 1px 0 #fff, 0 0 8px var(--accent); }")).hasSize(1);
        assertThat(glows(".a { filter: drop-shadow(0 0 4px var(--accent-line)); }")).hasSize(1);
        assertThat(glows(".a { text-shadow: 0 0 6px var(--accent); }")).hasSize(1);
        assertThat(glows(":root { --glow: 0 0 10px rgba(255, 92, 92, .18); }")).hasSize(1);

        assertThat(glows(".a { box-shadow: 0 12px 28px -10px rgb(0 0 0 / .65); }")).isEmpty();
        assertThat(glows(".a { box-shadow: 1px 2px 4px -1px rgba(0, 0, 0, .38); }")).isEmpty();
        assertThat(glows(".a { box-shadow: 0 0 0 1px var(--accent-line), inset 0 0 0 2px var(--accent); }")).isEmpty();
        assertThat(glows(".a { filter: drop-shadow(0 14px 30px rgba(0, 0, 0, .5)); }")).isEmpty();
        assertThat(glows(".a { --solid: var(--accent); }")).isEmpty();
        assertThat(glows(":root { --face: linear-gradient(180deg, rgb(255 255 255 / .07), rgb(255 255 255 / 0) 34%) padding-box; }"))
                .isEmpty();
    }

    /** Galassia fuori, e solo Galassia: un gruppo che nomina anche un altro selettore resta dentro. */
    @Test
    @DisplayName("Galassia esce dalla guardia, e solo lei")
    void onlyGalassiaIsLeftOut() {
        String galassia = ":root[data-style=\"galassia\"] .a { box-shadow: 0 0 8px var(--accent); }\n"
                + ".style-dot-galassia { box-shadow: 0 0 6px 1px var(--accent); }";
        assertThat(glows(withoutGalassia(galassia))).isEmpty();
        assertThat(glows(withoutGalassia(":root[data-style=\"galassia\"] .a, .b { box-shadow: 0 0 8px var(--accent); }")))
                .as("un gruppo con un selettore di Bento resta guardato").hasSize(1);
        assertThat(glows(withoutGalassia("@media (min-width: 1px) { .b { box-shadow: 0 0 8px var(--accent); } }")))
                .as("anche dentro a un @media").hasSize(1);
    }

    /** Il foglio senza le regole di Galassia: quelle il cui selettore la nomina in ogni sua parte. */
    private static String withoutGalassia(String css) {
        return Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css).replaceAll(rule -> {
            boolean galassia = java.util.Arrays.stream(rule.group(1).split(","))
                    .allMatch(selector -> selector.contains("galassia") || selector.contains("data-style=\"bento\""));
            return galassia ? "" : Matcher.quoteReplacement(rule.group());
        });
    }

    private static List<String> glows(String css) {
        List<String> found = new ArrayList<>();
        Matcher m = SHADOW.matcher(css);
        while (m.find()) {
            for (String layer : layers(m.group(2).replaceAll("\\s+", " ").trim())) {
                if (isGlow(layer)) {
                    found.add(m.group(1) + ": " + layer);
                }
            }
        }
        return found;
    }

    private static boolean isGlow(String layer) {
        // Un gradiente e' un fondo, non un'ombra: il vetro delle barre (--glass-face, 04/11) ha i suoi bianchi nei numeri.
        if (layer.startsWith("inset") || isBlack(layer) || layer.contains("gradient(")) {
            return false;
        }
        String bare = layer.replace("drop-shadow(", "");
        Matcher lengths = LENGTH.matcher(bare);
        List<Double> numbers = new ArrayList<>();
        while (lengths.find()) {
            numbers.add(Double.parseDouble(lengths.group(1)));
        }
        boolean coloured = layer.contains("var(--") || layer.contains("#") || layer.contains("rgb");
        return coloured && numbers.size() >= 3 && numbers.get(2) > 0;
    }

    private static boolean isBlack(String layer) {
        return layer.contains("rgba(0, 0, 0") || layer.contains("rgb(0 0 0") || layer.contains("rgba(0,0,0")
                || layer.contains("#000");
    }

    private static List<String> layers(String value) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        StringBuilder current = new StringBuilder();
        for (char c : value.toCharArray()) {
            if (c == '(') depth++;
            if (c == ')') depth--;
            if (c == ',' && depth == 0) {
                out.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        out.add(current.toString().trim());
        return out;
    }
}
