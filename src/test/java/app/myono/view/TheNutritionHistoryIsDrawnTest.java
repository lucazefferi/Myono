package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.NutritionTrendView;
import app.myono.dto.NutritionTrendView.Point;
import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;

/**
 * Il foglio «Storico alimentazione» (era «Il tuo storico»; Luca, 30/10; dal 02/12 un grafico solo con cinque bottoni, DA-FARE
 * §117), reso come lo manda il server allo scambio ({@code fragments/nutrition-card :: history}): i bottoni, le linguette, le
 * medie, le quattro curve nei loro colori sulle due scale, le righe; e i collegamenti che senza script riaprono la pagina con
 * il foglio, con lo script cambiano il foglio.
 */
class TheNutritionHistoryIsDrawnTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    private static Point day(int back, int kcal, int c, int p, int f) {
        return new Point(TODAY.minusDays(back), 1, BigDecimal.valueOf(kcal), BigDecimal.valueOf(c), BigDecimal.valueOf(p),
                BigDecimal.valueOf(f));
    }

    private static String sheet(NutritionTrendView trend, String page) {
        Map<String, Object> model = new HashMap<>();
        model.put("nutritionTrend", trend);
        model.put("foodPage", page);
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        return TemplatePages.view("fragments/nutrition-card :: history", model);
    }

    private static NutritionTrendView week() {
        return new NutritionTrendView(Range.WEEK, Unit.DAY, TODAY.minusDays(7), TODAY.minusDays(1),
                List.of(day(7, 2700, 319, 116, 115), day(6, 2165, 239, 89, 98), day(1, 3410, 339, 208, 130)));
    }

    @Test
    @DisplayName("S, dalla home: cinque bottoni, quattro curve sulle due scale, le medie, sette righe, i collegamenti")
    void theWeek() {
        String sheet = sheet(week(), "/dashboard");

        assertThat(sheet).doesNotContain("??").contains("Ultimi 7 giorni").contains("Storico alimentazione")
                .as("Luca, 02/12: «5 bottoni: all, proteine, carboidrati, grassi, kcal»")
                .contains("data-macro-pick=\"all\" aria-pressed=\"true\"").contains(">ALL<")
                .contains("data-macro-pick=\"protein\"").contains("data-macro-pick=\"carbs\"")
                .contains("data-macro-pick=\"fat\"").contains("data-macro-pick=\"kcal\"")
                .as("tutte e quattro le curve, sempre: la scelta è della pagina")
                .contains("data-series=\"carbs\"").contains("data-series=\"protein\"").contains("data-series=\"fat\"")
                .contains("data-series=\"kcal\"").doesNotContain("class=\"trend-line\"")
                .as("la scala delle calorie a destra").contains("class=\"trend-grid-label is-kcal\"").contains(">4k<")
                .as("la legenda di ALL").contains("kcal · scala a destra")
                .contains(">2758<").contains("kcal al giorno, in media")
                .as("le medie dei macro ci sono, nascoste fino al loro bottone").contains("g di proteine al giorno, in media")
                .contains(">I giorni<").contains("niente registrato").contains("339 C").contains("3410 kcal")
                .as("il dito: il punto e il valore di ogni serie").contains("data-y-protein=").contains("<span data-value-protein>208 g proteine</span>")
                .as("le linguette: senza script la home con il foglio aperto, con lo script solo il foglio")
                .contains("href=\"/dashboard?settimana=true&amp;vista=all\"")
                .contains("hx-get=\"/diet/storico?da=home&amp;vista=all\"").doesNotContain("grafico=");
        assertThat(sheet).containsPattern("<p class=\"trend-head\" hidden data-for=\"protein\"");
        assertThat(sheet.split("class=\"nutrition-history-row\"", -1)).as("sette righe").hasSize(8);
    }

    @Test
    @DisplayName("le curve si disegnano da sinistra e accendono i pallini, ogni volta che il foglio si apre (regola del 23/10)")
    void theCurvesGrow() {
        // Luca, 07/11: «la carta dei dettagli alimentazione non carica più il grafico con l'animazione nel tempo».
        assertThat(sheet(week(), "/dashboard")).containsPattern("<svg class=\"trend-chart nutrition-chart\"[^>]*data-when-seen")
                .doesNotContain("data-seen-once")
                .containsPattern("class=\"macro-line\" pathLength=\"100\" stroke-dasharray=\"100\" stroke-dashoffset=\"0\"")
                .containsPattern("class=\"macro-dot[^\"]*lights-\\d+");
    }

    @Test
    @DisplayName("M, su /diet: «Più alta» e «Più bassa» per la fiamma, le settimane in media, il dito su ogni settimana")
    void theMonth() {
        NutritionTrendView month = new NutritionTrendView(Range.MONTH, Unit.WEEK, LocalDate.of(2026, 10, 5),
                LocalDate.of(2026, 10, 26), List.of(
                        new Point(LocalDate.of(2026, 10, 5), 5, BigDecimal.valueOf(2780), BigDecimal.TEN, BigDecimal.TEN,
                                BigDecimal.TEN),
                        new Point(LocalDate.of(2026, 10, 26), 4, BigDecimal.valueOf(3426), BigDecimal.TEN, BigDecimal.TEN,
                                BigDecimal.TEN)));
        String sheet = sheet(month, "/diet");

        assertThat(sheet).doesNotContain("??").contains("Ultime 4 settimane").contains("Più alta").contains("Più bassa")
                .containsPattern("<ul class=\"trend-tiles is-two\" data-for=\"kcal\" hidden")
                .contains(">3426<").contains(">2780<").contains(">Le settimane<").contains("media al giorno")
                .contains("href=\"/diet?settimana=true&amp;vista=m\"").contains("hx-get=\"/diet/storico?da=diet&amp;vista=m\"");
        assertThat(sheet).as("il dito (22/11): il fumetto, il grafico che prende il fuoco, un punto per settimana con le kcal")
                .contains("data-chart-touch").contains("class=\"chart-bubble\"").contains("tabindex=\"0\"")
                .contains("class=\"chart-hit\"").contains("<span data-value>3426 kcal</span>");
    }

    @Test
    @DisplayName("nessun pasto nel periodo: la frase dice cosa fare, niente grafico")
    void nothingYet() {
        String sheet = sheet(NutritionTrendView.empty(Range.ALL, TODAY), "/dashboard");

        assertThat(sheet).contains("Nessun pasto registrato in questo periodo").doesNotContain("<svg class=\"trend-chart");
    }
}
