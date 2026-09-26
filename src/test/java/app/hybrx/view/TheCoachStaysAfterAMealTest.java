package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.BoxAdvice;
import app.hybrx.dto.MealLogged;
import app.hybrx.model.DashboardBox;

/**
 * Dopo un pasto, una correzione, una X o gli obiettivi, il parere del coach sul cibo resta sulla carta
 * (taglio 6, D9, 26/09).
 *
 * <p><b>Prima.</b> La carta scambiata disegnava il parere con {@code boxComments} nullo:
 * {@code NutritionCardModel} non lo metteva, quindi il parere del mattino se ne andava al primo pasto
 * registrato, fino al caricamento dopo, e restava «Come sto andando finora?». È la forma di difetto per
 * cui il riempitore esiste («un attributo messo su una strada sola sparisce alla prima azione»). Ora il
 * riempitore mette il parere salvato del riquadro del cibo, e nessuna richiesta nuova: la carta
 * scambiata non chiede un parere a ogni scambio.
 */
class TheCoachStaysAfterAMealTest {

    @Test
    @DisplayName("la carta che torna dopo un pasto ha ancora il parere del mattino, e non lo chiede di nuovo")
    void theMorningAdviceSurvivesAMeal() {
        BodyPages.Food food = new BodyPages.Food();
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.NUTRITION, new BoxAdvice("<p>Oggi punta sulle proteine a pranzo.</p>",
                Instant.parse("2026-09-26T06:30:00Z"), LocalDate.of(2026, 9, 26), false, 1, "p1-x"));
        when(food.comments.stored(BodyPages.ATHLETE)).thenReturn(stored);
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any())).thenReturn(MealLogged.of(null));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = food.controller.logMeal("pasta al pomodoro", null, "true", model,
                new RedirectAttributesModelMap());
        String card = BodyPages.Food.card(view, model);

        String coach = TemplatePages.element(card, "id=\"comment-nutrition\"");
        assertThat(coach).contains("Oggi punta sulle proteine a pranzo.");
        assertThat(coach).as("e nessuna richiesta nuova a ogni scambio").doesNotContain("hx-trigger");
    }
}
