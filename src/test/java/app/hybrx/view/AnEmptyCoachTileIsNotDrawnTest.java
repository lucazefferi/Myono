package app.hybrx.view;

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

import app.hybrx.dto.CalorieBalance;
import app.hybrx.dto.MacroTargetForm;
import app.hybrx.dto.NutritionDay;
import app.hybrx.model.NutritionSource;

/**
 * Con zero pasti oggi il parere del coach non ha niente da dire (nessuna lettura, nessun bottone: «Come sto andando
 * finora?» non si offre su un giorno vuoto) e non e' una tessera vuota accanto a «Registra un pasto» (screenshot di
 * Luca, 29/09). Lo dice il server con una classe, non un `:has()` nel foglio di stile: la prova della cascata non sa
 * valutarlo, e la home tornava rossa.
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
        model.put("nutritionBalance", new CalorieBalance(meals.isEmpty() ? 0 : 450, 0));
        model.put("foodPage", "/dashboard");
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return TheNutritionCardWarnsWhenTargetsDisagreeTest.render(model);
    }

    @Test
    @DisplayName("nessun pasto: il coach e' quieto e la piega dei pasti resta sola; con un pasto, il bottone c'e'")
    void theQuietCoachHasNoTile() throws Exception {
        String empty = card(List.of());
        assertThat(empty).contains("id=\"nutrition-coach\" class=\"is-quiet\"").contains("nutrition-actions-solo");

        String withAMeal = card(List.of(new NutritionDay.Entry(UUID.randomUUID(), "Cappuccino e brioche", 450,
                new BigDecimal(60), new BigDecimal(10), new BigDecimal(20), NutritionSource.TEXT, false,
                Instant.parse("2026-09-29T06:00:00Z"))));
        assertThat(withAMeal).doesNotContain("is-quiet").doesNotContain("nutrition-actions-solo")
                .contains("box-ask-tile");
    }
}
