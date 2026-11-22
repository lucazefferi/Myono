package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.WeightChart.Range;

/**
 * Il grafico del peso dal 22/11: periodi, medie, fascia, i puntini a 30 giorni, ogni punto al suo giorno (Davide, con lo
 * screenshot del suo peso a punte; DECISIONI 2026-11-22 (7)).
 */
class WeightChartTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 22);

    private static WeightChart.Reading at(int daysAgo, String kg) {
        return new WeightChart.Reading(TODAY.minusDays(daysAgo), new BigDecimal(kg));
    }

    /** Una pesata al giorno per {@code days} giorni, che oscilla di ±0,6 attorno a {@code base}. */
    private static List<WeightChart.Reading> everyDay(int days, double base) {
        List<WeightChart.Reading> list = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            list.add(at(i, String.format(Locale.ROOT, "%.1f", base + (i % 2 == 0 ? 0.6 : -0.6))));
        }
        return list;
    }

    private static double x(WeightChart.Point point) {
        return Double.parseDouble(point.x());
    }

    @Test
    @DisplayName("a 30 giorni la linea e' la media dei 7 giorni, i puntini sono le pesate, e il dito trova la pesata")
    void thirtyDaysAreTheWeeklyMeanAndTheReadings() {
        WeightChart chart = WeightChart.of(Range.D30, everyDay(36, 80.0), null, TODAY);

        assertThat(chart.grain()).isEqualTo(WeightChart.Grain.MEAN7);
        assertThat(chart.readings()).as("le pesate dei 30 giorni, non quelle lette per la prima media").hasSize(30);
        assertThat(chart.band()).startsWith("M ").endsWith(" Z");
        WeightChart.Point last = chart.points().get(chart.points().size() - 1);
        assertThat(last.reading()).isEqualByComparingTo("80.6");
        assertThat(last.count()).as("la media dei sette giorni fino a oggi").isEqualTo(7);
        assertThat(last.mean()).as("quattro a 80,6 e tre a 79,4").isEqualByComparingTo("80.1");
        assertThat(last.low()).isEqualByComparingTo("79.4");
        assertThat(last.high()).isEqualByComparingTo("80.6");
        WeightChart.Point first = chart.points().get(0);
        assertThat(first.count()).as("anche il primo giorno disegnato ha la sua settimana, letta apposta").isEqualTo(7);
    }

    @Test
    @DisplayName("a 90 giorni niente puntini (Davide: «il peso solo a 30 giorni»), la media e la fascia restano")
    void ninetyDaysHaveNoReadings() {
        WeightChart chart = WeightChart.of(Range.D90, everyDay(96, 80.0), null, TODAY);

        assertThat(chart.readings()).isEmpty();
        assertThat(chart.line()).isNotEmpty();
        assertThat(chart.band()).isNotEmpty();
        assertThat(chart.points()).hasSize(90);
    }

    @Test
    @DisplayName("a 180 giorni un punto per settimana, la media delle sue pesate, con la piu' bassa e la piu' alta")
    void hundredEightyDaysAreWeeks() {
        WeightChart chart = WeightChart.of(Range.D180, everyDay(180, 80.0), null, TODAY);

        assertThat(chart.grain()).isEqualTo(WeightChart.Grain.WEEK);
        assertThat(chart.points()).hasSize(26);
        assertThat(chart.points()).allSatisfy(p -> assertThat(p.reading()).isNull());
        WeightChart.Point week = chart.points().get(chart.points().size() - 1);
        assertThat(week.count()).isEqualTo(7);
        assertThat(week.low()).isEqualByComparingTo("79.4");
        assertThat(week.high()).isEqualByComparingTo("80.6");
    }

    /** Revisione del 22/11: la settimana stava al giorno medio delle sue pesate, e «settimana del 16 nov» iniziava il 10. */
    @Test
    @DisplayName("una settimana si dice dal suo primo giorno e sta a meta' dei suoi sette giorni")
    void aWeekIsNamedByItsFirstDay() {
        WeightChart chart = WeightChart.of(Range.D180, List.of(at(8, "80.0"), at(1, "80.4"), at(0, "80.2")), null, TODAY);

        List<WeightChart.Point> p = chart.points();
        assertThat(p).hasSize(2);
        assertThat(p.get(1).day()).as("dal 16 al 22").isEqualTo(TODAY.minusDays(6));
        assertThat(p.get(0).day()).isEqualTo(TODAY.minusDays(13));
        double oneDay = (Double.parseDouble(chart.gridRight()) - Double.parseDouble(chart.gridLeft())) / 179;
        assertThat(x(p.get(1)) - x(p.get(0))).isCloseTo(7 * oneDay, org.assertj.core.data.Offset.offset(0.05));
        WeightChart.Point first = WeightChart.of(Range.D180, everyDay(180, 80.0), null, TODAY).points().get(0);
        assertThat(first.day()).as("la settimana tagliata dal periodo si dice dal primo giorno del periodo")
                .isEqualTo(TODAY.minusDays(179));
    }

    @Test
    @DisplayName("tutto: un punto per mese; con poche settimane di pesate uno per settimana, con pochi giorni la media dei 7")
    void allIsMonthsUnlessThereIsLittle() {
        assertThat(WeightChart.of(Range.ALL, everyDay(400, 80.0), null, TODAY).grain()).isEqualTo(WeightChart.Grain.MONTH);
        assertThat(WeightChart.of(Range.ALL, everyDay(120, 80.0), null, TODAY).grain()).isEqualTo(WeightChart.Grain.WEEK);
        assertThat(WeightChart.of(Range.ALL, everyDay(20, 80.0), null, TODAY).grain()).isEqualTo(WeightChart.Grain.MEAN7);
    }

    /** Il difetto del 22/11: le pesate una accanto all'altra anche dove fra due c'erano cinque giorni. */
    @Test
    @DisplayName("ogni punto sta al suo giorno: cinque giorni vuoti sono cinque giorni di spazio")
    void aPointStandsOnItsDay() {
        WeightChart chart = WeightChart.of(Range.D30, List.of(at(10, "80.0"), at(9, "80.0"), at(4, "80.0")), null, TODAY);

        List<WeightChart.Point> p = chart.points();
        double oneDay = x(p.get(1)) - x(p.get(0));
        assertThat(x(p.get(2)) - x(p.get(1))).isCloseTo(5 * oneDay, org.assertj.core.data.Offset.offset(0.05));
    }

    @Test
    @DisplayName("mezzo chilo non diventa un crollo: l'asse non e' mai piu' stretto di otto chili")
    void halfAKiloIsNotACrash() {
        WeightChart chart = WeightChart.of(Range.D30, List.of(at(2, "80.0"), at(1, "80.5"), at(0, "80.0")), null, TODAY);

        List<WeightChart.Grid> grid = chart.grid();
        BigDecimal top = grid.get(0).kg();
        BigDecimal bottom = grid.get(grid.size() - 1).kg();
        assertThat(top.subtract(bottom)).isGreaterThanOrEqualTo(new BigDecimal("8"));
        assertThat(grid).as("una riga ogni due chili").extracting(g -> g.kg().remainder(BigDecimal.TWO).signum()).containsOnly(0);
    }

    @Test
    @DisplayName("l'asse segue i valori del periodo: un anno da 86 a 80 sta tutto nel disegno")
    void theAxisFollowsThePeriod() {
        List<WeightChart.Reading> year = new ArrayList<>();
        for (int i = 360; i >= 0; i--) {
            year.add(at(i, String.format(Locale.ROOT, "%.1f", 80.0 + 6.0 * i / 360)));
        }
        List<WeightChart.Grid> grid = WeightChart.of(Range.ALL, year, null, TODAY).grid();

        assertThat(grid.get(0).kg()).isGreaterThanOrEqualTo(new BigDecimal("86"));
        assertThat(grid.get(grid.size() - 1).kg()).isLessThanOrEqualTo(new BigDecimal("80"));
    }

    @Test
    @DisplayName("l'obiettivo vicino entra nell'asse; lontano no, e la riga verde non c'e'")
    void theTargetIsDrawnWhenItIsNear() {
        List<WeightChart.Reading> readings = everyDay(30, 82.0);

        assertThat(WeightChart.of(Range.D30, readings, new BigDecimal("80"), TODAY).hasTarget()).isTrue();
        assertThat(WeightChart.of(Range.D30, readings, new BigDecimal("70"), TODAY).hasTarget()).isFalse();
    }

    @Test
    @DisplayName("le coordinate usano il punto, qualunque sia la lingua di chi guarda")
    void coordinatesUseADot() {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.ITALY);
        try {
            WeightChart chart = WeightChart.of(Range.D30, everyDay(10, 80.0), null, TODAY);
            assertThat(chart.points()).allSatisfy(p -> assertThat(p.x()).doesNotContain(","));
            assertThat(chart.line()).doesNotContain(",");
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    @DisplayName("l'etichetta dell'asse si scrive nella lingua di chi guarda")
    void theLabelIsLocalised() {
        WeightChart.Grid grid = new WeightChart.Grid(new BigDecimal("77.5"), "10.00");
        assertThat(grid.kgLabel(Locale.ITALIAN)).isEqualTo("77,5");
        assertThat(grid.kgLabel(Locale.ENGLISH)).isEqualTo("77.5");
    }

    @Test
    @DisplayName("nessuna pesata nel periodo: nessun punto, nessuna linea")
    void nothingToDraw() {
        WeightChart chart = WeightChart.of(Range.D30, List.of(at(60, "80.0")), null, TODAY);

        assertThat(chart.isEmpty()).isTrue();
        assertThat(chart.line()).isEmpty();
    }

    @Test
    @DisplayName("un periodo che non esiste e' 30 giorni")
    void anUnknownPeriodIsThirtyDays() {
        assertThat(Range.from("abc")).isEqualTo(Range.D30);
        assertThat(Range.from(null)).isEqualTo(Range.D30);
        assertThat(Range.from("all")).isEqualTo(Range.ALL);
    }
}
