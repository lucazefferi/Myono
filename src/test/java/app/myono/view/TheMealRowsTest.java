package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.NutritionDay;
import app.myono.model.NutritionSource;

/**
 * I pasti di oggi sono righe della casa (taglio 6, 26/09).
 *
 * <p>Il nome su una riga, sotto la riga piccola con l'ora e la fonte (e «riusato»): la riga compressa che
 * Davide ha chiesto, niente macro (il mock le metteva: «C 55 · P 28 · G 9»). A destra le calorie, in una
 * colonna che si incolonna. Toccando la riga si apre il foglio della correzione - un collegamento a
 * {@code ?correggi}, così senza script il server lo manda aperto - e la X sta fuori dal collegamento, sua
 * sorella. Il più nuovo in vista, gli altri dietro «e altri N».
 */
class TheMealRowsTest {

    @Test
    @DisplayName("una riga: il segno della fonte, il nome, l'ora e la fonte, le calorie, la X sorella")
    void aRow() {
        String page = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());
        String row = TemplatePages.element(page, "<li class=\"record-tile meal-row\"");

        assertThat(row).contains("<a class=\"record-open\" href=\"/diet?correggi=" + BodyPages.Food.RISO
                + "#fix-" + BodyPages.Food.RISO + "\" data-sheet-open=\"fix-" + BodyPages.Food.RISO + "\">");
        assertThat(row).contains("<span class=\"record-what\">Riso, pollo e zucchine</span>")
                .containsPattern("<span class=\"record-sub\">\\s*<span>13:10</span>\\s*<span class=\"sr-only\">Scritto</span>")
                .containsPattern("<span class=\"record-time\">640<small>kcal</small></span>");
        String link = TemplatePages.element(row, "<a class=\"record-open\"");
        assertThat(link).as("la X non sta dentro al collegamento").doesNotContain("orb-x");
        assertThat(row.indexOf("class=\"record-erase meal-erase\"")).isGreaterThan(row.indexOf("</a>"));
        assertThat(row).contains("data-confirm=\"Sei sicuro di voler togliere questo pasto dai pasti di oggi?\"");
    }

    @Test
    @DisplayName("un giorno pieno: il più nuovo in vista e «e altri 4»; un pasto senza calorie dice «—»; «riusato»")
    void aFullDay() {
        BodyPages.Diet diet = new BodyPages.Diet();
        List<NutritionDay.Entry> five = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            five.add(new NutritionDay.Entry(UUID.randomUUID(), "Pasto " + i, i == 0 ? null : 300 + i,
                    new BigDecimal("10"), new BigDecimal("10"), new BigDecimal("10"),
                    i == 1 ? NutritionSource.PHOTO : NutritionSource.TEXT, i == 2,
                    Instant.parse("2026-09-26T0" + (8 - i) + ":00:00Z")));
        }
        when(diet.food.nutrition.today(BodyPages.ATHLETE)).thenReturn(new NutritionDay(LocalDate.of(2026, 9, 26), five,
                new NutritionDay.Targets(2200, 280, 120, 65, false, false)));

        String page = BodyPages.render("diet/index", diet.get(Map.of()).model());

        assertThat(page).as("due pasti in vista dal 01/01").contains("e altri 3");
        assertThat(page.substring(0, page.indexOf("<details class=\"meal-more\""))).contains("Pasto 1");
        // 301 kcal su un giorno da 2200: lo strumento e le parole dicono la stessa quota.
        assertThat(page).contains("14% del giorno");
        assertThat(page).containsPattern("<span class=\"record-state\">—</span>");
        assertThat(page).contains("riusato").contains("<span class=\"sr-only\">Foto</span>");
        assertThat(TemplatePages.element(page, "<details class=\"meal-more\"")).contains("Pasto 4");
    }

    /**
     * «e altri 1» non è italiano (verifica del browser, D3, 26/09): la chiave conta, quindi {@code choice}
     * (la regola di {@code src/main/resources/CLAUDE.md}), resa davvero in tutte e due le lingue.
     */
    @Test
    @DisplayName("due pasti: «e un altro», non «e altri 1»")
    void oneMoreIsSingular() {
        BodyPages.Diet diet = new BodyPages.Diet();
        NutritionDay day = diet.food.nutrition.today(BodyPages.ATHLETE);
        NutritionDay.Entry first = day.entries().getFirst();
        when(diet.food.nutrition.today(BodyPages.ATHLETE))
                .thenReturn(new NutritionDay(day.day(), List.of(first, first, first), day.targets()));
        String page = BodyPages.render("diet/index", diet.get(Map.of()).model());

        assertThat(TemplatePages.element(page, "<details class=\"meal-more\"")).contains(">e un altro<")
                .doesNotContain("altri 1");
        java.util.ResourceBundle english = java.util.ResourceBundle.getBundle("messages", java.util.Locale.ROOT);
        java.text.MessageFormat format = new java.text.MessageFormat(english.getString("nutrition.entry.more"),
                java.util.Locale.ENGLISH);
        assertThat(format.format(new Object[] {1})).isEqualTo("and 1 more");
        assertThat(format.format(new Object[] {4})).isEqualTo("and 4 more");
    }
}
