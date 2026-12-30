package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CalorieBalanceTrend;
import app.myono.dto.NutritionTrendView;
import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.repository.NutritionDayBalances;
import app.myono.repository.NutritionHistoryRepository;
import app.myono.service.NutritionTrendService;

/**
 * <b>Il grafico «Deficit e surplus» in cima allo storico</b> (Luca, 01/12: <i>«Fai il grafico storico, deficit e surplus e tieni
 * i dati che servono di conseguenza a partire da oggi»</i>, dal mock approvato). Le calorie mangiate ogni giorno contro
 * quello che quel giorno si poteva mangiare: l'obiettivo, più le attive oltre il movimento che contiene già (30/12; fino ad allora le
 * attive si toglievano tutte da quello mangiato); conta solo un giorno con dei pasti e un
 * obiettivo, oggi compreso; la linea dell'obiettivo va a gradini quando l'obiettivo cambia; il campo è arancione sopra e
 * azzurro sotto; e il dito dice il giorno, le mangiate e quanto sopra o sotto.
 */
class TheBalanceChartTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** The movement the target already holds: only what is burned beyond it raises the day. */
    private static final int INSIDE = 300;
    /** Martedì 8 dicembre: la settimana va da mercoledì 2 a oggi. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    private static NutritionTrendView.Point eaten(LocalDate day, int kcal) {
        return new NutritionTrendView.Point(day, 1, BigDecimal.valueOf(kcal), BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO);
    }

    private static CalorieBalanceTrend week() {
        NutritionHistoryRepository history = mock(NutritionHistoryRepository.class);
        NutritionDayBalances balances = mock(NutritionDayBalances.class);
        when(history.points(eq(ATHLETE), eq(TODAY.minusDays(6)), eq(TODAY.plusDays(1)), eq(Unit.DAY))).thenReturn(List.of(
                eaten(TODAY.minusDays(6), 2380),
                eaten(TODAY.minusDays(5), 2900),
                // Un giorno con i pasti e senza bilancio (prima della tabella): non conta.
                eaten(TODAY.minusDays(4), 2500),
                eaten(TODAY.minusDays(3), 3100),
                eaten(TODAY.minusDays(1), 2400),
                eaten(TODAY, 2885)));
        when(balances.between(ATHLETE, TODAY.minusDays(6), TODAY)).thenReturn(List.of(
                new NutritionDayBalances.Day(TODAY.minusDays(6), 2400, 280),
                new NutritionDayBalances.Day(TODAY.minusDays(5), 2400, 500),
                new NutritionDayBalances.Day(TODAY.minusDays(3), 2600, 0),
                // Un bilancio senza pasti: un giorno non registrato, non un deficit.
                new NutritionDayBalances.Day(TODAY.minusDays(2), 2600, 300),
                // Senza obiettivo (niente peso sul profilo): non conta.
                new NutritionDayBalances.Day(TODAY.minusDays(1), null, 0),
                new NutritionDayBalances.Day(TODAY, 2600, 800)));
        return new NutritionTrendService(history, balances).balance(ATHLETE, TODAY, Range.WEEK, INSIDE);
    }

    @Test
    @DisplayName("S: le mangiate contro quello che quel giorno si poteva mangiare, solo i giorni con pasti e obiettivo, oggi compreso")
    void theWeek() {
        CalorieBalanceTrend week = week();

        assertThat(week.points()).extracting(CalorieBalanceTrend.Point::from)
                .containsExactly(TODAY.minusDays(6), TODAY.minusDays(5), TODAY.minusDays(3), TODAY);
        assertThat(week.points()).extracting(CalorieBalanceTrend.Point::eatenKcal).containsExactly(2380, 2900, 3100, 2885);
        assertThat(week.points()).extracting(CalorieBalanceTrend.Point::gapKcal).containsExactly(-20, 300, 500, -215);
        assertThat(week.deficitDays()).isEqualTo(2);
        assertThat(week.surplusDays()).isEqualTo(2);
        assertThat(week.averageGap()).as("(−20 + 300 + 500 − 215) / 4").isEqualTo(141);
        assertThat(week.averageIsSurplus()).isTrue();
        assertThat(week.dots()).extracting(CalorieBalanceTrend.Dot::today).containsExactly(false, false, false, true);
        assertThat(week.ticks()).hasSize(7);
    }

    @Test
    @DisplayName("la linea dell'obiettivo va a gradini a metà strada, e il campo si ritaglia sopra e sotto di lei")
    void theTargetSteps() {
        CalorieBalanceTrend week = week();

        String line = week.targetLine();
        // Tre tratti piani a due quote: 2400 per i primi due punti, 2600 per gli ultimi due; il salto è un tratto verticale.
        assertThat(line).startsWith("M36.0 ");
        assertThat(line.split(" L")).hasSize(10);
        assertThat(week.area()).startsWith(week.path()).endsWith(" Z");
        assertThat(week.aboveTarget()).isNotBlank().isNotEqualTo(week.belowTarget());
    }

    @Test
    @DisplayName("M: le settimane da lunedì, con la media al giorno; senza bilanci tenuti, «Tutto» è vuoto")
    void theMonthAndNothing() {
        NutritionHistoryRepository history = mock(NutritionHistoryRepository.class);
        NutritionDayBalances balances = mock(NutritionDayBalances.class);
        LocalDate monday = TODAY.with(java.time.DayOfWeek.MONDAY);
        when(history.points(any(), any(), any(), eq(Unit.DAY))).thenReturn(List.of(eaten(monday, 2000), eaten(TODAY, 3000)));
        when(balances.between(any(), any(), any())).thenReturn(List.of(new NutritionDayBalances.Day(monday, 2400, 0),
                new NutritionDayBalances.Day(TODAY, 2600, 0)));
        NutritionTrendService trends = new NutritionTrendService(history, balances);

        CalorieBalanceTrend month = trends.balance(ATHLETE, TODAY, Range.MONTH, INSIDE);
        assertThat(month.unit()).isEqualTo(Unit.WEEK);
        assertThat(month.points()).singleElement().satisfies(p -> {
            assertThat(p.from()).isEqualTo(monday);
            assertThat(p.days()).isEqualTo(2);
            assertThat(p.eatenKcal()).isEqualTo(2500);
            assertThat(p.targetKcal()).isEqualTo(2500);
            assertThat(p.deficitDays()).isEqualTo(1);
        });

        assertThat(new NutritionTrendService(history, mock(NutritionDayBalances.class)).balance(ATHLETE, TODAY, Range.ALL, INSIDE)
                .hasData()).isFalse();
    }

    @Test
    @DisplayName("lo storico lo disegna in cima, con le pastiglie del periodo, le caselle, la legenda, il campo e il dito")
    void theSheetDrawsIt() {
        Map<String, Object> model = new HashMap<>();
        model.put("nutritionTrend", new NutritionTrendView(Range.WEEK, Unit.DAY,
                TODAY.minusDays(7), TODAY.minusDays(1), List.of()));
        model.put("nutritionBalanceTrend", week());
        model.put("foodPage", "/dashboard");
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        String sheet = TemplatePages.view("fragments/nutrition-card :: history", model);

        String balance = TemplatePages.element(sheet, "<section class=\"balance-trend\"");
        assertThat(balance).contains("Deficit e surplus").contains("class=\"phone-ranges\"")
                .contains("Media al giorno").contains("+141 kcal").contains("Giorni in deficit").contains(">2<")
                .contains("di 4").contains("2 in surplus")
                .contains("<ul class=\"chart-legend balance-legend\">")
                .contains("clip-path=\"url(#bilancio-sopra)\"").contains("clip-path=\"url(#bilancio-sotto)\"")
                .contains("class=\"balance-target\"").contains("obiettivo 3100")
                .contains("data-chart-touch").contains("tabindex=\"0\"")
                .contains("deficit 215 · obiettivo 3100").contains("surplus 500 · obiettivo 2600")
                .containsPattern("class=\"trend-dot balance-dot lights-100 is-deficit is-today\"");
        assertThat(sheet.indexOf("<section class=\"balance-trend\"")).as("in cima, sopra i cinque bottoni dello storico")
                .isLessThan(sheet.indexOf("<section class=\"macro-history\""));
        assertThat(balance.indexOf("chart-legend")).as("la legenda sopra il grafico").isLessThan(balance.indexOf("<svg"));
    }

    @Test
    @DisplayName("senza giorni tenuti dice da quando parte e cosa fare, e le pastiglie restano")
    void beforeTheFirstDay() {
        Map<String, Object> model = new HashMap<>();
        model.put("nutritionTrend", new NutritionTrendView(Range.WEEK, Unit.DAY,
                TODAY.minusDays(7), TODAY.minusDays(1), List.of()));
        model.put("nutritionBalanceTrend", CalorieBalanceTrend.empty(Range.WEEK, TODAY));
        model.put("foodPage", "/diet/pasti");
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        String balance = TemplatePages.element(TemplatePages.view("fragments/nutrition-card :: history", model),
                "<section class=\"balance-trend\"");

        assertThat(balance).contains("Il grafico parte dal 1° dicembre").contains("Registra un pasto")
                .contains("class=\"phone-ranges\"").doesNotContain("<svg");
    }
}
