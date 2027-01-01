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

import app.myono.dto.MacroSplit;
import app.myono.dto.MealItem;
import app.myono.dto.NutritionDay;
import app.myono.model.NutritionSource;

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
    @DisplayName("il foglio di un pasto con i suoi alimenti: «Cosa ho stimato», uno per uno con la quantità, le calorie e i tre macro")
    void theFoodsAreListed() {
        String page = rendered();
        String sheet = TemplatePages.element(page, "<dialog class=\"checkin-dialog\" id=\"fix-" + LUNCH + "\"");

        assertThat(sheet).contains("<span>Cosa ho stimato</span>").contains("<span>4 alimenti</span>")
                .contains("<span class=\"meal-item-what\">Tagliatelle fresche cotte</span>")
                .containsPattern("<span\\s+class=\"meal-item-much\">250 g</span>")
                .containsPattern("<span class=\"meal-item-kcal\">400<small>kcal</small>")
                .contains(">P 14 g<").contains(">C 72 g<").contains(">G 5 g<").contains(">Carote condite<");
        assertThat(sheet.indexOf("Cosa ho stimato")).as("sopra a «Che cosa era»").isLessThan(sheet.indexOf(">Che cosa era<"));
    }

    /** The dial took the place of the line «Totale» (01/01): the meal's calories, and how much of the day each macro took. */
    @Test
    @DisplayName("lo strumento del pasto dice le calorie e quanto del giorno ha preso ogni macro, senza la riga «Totale»")
    void theDialIsTheTotal() {
        String sheet = TemplatePages.element(rendered(), "<dialog class=\"checkin-dialog\" id=\"fix-" + LUNCH + "\"");
        String dial = TemplatePages.element(sheet, "<section class=\"cockpit-stage meal-dial\"");

        assertThat(dial).contains("<b>1180</b>").contains("43% del giorno").contains("42% del giorno").contains("83% del giorno");
        assertThat(sheet).doesNotContain("Totale ");
        assertThat(sheet).as("il titolo prende il fuoco, e la X non si apre con un riquadro attorno")
                .contains("<h2 tabindex=\"-1\" autofocus>Correggi il pasto</h2>");
    }

    /** Parts of the calories, not of the grams, and always the whole ring: rounding must not leave a dark tick. */
    @Test
    @DisplayName("i tre macro riempiono sempre tutto l'anello e tutta la barra, per calorie e non per grammi")
    void theThreePartsFillTheWhole() {
        for (MacroSplit split : List.of(new MacroSplit(48, 84, 30), new MacroSplit(1, 1, 1), new MacroSplit(7, 0, 3),
                new MacroSplit(0, 0, 9), new MacroSplit(333, 334, 335))) {
            assertThat(List.of("protein", "carbs", "fat").stream().mapToInt(m -> split.arc(m).split("1\\.8 3 ", -1).length - 1).sum())
                    .as("%s", split).isEqualTo(MacroSplit.TICKS);
            assertThat(split.start("fat") + split.length("fat")).isEqualTo(100);
        }
        assertThat(new MacroSplit(10, 0, 10).percent("fat")).as("dieci grammi di grassi sono novanta calorie").isEqualTo(69);
        assertThat(new MacroSplit(0, 0, 0).arc("fat")).doesNotContain("1.8 3");
        assertThat(MacroSplit.of(null, 3, null).kcal()).isEqualTo(12);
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
