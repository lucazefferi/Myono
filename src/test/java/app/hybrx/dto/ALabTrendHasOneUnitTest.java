package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'andamento di un esame (25/10): i prelievi nell'unità dell'ultimo, sul tempo vero, con la fascia del riferimento che
 * non schiaccia la curva.
 */
class ALabTrendHasOneUnitTest {

    private static LabReading reading(String value, String unit, LocalDate on) {
        return new LabReading(UUID.randomUUID(), on, null, new LabLine("glucose", "Glicemia", new BigDecimal(value),
                unit, new BigDecimal("70"), new BigDecimal("100")));
    }

    @Test
    @DisplayName("un prelievo in un'altra unità resta fuori dalla curva, e si conta")
    void anotherUnitStaysOffTheCurve() {
        LabTrendView trend = LabTrendView.of(List.of(
                reading("92", "mg/dL", LocalDate.of(2026, 10, 21)),
                reading("4.9", "mmol/L", LocalDate.of(2026, 6, 12)),
                reading("88", "MG/DL ", LocalDate.of(2026, 3, 15))));
        assertThat(trend.readings()).extracting(r -> r.line().value().toPlainString()).containsExactly("88", "92");
        assertThat(trend.others()).isEqualTo(1);
        assertThat(trend.isUp()).isTrue();
        assertThat(trend.deltaLabel(Locale.ITALIAN)).isEqualTo("+4");
    }

    @Test
    @DisplayName("i punti cadono sul tempo vero, e la fascia sta dentro al grafico")
    void theDotsFallOnTheCalendar() {
        LabTrendView trend = LabTrendView.of(List.of(
                reading("92", "mg/dL", LocalDate.of(2026, 12, 31)),
                reading("90", "mg/dL", LocalDate.of(2026, 1, 11)),
                reading("88", "mg/dL", LocalDate.of(2026, 1, 1))));
        List<LabTrendView.Dot> dots = trend.dots();
        assertThat(dots.get(0).x()).isEqualTo(36.0);
        assertThat(dots.get(2).x()).isEqualTo(300.0);
        assertThat(dots.get(1).x()).as("dieci giorni su un anno: vicino al primo").isLessThan(45.0);
        assertThat(trend.bandTop()).isNotNull().isGreaterThanOrEqualTo(14.0);
        assertThat(trend.bandTop() + trend.bandHeight()).isLessThanOrEqualTo(96.0);
        assertThat(trend.path()).startsWith("M");
    }

    @Test
    @DisplayName("un estremo lontano dai valori non allarga la scala: la ferritina fino a 400 con i valori sotto 70")
    void aFarEdgeDoesNotFlattenTheCurve() {
        List<LabReading> ferritin = List.of(
                new LabReading(UUID.randomUUID(), LocalDate.of(2026, 10, 21), null, new LabLine("ferritin", "Ferritina",
                        new BigDecimal("28"), "ng/mL", new BigDecimal("30"), new BigDecimal("400"))),
                new LabReading(UUID.randomUUID(), LocalDate.of(2026, 3, 15), null, new LabLine("ferritin", "Ferritina",
                        new BigDecimal("62"), "ng/mL", new BigDecimal("30"), new BigDecimal("400"))));
        LabTrendView trend = LabTrendView.of(ferritin);
        double top = trend.grid(Locale.ITALIAN).get(0).y();
        assertThat(trend.grid(Locale.ITALIAN).get(0).label()).as("la cima vicino ai valori, non a 400")
                .isEqualTo("66,3");
        assertThat(trend.highEdgeY()).as("400 non è nel grafico").isNull();
        assertThat(trend.lowEdgeY()).as("30 sì").isNotNull();
        assertThat(trend.lastDot().out()).isTrue();
        assertThat(top).isEqualTo(14.0);
    }
}
