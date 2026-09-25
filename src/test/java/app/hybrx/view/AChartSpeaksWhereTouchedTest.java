package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I grafici di un allenamento: un valore compare dove lo tocchi, e il passo si legge in minuti.
 *
 * <p>Chiesto il 25/09 su due schermate del telefono. La prima aveva tre etichette aperte su tre
 * grafici che nessuno aveva toccato: <i>«queste scritte non devono apparire di default ma solo quando
 * utente clicca un punto»</i>. Con gli eventi di serie di Chart.js un dito che scorre la pagina è un
 * {@code touchmove} su ogni grafico che attraversa, e fuori dal suo disegno un grafico non toglie mai
 * l'ultima etichetta. La seconda diceva «Passo (s/km): 335,57»: <i>«il passo dev'essere min/km non
 * s/km»</i>.
 *
 * <p>Il comportamento si è guardato in Chromium con un dito vero ({@code Input.dispatchTouchEvent}),
 * prima sulla versione rotta: lo scorrimento lasciava aperta l'etichetta del battito e un tocco fuori
 * non la chiudeva. Dopo: niente allo scorrimento, «Passo (min/km): 5:19» al tocco, una sola etichetta
 * alla volta, tacche 0:00, 10:00... Qui restano i fatti del sorgente che lo fanno, perché una prova
 * non ha un browser.
 */
class AChartSpeaksWhereTouchedTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    /** La parte di app.js che disegna i grafici, senza commenti: dal suo titolo al blocco dopo. */
    private static String theChartsCode() throws IOException {
        String script = Files.readString(SCRIPT);
        int title = script.indexOf(" * Activity charts.");
        int next = script.indexOf(" * Voice dictation for the chat");
        assertThat(title).as("il titolo della sezione dei grafici").isNotNegative();
        assertThat(next).as("il titolo della sezione dopo").isGreaterThan(title);
        int from = script.indexOf("(function () {", title);
        int to = script.lastIndexOf("/*", next);
        return script.substring(from, to)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//.*$", "");
    }

    @Test
    @DisplayName("un valore compare a un tocco, non a un dito che scorre la pagina")
    void onlyATapShowsAValue() throws IOException {
        assertThat(theChartsCode()).containsPattern("events:\\s*\\[\\s*'click'\\s*\\]");
    }

    @Test
    @DisplayName("un tocco altrove chiude il valore aperto: uno alla volta")
    void aTapElsewhereClosesIt() throws IOException {
        String code = theChartsCode();

        assertThat(code).contains("document.addEventListener('click'");
        assertThat(code).contains("canvas !== event.target");
        assertThat(code).contains("chart.setActiveElements([])");
        assertThat(code).contains("chart.tooltip.setActiveElements([]");
    }

    @Test
    @DisplayName("il passo si legge in minuti e secondi, sull'asse e sul punto toccato")
    void thePaceReadsInMinutes() throws IOException {
        String code = theChartsCode();

        Matcher pace = Pattern.compile("\\{[^}]*metric:\\s*'pace_s_km'[^}]*}").matcher(code);
        assertThat(pace.find()).as("la riga del passo").isTrue();
        assertThat(pace.group()).contains("minutes: true");
        assertThat(code).as("le tacche dell'asse").contains("callback: asRead");
        assertThat(code).as("l'etichetta del punto toccato").contains("${asRead(item.parsed.y)}");
        assertThat(code).as("un passo al minuto, non a 500 secondi, e il tetto delle tacche che stepSize toglie")
                .contains("stepSize: 60, maxTicksLimit: 11");
    }

    @Test
    @DisplayName("il nome del grafico dice min/km, in tutte e due le lingue")
    void theNameSaysMinutes() throws IOException {
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            String pace = Files.readAllLines(Path.of("src/main/resources", bundle)).stream()
                    .filter(line -> line.startsWith("activity.chart.pace="))
                    .findFirst().orElseThrow();
            assertThat(pace).as(bundle).contains("(min/km)").doesNotContain("s/km)");
        }
    }
}
