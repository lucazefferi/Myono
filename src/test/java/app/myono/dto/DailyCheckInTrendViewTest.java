package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SorenessArea;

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
            assertThat(series.checkUps().line()).startsWith("M ").contains(" C ");
            assertThat(Double.parseDouble(series.points().get(0).x()))
                    .isLessThan(Double.parseDouble(series.points().get(1).x()));
        });

        var sleep = trend.series().get(0);
        assertThat(Double.parseDouble(sleep.points().get(0).y()))
                .as("a better value is visually higher without reversing the stored 1–5 value")
                .isGreaterThan(Double.parseDouble(sleep.points().get(1).y()));

        var doms = trend.series().get(2).latest();
        assertThat(doms.sorenessAreas())
                .containsExactlyInAnyOrder(SorenessArea.LEGS, SorenessArea.SHOULDERS);
    }

    /** Un check-up al giorno per {@code days} giorni, il sonno che alterna 2 e 4. */
    private static List<DailyCheckInView> everyDay(LocalDate end, int days) {
        List<DailyCheckInView> rows = new java.util.ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            rows.add(checkUp(end.minusDays(i), i % 2 == 0 ? 4 : 2, 3, 2, 2, 4, Set.of()));
        }
        return rows;
    }

    /** 22/11, Davide: «Troppi valori, diventa un grafico tutto a punte». */
    @Test
    @DisplayName("a 30 giorni la linea e' la media dei 7 giorni con la fascia e i check-up come puntini; a 7 la linea dei giorni sulla stessa fascia")
    void thirtyDaysAreTheWeeklyMean() {
        LocalDate end = LocalDate.of(2026, 11, 22);
        DailyCheckInTrendView month = DailyCheckInTrendView.of(30, end, everyDay(end, 36));
        var sleep = month.series().get(0);

        assertThat(month.grain()).isEqualTo(DailyCheckInTrendView.Grain.MEAN7);
        assertThat(sleep.checkUps().band()).startsWith("M ").endsWith(" Z");
        assertThat(sleep.checkUps().dots()).hasSize(30);
        var last = sleep.points().get(sleep.points().size() - 1);
        assertThat(last.value()).isEqualTo(4);
        assertThat(last.mean()).as("quattro 4 e tre 2 nei sette giorni").isEqualByComparingTo("3.1");

        var week = DailyCheckInTrendView.of(7, end, everyDay(end, 7)).series().get(0);
        assertThat(week.checkUps().band()).as("01/01, Davide: «Perché questo non ha le aree colorate?»").startsWith("M ").endsWith(" Z");
        assertThat(week.last().cy()).as("la linea passa dal voto del giorno, 4, non dalla media").isEqualTo("32.00");
        var whole = DailyCheckInTrendView.of(7, end, everyDay(end, 36)).series().get(0);
        assertThat(whole.checkUps().band()).as("la fascia del primo giorno conosce i sei prima").isNotEqualTo(week.checkUps().band());
        assertThat(week.checkUps().dots()).hasSize(7);
    }

    @Test
    @DisplayName("a 7 giorni la fascia e' ondulata anche in alto, e non copia la linea")
    void theBandOfSevenDaysHasItsOwnShape() {
        LocalDate end = LocalDate.of(2026, 11, 22);
        // The same seven votes twice: every seven days have the same mean and the same spread, and the band never meets the scale's end.
        int[] votes = {2, 3, 3, 3, 2, 2, 2};
        var rows = new java.util.ArrayList<DailyCheckInView>();
        for (int i = 0; i < 14; i++) {
            rows.add(checkUp(end.minusDays(13L - i), votes[i % 7], 3, 2, 2, 4, Set.of()));
        }

        var sleep = DailyCheckInTrendView.of(7, end, rows).series().get(0);
        List<Double> top = tops(sleep.checkUps().band(), 7);
        List<Double> gaps = new java.util.ArrayList<>();
        for (int i = 0; i < votes.length; i++) {
            gaps.add(Double.parseDouble(sleep.points().get(i).y()) - top.get(i));
        }

        assertThat(range(top)).as("Davide: «Area deve esser ondulata anche in alto»").isGreaterThan(5);
        assertThat(range(gaps)).as("e poi: «Non deve copiarla uguale»").isGreaterThan(5);
    }

    private static double range(List<Double> numbers) {
        return java.util.Collections.max(numbers) - java.util.Collections.min(numbers);
    }

    /** The height of the upper edge of a band at each of its first {@code points} points. */
    private static List<Double> tops(String band, int points) {
        List<Double> ys = new java.util.ArrayList<>();
        String[] arcs = band.substring(2, band.indexOf(" L ")).split(" C ");
        for (int i = 0; i < points; i++) {
            String[] numbers = arcs[i].trim().split("[ ,]+");
            ys.add(Double.parseDouble(numbers[numbers.length - 1]));
        }
        return ys;
    }

    @Test
    @DisplayName("a 90 giorni la media di ogni settimana, senza puntini, con il voto piu' basso e il piu' alto")
    void ninetyDaysAreWeeks() {
        LocalDate end = LocalDate.of(2026, 11, 22);
        var sleep = DailyCheckInTrendView.of(90, end, everyDay(end, 90)).series().get(0);

        assertThat(sleep.points()).hasSize(13);
        assertThat(sleep.checkUps().dots()).isEmpty();
        assertThat(sleep.points()).allSatisfy(p -> {
            assertThat(p.low()).isEqualTo(2);
            assertThat(p.high()).isEqualTo(4);
        });
    }

    /** 22/11, Davide: il sonno rilevato dall'orologio sul grafico della qualita' del sonno, nel colore di dettaglio. */
    @Test
    @DisplayName("la qualita' del sonno porta le ore rilevate, solo lei e solo se nel periodo ce ne sono")
    void sleepQualityCarriesTheMeasuredNights() {
        LocalDate end = LocalDate.of(2026, 11, 22);
        List<app.myono.dto.HealthSleepView> nights = List.of(
                new app.myono.dto.HealthSleepView("HEALTHKIT", end.minusDays(1), "Europe/Rome", 420),
                new app.myono.dto.HealthSleepView("HEALTHKIT", end, "Europe/Rome", 440));
        DailyCheckInTrendView trend = DailyCheckInTrendView.of(7, end, everyDay(end, 7), nights);

        var sleep = trend.series().get(0);
        assertThat(sleep.hasDetected()).isTrue();
        assertThat(sleep.lastNightLabel()).isEqualTo("7h 20m");
        assertThat(sleep.points().get(sleep.points().size() - 1).minutesLabel()).isEqualTo("7h 20m");
        assertThat(trend.series().subList(1, 5)).noneMatch(DailyCheckInTrendView.Series::hasDetected);

        var none = DailyCheckInTrendView.of(7, end, everyDay(end, 7),
                List.of(new app.myono.dto.HealthSleepView("HEALTHKIT", end.minusDays(40), "Europe/Rome", 420)));
        assertThat(none.series().get(0).hasDetected()).as("una notte fuori dal periodo non disegna niente").isFalse();
    }

    /** 01/01, Davide: «voglio che la stanchezza sia fatto con le due linee». */
    @Test
    @DisplayName("la stanchezza porta la stima di Myono, sulla stessa scala dei voti")
    void tirednessCarriesTheEstimate() {
        LocalDate end = LocalDate.of(2026, 11, 22);
        var trend = DailyCheckInTrendView.of(30, end, everyDay(end, 36), List.of(), java.util.Map.of(end.minusDays(1), 20, end, 30));

        var tiredness = trend.series().get(1);
        assertThat(tiredness.estimated()).isTrue();
        assertThat(tiredness.lastNight()).isEqualTo(30);
        assertThat(tiredness.meanNight()).isEqualTo(25);
        assertThat(tiredness.detected().band()).isNotEmpty();
        assertThat(tiredness.points().get(tiredness.points().size() - 1).y2()).as("3 su 5 sta a metà").isEqualTo("50.00");
        assertThat(trend.series().get(0).hasDetected()).isFalse();
        assertThat(trend.series().subList(2, 5)).noneMatch(DailyCheckInTrendView.Series::hasDetected);
    }

    /** Revisione del 22/11: il voto e le ore della stessa settimana stavano su due x, e «settimana del» non era il primo. */
    @Test
    @DisplayName("a 90 giorni una settimana sta a meta', per il voto e per le ore, e si dice dal suo primo giorno")
    void aWeekStandsInItsMiddleForBothSeries() {
        LocalDate end = LocalDate.of(2026, 11, 22);
        var trend = DailyCheckInTrendView.of(90, end, List.of(checkUp(end.minusDays(1), 4, 3, 2, 2, 4, Set.of())),
                List.of(new app.myono.dto.HealthSleepView("HEALTHKIT", end.minusDays(5), "Europe/Rome", 420)));
        var sleep = trend.series().get(0);

        assertThat(sleep.points()).hasSize(1);
        var week = sleep.points().get(0);
        assertThat(week.day()).as("la settimana dal 16 al 22").isEqualTo(end.minusDays(6));
        assertThat(week.y()).isNotNull();
        assertThat(week.y2()).isNotNull();
        assertThat(sleep.lastDetected().cx()).as("il pallino delle ore sulla sua curva").isEqualTo(week.x());
        assertThat(sleep.last().cx()).isEqualTo(week.x());
    }

    /** Revisione del 22/11: una notte da zero minuti stava in fondo all'asse, alle 4 ore, e abbassava la media. */
    @Test
    @DisplayName("una notte da zero minuti non e' una notte dormita: non si disegna")
    void aNightOfZeroMinutesIsNotDrawn() {
        LocalDate end = LocalDate.of(2026, 11, 22);
        var sleep = DailyCheckInTrendView.of(7, end, everyDay(end, 7),
                List.of(new app.myono.dto.HealthSleepView("HEALTHKIT", end, "Europe/Rome", 0))).series().get(0);

        assertThat(sleep.hasDetected()).isFalse();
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
                timestamp);
    }
}
