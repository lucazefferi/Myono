package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CalorieBalance;
import app.myono.dto.MacroTargetForm;
import app.myono.dto.NutritionDay;
import app.myono.model.NutritionSource;

/**
 * <b>«Come sto andando finora?» resta, e il parere sta sotto</b> (Luca, 30/09: <i>«questo bottone sparisce dopo averlo premuto,
 * non va bene, deve rimanere per poterlo ripremere e il box deve rimanere sotto espandibile»</i>). Il bottone stava dentro alla
 * carta del parere, {@code #comment-nutrition}, che la risposta sostituisce per intero: premuto, se ne andava con lei. E non
 * c'era in un giorno senza pasti. Ora e' una tessera sua accanto a «Registra un pasto», fuori da cio' che la risposta
 * sostituisce, e c'e' sempre; il parere vuoto non e' una tessera vuota (lo nasconde il foglio di stile quando non ha niente).
 */
class AnEmptyCoachTileIsNotDrawnTest {

    private static final NutritionDay.Targets TARGETS = new NutritionDay.Targets(2300, 268, 166, 65, false, false);

    private static String card(List<NutritionDay.Entry> meals) throws Exception {
        Map<String, Object> model = new HashMap<>();
        model.put("nutrition", new NutritionDay(LocalDate.of(2026, 9, 29), meals, TARGETS));
        model.put("nutritionEstimateAvailable", true);
        model.put("nutritionEstimate", TARGETS);
        model.put("macroTargets", new MacroTargetForm(null, null, null, null));
        model.put("nutritionHistory", List.of());
        model.put("nutritionBalance", new CalorieBalance(meals.isEmpty() ? 0 : 450, 0, 0));
        model.put("foodPage", "/dashboard");
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return TheNutritionCardWarnsWhenTargetsDisagreeTest.render(model);
    }

    @Test
    @DisplayName("il bottone c'e' con e senza pasti, fuori dalla carta che la risposta sostituisce")
    void theButtonStaysOutsideTheAnswer() throws Exception {
        String withAMeal = card(List.of(new NutritionDay.Entry(UUID.randomUUID(), "Cappuccino e brioche", 450,
                new BigDecimal(60), new BigDecimal(10), new BigDecimal(20), NutritionSource.TEXT, false,
                Instant.parse("2026-09-29T06:00:00Z"))));
        for (String card : List.of(card(List.of()), withAMeal)) {
            String ask = TemplatePages.element(card, "class=\"nutrition-ask\"");
            assertThat(ask).contains("box-ask-tile").contains("hx-target=\"#comment-nutrition\"")
                    .contains("hx-disabled-elt=\"find button\"");
            assertThat(TemplatePages.element(card, "id=\"comment-nutrition\""))
                    .as("la risposta sostituisce la carta del parere, e il bottone non ci sta dentro")
                    .doesNotContain("box-ask-tile");
            assertThat(card.indexOf("class=\"nutrition-ask\"")).as("il bottone prima, il parere sotto")
                    .isLessThan(card.indexOf("id=\"nutrition-coach\""));
        }
    }

    @Test
    @DisplayName("il parere vuoto non e' una tessera, e il parere prende la riga intera sotto ai due comandi")
    void theEmptyCoachIsNotATile() throws Exception {
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".nutrition-actions > #nutrition-coach > .box-comment.is-empty { display: none; }")
                .contains(".nutrition-actions > #nutrition-coach > .box-comment { grid-column: 1 / -1;");
        String empty = card(List.of());
        assertThat(TemplatePages.element(empty, "id=\"comment-nutrition\"")).as("nessun parere, nessuna attesa: la carta e' vuota")
                .startsWith("<div class=\"box-comment is-empty\"");
    }
}
