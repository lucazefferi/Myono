package app.hybrx.view;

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

import app.hybrx.dto.MealItem;
import app.hybrx.dto.NutritionDay;
import app.hybrx.model.NutritionSource;

/**
 * «Correggi il pasto» mostra gli alimenti che la stima ha visto, ognuno con le sue cifre (03/11, mock B).
 *
 * <p>Luca: <i>«nel dettaglio alimentazione deve mostrare un elenco puntato dei singoli alimenti che lui ha stimato con il
 * valore parziale di calorie e macronutrienti che ogni singolo alimento ha portato»</i>. Sopra a «Che cosa era»:
 * l'etichetta «Cosa ho stimato», un punto per alimento - il nome con la quantita', sotto le sue cifre - e la riga
 * «Totale». Un pasto senza alimenti (di prima, o i cui alimenti non tornavano) non mostra niente di nuovo.
 */
class TheMealSheetListsItsFoodsTest {

    private static final UUID LUNCH = UUID.randomUUID();
    private static final UUID SNACK = UUID.randomUUID();

    @Test
    @DisplayName("il foglio di un pasto con i suoi alimenti: «Cosa ho stimato», un punto ciascuno, il totale")
    void theFoodsAreListed() {
        String page = rendered();
        String sheet = TemplatePages.element(page, "<dialog class=\"checkin-dialog\" id=\"fix-" + LUNCH + "\"");

        assertThat(sheet).containsPattern("<p class=\"microlbl meal-items-h\">Cosa ho stimato</p>\\s*<ul class=\"meal-items\">");
        assertThat(sheet)
                .containsPattern("<li>\\s*<span class=\"meal-item-what\">Tagliatelle fresche cotte, 250 g</span>\\s*"
                        + "<span class=\"meal-item-figures\">400 kcal · C 72 · P 14 · G 5</span>")
                .contains("<span class=\"meal-item-what\">Carote condite, 150 g</span>")
                .contains("<span class=\"meal-item-figures\">130 kcal · C 23 · P 2 · G 4</span>");
        assertThat(sheet).as("il totale e' la somma, senza il punto delle migliaia")
                .contains("<p class=\"meal-items-total\">Totale 1180 kcal · C 118 · P 52 · G 54</p>");
        assertThat(sheet.indexOf("meal-items-total")).as("sopra a «Che cosa era»")
                .isLessThan(sheet.indexOf(">Che cosa era<"));
    }

    @Test
    @DisplayName("un pasto senza alimenti non mostra niente di nuovo")
    void aMealWithoutFoodsShowsNothingNew() {
        String sheet = TemplatePages.element(rendered(), "<dialog class=\"checkin-dialog\" id=\"fix-" + SNACK + "\"");

        assertThat(sheet).contains(">Che cosa era<")
                .doesNotContain("Cosa ho stimato").doesNotContain("meal-items");
    }

    private static String rendered() {
        BodyPages.Diet diet = new BodyPages.Diet();
        List<MealItem> foods = List.of(
                new MealItem("Tagliatelle fresche cotte", "250 g", 400, 72, 14, 5),
                new MealItem("Salsiccia e condimento", "80 g", 260, 1, 12, 23),
                new MealItem("Carne impanata fritta", "150 g", 390, 22, 24, 22),
                new MealItem("Carote condite", "150 g", 130, 23, 2, 4));
        var lunch = new NutritionDay.Entry(LUNCH, "Tagliatelle al ragu, cotoletta e carote", 1180,
                new BigDecimal("118.0"), new BigDecimal("52.0"), new BigDecimal("54.0"), NutritionSource.PHOTO, false,
                Instant.parse("2026-11-03T12:30:00Z"), foods);
        var snack = new NutritionDay.Entry(SNACK, "Una mela", 80, new BigDecimal("20"), BigDecimal.ZERO,
                BigDecimal.ZERO, NutritionSource.TEXT, false, Instant.parse("2026-11-03T09:00:00Z"));
        when(diet.food.nutrition.today(BodyPages.ATHLETE)).thenReturn(new NutritionDay(LocalDate.of(2026, 11, 3),
                List.of(lunch, snack), new NutritionDay.Targets(2200, 280, 120, 65, false, false)));
        return BodyPages.render("diet/index", diet.get(Map.of()).model());
    }
}
