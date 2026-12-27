package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le spaziature dell'app sono sulla scala degli 8: 4, 8, 16, 24, 32 e cosi' via, e 0 e 1.
 *
 * <p>Luca, 28/10: <i>«Nell'app usa spaziature multiple di 8, sempre le stesse, fai mock prima per vedere se va bene»</i>;
 * dei due mock (A, solo multipli di 8; B, con il 4 per gli spazi fitti) il 29/10 <i>«Implementa B»</i>. Erano 44 misure
 * diverse, da 2 a 132. Ogni margine, imbottitura e {@code gap} scritto in pixel e' sulla scala; restano fuori i negativi,
 * che compensano un bersaglio allargato a 44 su un disegno piu' piccolo (geometria, non spazio), e le misure ricavate
 * da un conto, una per una qui sotto con il perche'. Una nuova eccezione si scrive qui, con il suo perche', o non passa.
 */
class SpacingIsOnTheScaleTest {

    private static final List<Path> SHEETS = List.of(
            Path.of("src/main/resources/static/css/app.css"),
            Path.of("src/main/resources/static/css/checkin.css"),
            Path.of("src/main/resources/static/css/footer.css"),
            Path.of("src/main/resources/static/css/health-sync.css"),
            Path.of("src/main/resources/static/css/landing.css"),
            Path.of("src/main/resources/static/css/live.css"),
            Path.of("src/main/resources/static/css/year-recap.css"));

    /** Le misure fuori scala, ricavate e non scelte: «proprieta': valore», con il perche' accanto. */
    private static final Set<String> RICAVATE = Set.of(
            // La barra in basso: a 32 la campana a 360 punti resta tagliata, a 40 le cinque icone non ci stanno.
            "padding: 8px 34px",
            // Il pallino del colore da 34 nel bersaglio da 44.
            "padding: 5px",
            // Il filo delle tessere delle azioni (02/11): lo spessore del filo della barra in basso, 1,5 come il suo bordo.
            "padding: 1.5px",
            // Le righe dello storico: la cifra nello stesso punto su ogni riga, dalla colonna da 44 (44 + 8, 44 - 8; 88 - 8 = 80 e' in scala),
            // e condividi che tiene il posto della X che manca (44).
            "padding-right: 52px", "padding-right: 36px", "padding-right: 44px",
            // The dishes of the open plan reminder start under its text: the 36 of the icon and the 16 of the gap (10/12).
            "padding-left: 52px",
            // La scatola del carico a 360: «102,5» ci sta solo con 2 per lato.
            "padding-inline: 2px",
            // Il menu laterale largo 280 (12/12): 14 per lato, perche' le voci da 44 e la X stiano a filo della testata.
            "padding: 4px 14px");

    /** Le misure ricavate che valgono in un foglio solo: altrove lo stesso valore e' una scelta, e va sulla scala. */
    private static final Map<Path, Set<String>> SOLO_IN = Map.of(
            // La cornice del telefono della vetrina (08/11): quella di un iPhone, in proporzione allo schermo. A 8 e' un filo,
            // a 16 un telefono di dieci anni fa. Solo nella landing: il 12 e' il fuori scala piu' comune, e in app.css un
            // 12 nuovo deve andare rosso (revisione del 09/11).
            // The track around the chosen answer of the opening (27/12): the buttons are 44 for the finger, and at 4 a side the two
            // rows push «Crea un account» under the first screen of a small phone.
            Path.of("src/main/resources/static/css/landing.css"), Set.of("padding: 12px", "padding: 2px"));

    private static final Pattern DECLARATION = Pattern.compile(
            "(?<![-\\w])((?:margin|padding)(?:-[a-z-]+)?|(?:row-|column-)?gap)\\s*:\\s*([^;{}]+?)\\s*(?:!important)?\\s*(?=[;}])");
    private static final Pattern PX = Pattern.compile("^(-?)(\\d+(?:\\.\\d+)?)px$");

    @Test
    @DisplayName("ogni margine, imbottitura e spazio in pixel e' sulla scala, o e' una delle misure ricavate")
    void everySpacingIsOnTheScale() throws IOException {
        Set<String> off = new TreeSet<>();
        for (Path sheet : SHEETS) {
            List<String> here = new ArrayList<>(offTheScale(Files.readString(sheet, StandardCharsets.UTF_8)));
            Set<String> own = SOLO_IN.getOrDefault(sheet, Set.of());
            assertThat(here).as("una misura ricavata di %s che non c'e' piu' esce anche da qui", sheet).containsAll(own);
            here.removeAll(own);
            off.addAll(here);
        }
        assertThat(off).as("fuori dalla scala degli 8, e non fra le misure ricavate").isSubsetOf(RICAVATE);
        assertThat(RICAVATE).as("una misura ricavata che non c'e' piu' esce anche da qui").isSubsetOf(off);
    }

    /** La guardia vede ogni forma che promette di vedere, e lascia passare quello che deve. */
    @Test
    @DisplayName("la guardia vede i valori fuori scala in ogni proprieta', e lascia passare scala, negativi e calcoli")
    void theGuardSeesEverySpelling() {
        assertThat(offTheScale(".a { padding: 12px; }")).containsExactly("padding: 12px");
        assertThat(offTheScale(".a { margin: 0 6px 16px; }")).containsExactly("margin: 0 6px 16px");
        assertThat(offTheScale(".a { gap: 10px !important; }")).containsExactly("gap: 10px");
        assertThat(offTheScale(".a{row-gap:3px}")).containsExactly("row-gap: 3px");
        assertThat(offTheScale(".a { padding-inline-start: 20px; }")).containsExactly("padding-inline-start: 20px");

        assertThat(offTheScale(".a { padding: 4px 8px 16px 24px; margin: 0 auto; gap: 1px; }")).isEmpty();
        assertThat(offTheScale(".a { margin: -7px -6px; }")).as("i negativi compensano un bersaglio").isEmpty();
        assertThat(offTheScale(".a { padding: calc(14px + var(--x)); margin-top: var(--passo); }")).isEmpty();
        assertThat(offTheScale("/* padding: 13px */ .a { padding: 8px; }")).as("i commenti non contano").isEmpty();
        assertThat(offTheScale(".a { scroll-padding-top: 90px; --gap-x: 3px; }")).as("non sono spaziature").isEmpty();
    }

    private static List<String> offTheScale(String css) {
        List<String> off = new ArrayList<>();
        Matcher m = DECLARATION.matcher(css.replaceAll("(?s)/\\*.*?\\*/", ""));
        while (m.find()) {
            String[] tokens = m.group(2).trim().split("\\s+");
            boolean onScale = true;
            boolean measurable = true;
            for (String token : tokens) {
                if (token.equals("0") || token.equals("auto")) {
                    continue;
                }
                Matcher px = PX.matcher(token);
                if (!px.matches()) {
                    measurable = false;
                    break;
                }
                double n = Double.parseDouble(px.group(2));
                if (!px.group(1).isEmpty() || n < 1.5) {
                    continue;
                }
                if (n != 4 && n % 8 != 0) {
                    onScale = false;
                }
            }
            if (measurable && !onScale) {
                off.add(m.group(1) + ": " + String.join(" ", tokens));
            }
        }
        return off;
    }
}
