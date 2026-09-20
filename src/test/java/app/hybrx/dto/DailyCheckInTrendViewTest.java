package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SorenessArea;

class DailyCheckInTrendViewTest {

    @Test
    @DisplayName("five directed series share real dates without inventing a composite score")
    void buildsFiveSeparateDateScaledSeries() {
        LocalDate end = LocalDate.of(2026, 8, 28);
        DailyCheckInView first = checkUp(
                end.minusDays(6), 1, 5, 2, 4, 2, Set.of());
        DailyCheckInView last = checkUp(
                end, 5, 1, 3, 2, 5, Set.of(SorenessArea.LEGS, SorenessArea.SHOULDERS));

        DailyCheckInTrendView trend = DailyCheckInTrendView.of(
                7, end, List.of(last, first));

        assertThat(trend.days()).isEqualTo(7);
        assertThat(trend.startDate()).isEqualTo(end.minusDays(6));
        assertThat(trend.series()).hasSize(5);
        assertThat(trend.series())
                .extracting(series -> series.metric().cssName())
                .containsExactly("sleep", "fatigue", "soreness", "stress", "motivation");
        assertThat(trend.series()).allSatisfy(series -> {
            assertThat(series.points()).hasSize(2);
            // Una curva e non una spezzata: "tutti i grafici periodizzati in app devono avere
            // andamento tangenziale curvo". Che non inventi valori fra due risposte lo tiene fermo
            // SmoothPathTest; qui basta che il grafico la usi davvero.
            assertThat(series.path()).startsWith("M ").contains(" C ");
            assertThat(series.points().get(0).x()).isLessThan(series.points().get(1).x());
        });

        var sleep = trend.series().get(0);
        assertThat(sleep.points().get(0).y())
                .as("a better value is visually higher without reversing the stored 1–5 value")
                .isGreaterThan(sleep.points().get(1).y());

        var doms = trend.series().get(2).latest();
        assertThat(doms.sorenessAreas())
                .containsExactlyInAnyOrder(SorenessArea.LEGS, SorenessArea.SHOULDERS);
    }

    private static DailyCheckInView checkUp(
            LocalDate day,
            int sleep,
            int fatigue,
            int soreness,
            int stress,
            int motivation,
            Set<SorenessArea> areas) {
        Instant timestamp = Instant.parse("2026-08-28T05:00:00Z");
        return new DailyCheckInView(
                day,
                sleep,
                fatigue,
                soreness,
                stress,
                motivation,
                areas,
                null,
                timestamp,
                timestamp);
    }
}
