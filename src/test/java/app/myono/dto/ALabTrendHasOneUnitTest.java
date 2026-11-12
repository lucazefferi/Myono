package app.myono.dto;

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
    @DisplayName("un prelievo in un'altra unità si converte e va sulla curva; uno che non si sa convertire resta nell'elenco")
    void anotherUnitIsConvertedOrListed() {
        LabTrendView trend = LabTrendView.of(List.of(
                reading("92", "mg/dL", LocalDate.of(2026, 10, 21)),
                reading("4.9", "mmol/L", LocalDate.of(2026, 6, 12)),
                reading("88", "MG/DL ", LocalDate.of(2026, 3, 15)),
                reading("5", "%", LocalDate.of(2026, 1, 10))));
        assertThat(trend.points()).extracting(p -> p.value().stripTrailingZeros().toPlainString())
                .as("4,9 mmol/L sono 88,28 mg/dL").containsExactly("88", "88.28", "92");
        assertThat(trend.samples()).as("nella stessa unità, dal più recente").hasSize(2);
        assertThat(trend.converted()).as("convertiti, in una scheda sola").hasSize(1);
        assertThat(trend.converted().get(0).convertedLabel(Locale.ITALIAN)).isEqualTo("88,28");
        assertThat(trend.apart()).as("a parte, con il suo numero").hasSize(1);
        assertThat(trend.apart().get(0).kind()).isEqualTo(LabTrendView.Kind.OTHER_UNIT);
        assertThat(trend.apart().get(0).converted()).isNull();
        assertThat(trend.isUp()).isTrue();
        assertThat(trend.deltaLabel(Locale.ITALIAN)).isEqualTo("+3,72");
    }

    private static LabReading hemoglobin(String value, String unit, LocalDate on, String low, String high) {
        return new LabReading(UUID.randomUUID(), on, null, new LabLine("hemoglobin", "Emoglobina", new BigDecimal(value),
                unit, low == null ? null : new BigDecimal(low), high == null ? null : new BigDecimal(high)));
    }

    @Test
    @DisplayName("l'emoglobina delle urine sulla curva del sangue: niente 15700 mg/dl, il valore che non torna va a parte")
    void aValueThatDoesNotFitStaysApart() {
        // Il caso visto il 25/10: l'ultimo prelievo era l'emoglobina delle urine (0,06 mg/dl), e la curva convertiva
        // nella sua unità tutte quelle del sangue - 15,7 g/dl diventava 15700, e la differenza «−15699,94».
        LabTrendView trend = LabTrendView.of(List.of(
                hemoglobin("0.06", "mg/dl", LocalDate.of(2026, 10, 25), null, null),
                hemoglobin("15.2", "g/dl", LocalDate.of(2026, 9, 29), "13", "17"),
                hemoglobin("15.7", "g/dl", LocalDate.of(2025, 5, 26), "13", "17")));
        assertThat(trend.unit()).as("l'unità dei più, non dell'ultimo").isEqualTo("g/dl");
        assertThat(trend.points()).extracting(p -> p.value().stripTrailingZeros().toPlainString())
                .containsExactly("15.7", "15.2");
        assertThat(trend.apart()).hasSize(1);
        assertThat(trend.apart().get(0).kind()).isEqualTo(LabTrendView.Kind.DOES_NOT_FIT);
        assertThat(trend.deltaLabel(Locale.ITALIAN)).isEqualTo("−0,5");
        assertThat(trend.reference().value()).isEqualByComparingTo("15.2");
    }

    @Test
    @DisplayName("la curva sta nell'unità dei più, e la fascia è quella di un referto in quell'unità")
    void theCurveTakesTheUnitOfMost() {
        LabTrendView trend = LabTrendView.of(List.of(
                new LabReading(UUID.randomUUID(), LocalDate.of(2026, 9, 29), null, new LabLine("testosterone",
                        "Testosterone", new BigDecimal("14.11"), "nmol/L", new BigDecimal("1.63"), new BigDecimal("34"))),
                new LabReading(UUID.randomUUID(), LocalDate.of(2026, 6, 1), null, new LabLine("testosterone",
                        "Testosterone", new BigDecimal("3.61"), "ng/mL", new BigDecimal("2.8"), new BigDecimal("8"))),
                new LabReading(UUID.randomUUID(), LocalDate.of(2026, 1, 10), null, new LabLine("testosterone",
                        "Testosterone", new BigDecimal("4.2"), "ng/mL", new BigDecimal("2.8"), new BigDecimal("8")))));
        assertThat(trend.unit()).isEqualTo("ng/mL");
        assertThat(trend.samples()).hasSize(2);
        assertThat(trend.converted()).hasSize(1);
        assertThat(trend.converted().get(0).convertedLabel(Locale.ITALIAN)).isEqualTo("4,07");
        assertThat(trend.reference().refHigh()).as("la fascia in ng/mL, non quella in nmol/L")
                .isEqualByComparingTo("8");
        assertThat(trend.nowLabel(Locale.ITALIAN)).isEqualTo("4,07");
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
