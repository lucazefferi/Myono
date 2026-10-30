package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.NutritionTrendView.Figure;
import app.hybrx.dto.NutritionTrendView.Point;
import app.hybrx.dto.PhoneHistoryView.Range;
import app.hybrx.dto.PhoneHistoryView.Unit;

/**
 * Lo storico dell'alimentazione (Luca, 30/10, il mock Macro / Kcal approvato): le medie, la scala, le righe e l'asse.
 */
class NutritionTrendViewTest {

    /** Venerdì 30 ottobre: S va da venerdì 23 a giovedì 29. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    private static Point day(int back, int kcal, int c, int p, int f) {
        return new Point(TODAY.minusDays(back), 1, BigDecimal.valueOf(kcal), BigDecimal.valueOf(c), BigDecimal.valueOf(p),
                BigDecimal.valueOf(f));
    }

    private static NutritionTrendView week(Figure figure, List<Point> points) {
        return new NutritionTrendView(figure, Range.WEEK, Unit.DAY, TODAY.minusDays(7), TODAY.minusDays(1), points);
    }

    @Test
    @DisplayName("S: sette righe dalla più recente, il giorno senza pasti lo dice; la curva salta il suo buco")
    void theSevenDays() {
        NutritionTrendView week = week(Figure.MACRO, List.of(day(7, 2700, 319, 116, 115), day(5, 3455, 337, 141, 172),
                day(1, 3410, 339, 208, 130)));

        assertThat(week.rows()).hasSize(7);
        assertThat(week.rows().get(0).from()).isEqualTo(TODAY.minusDays(1));
        assertThat(week.rows().get(0).isEmpty()).isFalse();
        assertThat(week.rows().get(1).isEmpty()).as("mercoledì niente: «niente registrato», non quattro zeri").isTrue();
        assertThat(week.dots("carbs")).as("tre pallini, non sette").hasSize(3);
        assertThat(week.ticks()).as("sotto la curva tutti e sette i giorni").hasSize(7);
        assertThat(week.path("protein")).startsWith("M");
    }

    @Test
    @DisplayName("le medie contano i giorni con pasti, pesati: una settimana di un giorno non vale quanto una di sei")
    void theAveragesCountTheDays() {
        NutritionTrendView month = new NutritionTrendView(Figure.KCAL, Range.MONTH, Unit.WEEK, TODAY.minusWeeks(3),
                TODAY, List.of(new Point(TODAY.minusWeeks(1), 6, BigDecimal.valueOf(3000), BigDecimal.TEN, BigDecimal.TEN,
                        BigDecimal.TEN), new Point(TODAY, 1, BigDecimal.valueOf(2000), BigDecimal.TEN, BigDecimal.TEN,
                                BigDecimal.TEN)));

        assertThat(month.averageKcal()).as("(6 × 3000 + 2000) / 7").isEqualTo(2857);
        assertThat(month.highest().kcalRounded()).isEqualTo(3000);
        assertThat(month.lowest().kcalRounded()).isEqualTo(2000);
        assertThat(month.rowsAreAverages()).isTrue();
    }

    @Test
    @DisplayName("la scala parte da zero: i grammi a centinaia, le calorie a migliaia scritte «3k»")
    void theScale() {
        NutritionTrendView macro = week(Figure.MACRO, List.of(day(2, 3410, 339, 208, 130), day(1, 3780, 288, 180, 199)));
        assertThat(macro.grid()).extracting(NutritionTrendView.Rule::label).containsExactly("0", "100", "200", "300", "400");

        NutritionTrendView kcal = week(Figure.KCAL, List.of(day(2, 3410, 339, 208, 130), day(1, 3865, 288, 180, 199)));
        assertThat(kcal.grid()).extracting(NutritionTrendView.Rule::label).containsExactly("0", "1k", "2k", "3k", "4k");
        assertThat(kcal.grid().get(0).y()).as("lo zero in fondo").isGreaterThan(kcal.grid().get(4).y());
    }

    @Test
    @DisplayName("All: al più sei etichette sotto la curva, con la prima e l'ultima; un punto solo non fa una curva")
    void theWholeHistory() {
        List<Point> months = new ArrayList<>();
        for (int m = 11; m >= 0; m--) {
            months.add(new Point(TODAY.withDayOfMonth(1).minusMonths(m), 20, BigDecimal.valueOf(2500), BigDecimal.TEN,
                    BigDecimal.TEN, BigDecimal.TEN));
        }
        NutritionTrendView all = new NutritionTrendView(Figure.KCAL, Range.ALL, Unit.MONTH, months.get(0).from(),
                months.get(11).from(), months);

        assertThat(all.ticks()).hasSize(6);
        assertThat(all.ticks().get(0).from()).isEqualTo(months.get(0).from());
        assertThat(all.ticks().get(5).from()).isEqualTo(months.get(11).from());
        assertThat(all.tickPattern()).isEqualTo("MMM");
        assertThat(all.rowPattern()).isEqualTo("MMM yyyy");

        NutritionTrendView one = week(Figure.KCAL, List.of(day(1, 2000, 200, 100, 50)));
        assertThat(one.hasCurve()).isFalse();
        assertThat(one.path("kcal")).isEmpty();
        assertThat(one.dots("kcal")).hasSize(1);
    }
}
