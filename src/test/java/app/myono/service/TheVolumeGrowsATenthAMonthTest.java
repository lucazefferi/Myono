package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 01/01, Davide: «se parte con 16 km di corsa il volume deve crescere del massimo 10% al mese, suddiviso in settimane».
 * Counted on the kilometres the athlete sees, not on the factor: at 16 km the third week was written for 21.
 */
class TheVolumeGrowsATenthAMonthTest {

    private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);

    @ParameterizedTest
    @DisplayName("il volume di una settimana di carico non supera di oltre il 10% quello di un mese prima, e alla fine è cresciuto")
    @CsvSource({"16,2", "16,3", "16,4", "30,3", "30,4", "30,5", "50,4"})
    void aTenthAMonth(int km, int runs) {
        List<Double> weeks = weeks(km, runs);
        for (int n = 4; n < weeks.size(); n++) {
            double month = weeks.subList(Math.max(0, n - 6), n - 1).stream().mapToDouble(Double::doubleValue).max().orElseThrow();
            assertThat(weeks.get(n)).as("%d km, %d corse, settimana %d: %s", km, runs, n + 1, weeks)
                    .isLessThanOrEqualTo(month * 1.10 + 0.5);
        }
        double first = weeks.subList(0, 3).stream().mapToDouble(Double::doubleValue).max().orElseThrow();
        double last = weeks.subList(8, 11).stream().mapToDouble(Double::doubleValue).max().orElseThrow();
        assertThat(last).as("cresce davvero: %s", weeks).isGreaterThan(first);
    }

    @ParameterizedTest
    @DisplayName("la settimana parte dai chilometri detti: le ripetute non si sommano sopra")
    @CsvSource({"16,2", "16,3", "30,3", "30,4", "30,5"})
    void fromTheirKilometres(int km, int runs) {
        assertThat(weeks(km, runs).subList(0, 3)).as("%d km, %d corse", km, runs)
                .allSatisfy(week -> assertThat(week).isLessThanOrEqualTo(km * 1.10 + 1));
    }

    private static List<Double> weeks(int km, int runs) {
        return PlanWriter.writeFor(new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(12).minusDays(1), null, runs, Set.of(), Set.of(), BigDecimal.valueOf(km), 360, false), runs).stream()
                .map(week -> week.sessions().stream().filter(one -> one.km() != null).mapToDouble(one -> one.km().doubleValue()).sum())
                .toList();
    }
}
