package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WeightTrend;

/**
 * Il coach guarda indietro sei mesi, come riassunto, e il numero sta in un posto solo.
 *
 * <p>Luca, 03/10: <i>«quindi riga per riga solo -14 +14? riassunto -180 +180?»</i>. Le finestre lunghe
 * erano quattro numeri in quattro classi; ora vengono tutte da {@link LongMemory}, e una riga di
 * ventisei chilometri sostituisce centocinquanta righe di sedute.
 */
class TheLongMemoryIsSixMonthsTest {

    @Test
    @DisplayName("sei mesi sono 180 giorni e 26 settimane, e ogni finestra lunga li legge da LongMemory")
    void everyLongWindowComesFromOnePlace() throws IOException {
        assertThat(LongMemory.DAYS).isEqualTo(180);
        assertThat(LongMemory.WEEKS * 7).isGreaterThanOrEqualTo(LongMemory.DAYS);

        assertThat(source("AthleteEventService"))
                .contains("DAYS_BEHIND = LongMemory.DAYS").contains("DAYS_AHEAD = LongMemory.DAYS");
        assertThat(source("TrainingAfterEffects")).contains("WINDOW_DAYS = LongMemory.WEEKS * 7");
        assertThat(source("AthletePortrait")).contains("sixMonths.render(userId)");
        assertThat(source("SixMonths")).as("il blocco dei sei mesi legge la finestra e la riga dei km da un posto solo")
                .contains("today.minusDays(LongMemory.DAYS)").contains("LongMemory.volumeLine(");
        assertThat(source("WeightLogService")).contains("SIX_MONTHS_DAYS = LongMemory.DAYS");
        assertThat(source("DashboardService"))
                .as("la serie del repository e' chiusa ai due estremi: WEEKS - 1 indietro, piu' questa, fanno WEEKS")
                .contains("LongMemory.WEEKS - 1");
        assertThat(source("ChatService")).contains("sixMonths.render(userId)");
    }

    @Test
    @DisplayName("ventisei settimane di chilometri stanno in una riga, dalla piu' vecchia")
    void theVolumeIsOneLine() {
        List<Double> weeks = IntStream.range(0, LongMemory.WEEKS).mapToObj(i -> 20.0 + i).toList();

        String line = LongMemory.volumeLine(weeks);

        assertThat(line).startsWith("- Weekly km over the last 26 weeks, oldest week first")
                .contains("20, 21, 22").endsWith("45\n");
        assertThat(line.length()).as("circa cento token").isLessThan(220);
        assertThat(LongMemory.volumeLine(List.of())).contains("nothing recorded");
    }

    @Test
    @DisplayName("il peso dice anche quanto si e' mosso in sei mesi, quando c'e' una pesata abbastanza vecchia")
    void theWeightSaysSixMonths() {
        WeightTrend trend = new WeightTrend(LocalDate.of(2026, 10, 3), new BigDecimal("80.0"),
                null, new BigDecimal("-0.8"), new BigDecimal("-3.5"), null, 40);
        StringBuilder text = new StringBuilder();

        WeightTrendPrompt.appendTo(text, trend);

        assertThat(text.toString()).contains("over the last 30 days: -0.8 kg")
                .contains("over the last 180 days: -3.5 kg");
        assertThat(new WeightTrend(LocalDate.of(2026, 10, 3), new BigDecimal("80.0"), null, null, null, 1)
                .overSixMonths()).as("la forma di prima resta valida, senza i sei mesi").isNull();
    }

    private static String source(String service) throws IOException {
        return Files.readString(
                Path.of("src/main/java/app/myono/service/" + service + ".java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
    }
}
