package app.myono.view;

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

    /**
     * Dal 22/11 il dito tenuto e spostato di lato aggiorna il valore (Davide, la regola dei grafici), e lo scorrimento resta
     * muto in un altro modo: il canvas lascia la verticale alla pagina ({@code touch-action: pan-y}), il browser manda
     * {@code pointercancel} quando il dito scorre, e senza uno spostamento di lato il valore se ne va.
     */
    @Test
    @DisplayName("il dito di lato aggiorna il valore, un dito che scorre la pagina non lo lascia")
    void onlyATapShowsAValue() throws IOException {
        String code = theChartsCode();
        assertThat(code).containsPattern("events:\\s*\\[\\s*'pointerdown',\\s*'pointermove',\\s*'click'\\s*\\]");
        assertThat(code).contains("canvas.addEventListener('pointercancel'").contains("!start.side");
        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css")))
                .contains(".chart-box canvas { touch-action: pan-y; }");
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
    }

    /**
     * La scala segue la corsa: mezzo minuto sotto il passo più veloce e sopra il più lento, sul mezzo
     * minuto, il veloce in alto, e tacche tonde. I due esempi di Luca - 4:00-6:00 su 3:30-6:30,
     * 6:00-7:00 su 5:30-7:30 - si sono letti dal grafico vero in Chromium; qui i pezzi che li fanno.
     */
    @Test
    @DisplayName("l'asse del passo va da mezzo minuto sotto il minimo a mezzo minuto sopra il massimo")
    void thePaceAxisFollowsTheRun() throws IOException {
        String code = theChartsCode();

        assertThat(code).contains("y: config.minutes");
        assertThat(code).contains("reverse: true");
        assertThat(code).contains("Math.floor((Math.min(...moving) - 30) / 30) * 30");
        assertThat(code).contains("Math.ceil((Math.max(...moving) + 30) / 30) * 30");
        assertThat(code).as("tacche tonde: le sceglie lo script, non Chart.js").contains("afterBuildTicks");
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
