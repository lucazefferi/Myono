package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.controller.TelemetryRestController;
import app.myono.model.TelemetryMetric;

/**
 * I grafici della pagina di un allenamento, lo script che li disegna e l'API che li serve dicono
 * la stessa cosa.
 *
 * <p>Tre posti per un grafico, e ognuno fallisce in silenzio: una tela senza la sua riga nello
 * script resta una tela vuota, una riga senza la sua tela non disegna niente, un codice che
 * {@link TelemetryMetric} non conosce l'API lo scarta senza dirlo, e oltre
 * {@link TelemetryRestController#MAX_METRICS} l'ultima serie non arriva. Nato con potenza e cadenza
 * (24/09), il quarto e il quinto grafico: <i>«potenza e cadenza implementa»</i>. Fatti del sorgente,
 * letti dal sorgente; il disegno vero si guarda (skill {@code controllo-ui}).
 */
class EveryChartOnTheWorkoutPageIsServedTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/fragments/activity-charts.html");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    /**
     * Una riga {@code { canvas: 'chart-x', metric: 'y', ... }} dello script. Una riga scritta in un
     * altro ordine non la vede, e la tela resta senza riga: la prima prova qui sotto va rossa.
     */
    private static final Pattern ROW =
            Pattern.compile("\\{\\s*canvas:\\s*'([\\w-]+)',\\s*metric:\\s*'(\\w+)'");

    /** Le righe dello script, tela per metrica. */
    private static Map<String, String> chartsInTheScript() throws IOException {
        Matcher row = ROW.matcher(Files.readString(SCRIPT));
        Map<String, String> charts = new LinkedHashMap<>();
        while (row.find()) {
            charts.put(row.group(1), row.group(2));
        }
        return charts;
    }

    /** Le tele della pagina, fuori dai commenti di Thymeleaf. */
    private static Set<String> canvasesOnThePage() throws IOException {
        String page = Files.readString(PAGE).replaceAll("(?s)<!--.*?-->", "");
        Matcher canvas = Pattern.compile("<canvas\\b[^>]*\\bid=\"([\\w-]+)\"").matcher(page);
        Set<String> ids = new LinkedHashSet<>();
        while (canvas.find()) {
            ids.add(canvas.group(1));
        }
        return ids;
    }

    @Test
    @DisplayName("ogni tela ha la sua riga nello script, e ogni riga la sua tela")
    void theCanvasesAndTheScriptAgree() throws IOException {
        assertThat(chartsInTheScript().keySet()).containsExactlyInAnyOrderElementsOf(canvasesOnThePage());
    }

    @Test
    @DisplayName("ogni metrica che lo script chiede l'API la conosce, e le serve tutte in una richiesta")
    void everyMetricIsServed() throws IOException {
        Map<String, String> charts = chartsInTheScript();

        assertThat(charts.values()).allSatisfy(code ->
                assertThat(TelemetryMetric.fromCode(code)).as(code).isPresent());
        assertThat(charts).hasSizeLessThanOrEqualTo(TelemetryRestController.MAX_METRICS);
    }

    /** Il nome del grafico lo scrive la pagina, nella sua lingua: prima era «power_w (W)». */
    @Test
    @DisplayName("ogni tela porta il nome del suo grafico")
    void everyCanvasIsNamed() throws IOException {
        String page = Files.readString(PAGE).replaceAll("(?s)<!--.*?-->", "");
        Matcher canvas = Pattern.compile("<canvas\\b[^>]*>").matcher(page);
        int seen = 0;
        while (canvas.find()) {
            seen++;
            assertThat(canvas.group()).contains("th:attr=\"data-label=#{activity.chart.");
        }
        assertThat(seen).isEqualTo(canvasesOnThePage().size());
    }

    @Test
    @DisplayName("potenza e cadenza ci sono")
    void powerAndCadenceAreDrawn() throws IOException {
        assertThat(chartsInTheScript().values())
                .contains(TelemetryMetric.POWER.column(), TelemetryMetric.CADENCE.column());
    }

    @Test
    @DisplayName("la guardia vede le righe con e senza spazi, e non una scritta in un altro ordine")
    void theGuardSeesTheRows() {
        assertThat(ROW.matcher("{ canvas: 'chart-hr', metric: 'hr', color: '#fff' }").find()).isTrue();
        assertThat(ROW.matcher("{canvas:'chart-power',metric:'power_w'}").find()).isTrue();
        assertThat(ROW.matcher("{ metric: 'hr', canvas: 'chart-hr' }").find()).isFalse();
    }
}
