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
import app.myono.dto.NutritionTrendView.Figure;
import app.myono.dto.NutritionTrendView.Point;
import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;

/**
 * Il foglio «Il tuo storico» (Luca, 30/10, il mock Macro / Kcal approvato), reso come lo manda il server allo scambio
 * ({@code fragments/nutrition-card :: history}): il selettore, le linguette, le caselle, le curve nei colori dei macro, le
 * righe; e i collegamenti che senza script riaprono la pagina con il foglio, con lo script cambiano il foglio.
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

    private static NutritionTrendView week(Figure figure) {
        return new NutritionTrendView(figure, Range.WEEK, Unit.DAY, TODAY.minusDays(7), TODAY.minusDays(1),
                List.of(day(7, 2700, 319, 116, 115), day(6, 2165, 239, 89, 98), day(1, 3410, 339, 208, 130)));
    }

    @Test
    @DisplayName("Macro, S, dalla home: tre curve nei colori dei macro, le medie, sette righe, i collegamenti")
    void macrosOfTheWeek() {
        String sheet = sheet(week(Figure.MACRO), "/dashboard");

        assertThat(sheet).doesNotContain("??").contains("Ultimi 7 giorni").contains("Il tuo storico")
                .contains("<g class=\"macro-carbs\">").contains("<g class=\"macro-protein\">").contains("<g class=\"macro-fat\">")
                .contains("class=\"macro-line\"").contains(">Carbo<").contains("Proteine").contains("Grassi")
                .contains(">2758<").as("le calorie al giorno in cima").contains("kcal al giorno, in media")
                .contains(">I giorni<").contains("niente registrato").contains("339 C")
                .as("Kcal, senza script: la home con il foglio aperto")
                .contains("href=\"/dashboard?settimana=true&amp;vista=s&amp;grafico=kcal\"")
                .as("con lo script: solo il foglio").contains("hx-get=\"/diet/storico?da=home&amp;vista=s&amp;grafico=kcal\"")
                .contains("hx-target=\"#storico\"").contains("href=\"/dashboard?settimana=true&amp;vista=all&amp;grafico=macro\"");
        assertThat(sheet).containsPattern("grafico=macro\"[^>]*aria-current=\"page\"");
        assertThat(sheet.split("class=\"nutrition-history-row\"", -1)).as("sette righe").hasSize(8);
    }

    @Test
    @DisplayName("le curve si disegnano da sinistra e accendono i pallini, ogni volta che il foglio si apre (regola del 23/10)")
    void theCurvesGrow() {
        // Luca, 07/11: «la carta dei dettagli alimentazione non carica più il grafico con l'animazione nel tempo».
        String macro = sheet(week(Figure.MACRO), "/dashboard");
        assertThat(macro).containsPattern("<svg class=\"trend-chart nutrition-chart\"[^>]*data-when-seen")
                .doesNotContain("data-seen-once")
                .containsPattern("class=\"macro-line\" pathLength=\"100\" stroke-dasharray=\"100\" stroke-dashoffset=\"0\"")
                .containsPattern("class=\"macro-dot[^\"]*lights-\\d+");
        assertThat(sheet(week(Figure.KCAL), "/diet"))
                .containsPattern("class=\"trend-line\" fill=\"none\" pathLength=\"100\" stroke-dasharray=\"100\"")
                .containsPattern("class=\"trend-dot[^\"]*lights-\\d+");
    }

    @Test
    @DisplayName("Kcal, M, su /diet: «Più alta» e «Più bassa», una curva sola, le settimane in media, niente grammi")
    void kcalOfTheMonth() {
        NutritionTrendView month = new NutritionTrendView(Figure.KCAL, Range.MONTH, Unit.WEEK, LocalDate.of(2026, 10, 5),
                LocalDate.of(2026, 10, 26), List.of(
                        new Point(LocalDate.of(2026, 10, 5), 5, BigDecimal.valueOf(2780), BigDecimal.TEN, BigDecimal.TEN,
                                BigDecimal.TEN),
                        new Point(LocalDate.of(2026, 10, 26), 4, BigDecimal.valueOf(3426), BigDecimal.TEN, BigDecimal.TEN,
                                BigDecimal.TEN)));
        String sheet = sheet(month, "/diet");

        assertThat(sheet).doesNotContain("??").contains("Ultime 4 settimane").contains("Più alta").contains("Più bassa")
                .contains(">3426<").contains(">2780<").contains("class=\"trend-line\"").doesNotContain("macro-line")
                .contains(">Le settimane<").contains("media al giorno").doesNotContain(" C</span>")
                .contains("href=\"/diet?settimana=true&amp;vista=m&amp;grafico=macro\"")
                .contains("hx-get=\"/diet/storico?da=diet&amp;vista=m&amp;grafico=macro\"");
        assertThat(sheet).as("il dito (22/11): il fumetto, il grafico che prende il fuoco, un punto per settimana con le kcal")
                .contains("data-chart-touch").contains("class=\"chart-bubble\"").contains("tabindex=\"0\"")
                .contains("class=\"chart-hit\"").contains("<span data-value>3426 kcal</span>");
    }

    @Test
    @DisplayName("nessun pasto nel periodo: la frase dice cosa fare, niente grafico")
    void nothingYet() {
        String sheet = sheet(NutritionTrendView.empty(Figure.MACRO, Range.ALL, TODAY), "/dashboard");

        assertThat(sheet).contains("Nessun pasto registrato in questo periodo").doesNotContain("<svg class=\"trend-chart");
    }

    /**
     * «Pasti e nutrizione» del menu (22/11, Davide: «deve aprire lo storico con il comando per impostare i tetti»): lo storico
     * è la pagina, con la riga degli obiettivi sopra, le pastiglie che restano sulla pagina e niente X.
     */
    @Test
    @DisplayName("la pagina «Pasti e nutrizione»: gli obiettivi, lo storico intero, le pastiglie verso se stessa, senza X")
    void theMealsPage() {
        Map<String, Object> model = new HashMap<>();
        model.put("nutritionTrend", week(Figure.MACRO));
        model.put("foodPage", "/diet/pasti");
        model.put("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        String page = TemplatePages.view("diet/meals :: main", model);

        assertThat(page).contains("<h1 class=\"page-title\">Pasti e nutrizione</h1>")
                .contains("href=\"/diet?obiettivi=true#obiettivi\"").contains(">Imposta i miei obiettivi<")
                .contains("id=\"storico\"").contains("class=\"macro-line\"").contains("data-chart-touch")
                .contains("href=\"/diet/pasti?settimana=true&amp;vista=m&amp;grafico=macro\"")
                .contains("hx-get=\"/diet/storico?da=pasti&amp;vista=m&amp;grafico=macro\"")
                .doesNotContain("data-sheet-close");
    }
}
