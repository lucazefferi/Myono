package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.NutritionTrendView.Point;
import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;

/**
 * Lo storico dell'alimentazione (Luca, 30/10; un grafico solo dal 02/12): le medie, le due scale, le righe e l'asse.
 */
class NutritionTrendViewTest {

    /** Venerdì 30 ottobre: S va da venerdì 23 a giovedì 29. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    private static Point day(int back, int kcal, int c, int p, int f) {
        return new Point(TODAY.minusDays(back), 1, BigDecimal.valueOf(kcal), BigDecimal.valueOf(c), BigDecimal.valueOf(p),
                BigDecimal.valueOf(f));
    }

    private static NutritionTrendView week(List<Point> points) {
        return new NutritionTrendView(Range.WEEK, Unit.DAY, TODAY.minusDays(7), TODAY.minusDays(1), points);
    }

    @Test
    @DisplayName("S: sette righe dalla più recente, il giorno senza pasti lo dice; la curva salta il suo buco")
    void theSevenDays() {
        NutritionTrendView week = week(List.of(day(7, 2700, 319, 116, 115), day(5, 3455, 337, 141, 172),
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
        NutritionTrendView month = new NutritionTrendView(Range.MONTH, Unit.WEEK, TODAY.minusWeeks(3),
                TODAY, List.of(new Point(TODAY.minusWeeks(1), 6, BigDecimal.valueOf(3000), BigDecimal.TEN, BigDecimal.TEN,
                        BigDecimal.TEN), new Point(TODAY, 1, BigDecimal.valueOf(2000), BigDecimal.TEN, BigDecimal.TEN,
                                BigDecimal.TEN)));

        assertThat(month.averageKcal()).as("(6 × 3000 + 2000) / 7").isEqualTo(2857);
        assertThat(month.highest().kcalRounded()).isEqualTo(3000);
        assertThat(month.lowest().kcalRounded()).isEqualTo(2000);
        assertThat(month.rowsAreAverages()).isTrue();
    }

    @Test
    @DisplayName("due scale da zero sulle stesse righe: i grammi a sinistra, le calorie a destra «1k … 4k», senza lo zero")
    void theScale() {
        NutritionTrendView both = week(List.of(day(2, 3410, 339, 208, 130), day(1, 3865, 288, 180, 199)));
        assertThat(both.grid()).extracting(NutritionTrendView.Rule::label).containsExactly("0", "100", "200", "300", "400");
        assertThat(both.grid()).as("Luca, 02/12: «Scala a dx calorie metti 1k, 2k, 3k, 4k»")
                .extracting(NutritionTrendView.Rule::kcal).containsExactly("", "1k", "2k", "3k", "4k");
        assertThat(both.grid().get(0).y()).as("lo zero in fondo").isGreaterThan(both.grid().get(4).y());
        assertThat(both.dots("kcal").get(1).y()).as("3865 kcal sulla scala delle calorie, sotto la cima dei 4000")
                .isGreaterThan(both.grid().get(4).y()).isLessThan(both.grid().get(3).y());
        assertThat(both.dots("carbs").get(0).y()).as("339 g sulla scala dei grammi, fra 300 e 400")
                .isGreaterThan(both.grid().get(4).y()).isLessThan(both.grid().get(3).y());
        assertThat(both.averageOf("protein")).isEqualTo(194);

        NutritionTrendView light = week(List.of(day(1, 1800, 90, 60, 40)));
        assertThat(light.grid()).as("la scala si adatta ai valori del periodo")
                .extracting(NutritionTrendView.Rule::label).containsExactly("0", "25", "50", "75", "100");
        NutritionTrendView big = week(List.of(day(1, 5200, 420, 220, 120)));
        assertThat(big.grid()).extracting(NutritionTrendView.Rule::kcal).containsExactly("", "2k", "4k", "6k", "8k");
        assertThat(big.grid()).extracting(NutritionTrendView.Rule::label).containsExactly("0", "150", "300", "450", "600");
    }

    @Test
    @DisplayName("All: al più sei etichette sotto la curva, con la prima e l'ultima; un punto solo non fa una curva")
    void theWholeHistory() {
        List<Point> months = new ArrayList<>();
        for (int m = 11; m >= 0; m--) {
            months.add(new Point(TODAY.withDayOfMonth(1).minusMonths(m), 20, BigDecimal.valueOf(2500), BigDecimal.TEN,
                    BigDecimal.TEN, BigDecimal.TEN));
        }
        NutritionTrendView all = new NutritionTrendView(Range.ALL, Unit.MONTH, months.get(0).from(),
                months.get(11).from(), months);

        assertThat(all.ticks()).hasSize(6);
        assertThat(all.ticks().get(0).from()).isEqualTo(months.get(0).from());
        assertThat(all.ticks().get(5).from()).isEqualTo(months.get(11).from());
        assertThat(all.tickPattern()).isEqualTo("MMM");
        assertThat(all.rowPattern()).isEqualTo("MMM yyyy");

        NutritionTrendView one = week(List.of(day(1, 2000, 200, 100, 50)));
        assertThat(one.hasCurve()).isFalse();
        assertThat(one.path("kcal")).isEmpty();
        assertThat(one.dots("kcal")).hasSize(1);
    }
}
