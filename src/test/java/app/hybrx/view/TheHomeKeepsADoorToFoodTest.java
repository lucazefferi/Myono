package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.DailyEnergy;

/**
 * Il monitor del cibo lascia la home, e al suo posto - sotto l'ultima seduta, dove Luca l'aveva voluto -
 * resta una porta (taglio 6, 26/09).
 *
 * <p>Una riga della casa: il segno del cibo, «Alimentazione», e la riga piccola con <b>la stessa cifra
 * della testata di {@code /diet}</b> - le calorie assunte, o le effettive con un allenamento -, calcolata
 * dallo stesso giorno e dallo stesso conto ({@code NutritionCardModel.door}): la porta e la pagina non
 * possono dire due numeri. E il {@code +}, che apre il foglio del pasto <b>lì sulla home</b>: registrare un
 * pasto dalla home non si perde (le decisioni del taglio). Senza modello il {@code +} non c'è, e il suo
 * posto lo prende il collegamento. Il parere del coach sul cibo non sta più qui: si scrive aprendo
 * Alimentazione.
 */
class TheHomeKeepsADoorToFoodTest {

    @Test
    @DisplayName("sulla home niente monitor, niente parere del cibo: una porta, con il + che apre il foglio del pasto")
    void aDoorInsteadOfTheMonitor() throws Exception {
        HomePages home = new HomePages();

        String main = home.render(Map.of());

        assertThat(main).doesNotContain("id=\"nutrition\"").doesNotContain("comment-nutrition")
                .doesNotContain("macro-list");
        String door = TemplatePages.element(main, "class=\"card nutrition-door\"");
        assertThat(door).containsPattern("<a class=\"record-open\" href=\"/diet\">")
                .contains("<span class=\"record-what\">Alimentazione</span>")
                .contains("<a class=\"orb-x nutrition-door-add\" href=\"/dashboard?pasto=true#pasto\" data-sheet-open=\"pasto\"");
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(main, "pasto");
        assertThat(sheet).contains("name=\"back\" value=\"/dashboard\"").contains("name=\"meal\"");
    }

    @Test
    @DisplayName("la cifra della porta è quella della testata di /diet: senza allenamento le assunte, con le effettive")
    void theSameFigureAsTheFoodPage() throws Exception {
        // Anche quando l'allenamento supera il mangiato: la testata scrive il netto sotto zero, e la porta
        // la stessa cifra (verifica delle prove, V10). Se quel numero vada detto così lo decide Davide
        // (DA-FARE §23, S6-D24): finché non risponde, le due non possono dire due cose.
        for (int burned : new int[] {0, 389, 1500}) {
            HomePages home = new HomePages();
            when(home.dailyEnergy.today(any(), any(), anyBoolean())).thenReturn(new DailyEnergy(burned, true, true));
            String door = TemplatePages.element(home.render(Map.of()), "class=\"card nutrition-door\"");

            BodyPages.Diet diet = new BodyPages.Diet();
            when(diet.food.energy.today(any(), any(), anyBoolean())).thenReturn(new DailyEnergy(burned, true, true));
            String head = TemplatePages.element(BodyPages.render("diet/index", diet.get(Map.of()).model()),
                    "class=\"nutrition-head");

            String label = burned > 0 ? "Calorie effettive" : "Calorie assunte";
            String figure = String.valueOf(burned > 0 ? 1060 - burned : 1060);
            assertThat(head).as("la testata di /diet").contains(label).containsPattern(">" + figure + "<");
            // Sulla porta la stessa parola, in corto: a 360 punti «Calorie assunte» e la cifra non ci stavano.
            assertThat(door).as("la porta, con %d kcal di allenamento", burned)
                    .contains(">" + (burned > 0 ? "Effettive" : "Assunte") + "<")
                    .contains(figure + " / 2200");
        }
    }

    /**
     * Un pasto registrato dalla home ridisegna la porta, e la porta ridisegnata ha la stessa cifra di
     * {@code /diet}: con un allenamento, le effettive. Lo scambio legge l'allenamento per conto suo
     * ({@code putDoorOn} senza la cifra della home), e con zero al suo posto la porta diceva «Assunte 1060»
     * dopo il pasto e «Effettive 671» ricaricando (verifica delle prove, V11).
     */
    @Test
    @DisplayName("dopo un pasto dalla home, con un allenamento, la porta scambiata dice le effettive")
    void theSwappedDoorKeepsTheWorkout() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.energy.today(any(), any(), anyBoolean())).thenReturn(new DailyEnergy(389, true, true));
        when(food.nutrition.log(org.mockito.ArgumentMatchers.eq(BodyPages.ATHLETE), any(), any()))
                .thenReturn(app.hybrx.dto.MealLogged.of(null));

        org.springframework.test.web.servlet.MvcResult swap = food.mvc.perform(
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/nutrition")
                        .param("meal", "pane e marmellata").param("back", "/dashboard")
                        .header("HX-Request", "true")).andReturn();

        assertThat(swap.getModelAndView().getViewName()).isEqualTo("fragments/nutrition-card :: door");
        String door = TemplatePages.element(BodyPages.Food.card(swap.getModelAndView().getViewName(),
                swap.getModelAndView().getModel()), "class=\"card nutrition-door\"");
        assertThat(door).contains(">Effettive<").contains("671 / 2200");
    }

    @Test
    @DisplayName("senza modello niente +, e il collegamento prende la riga intera")
    void withoutTheModelNoPlus() throws Exception {
        HomePages home = new HomePages();
        when(home.nutrition.isEstimateAvailable()).thenReturn(false);

        String main = home.render(Map.of());

        String door = TemplatePages.element(main, "class=\"card nutrition-door\"");
        assertThat(door).doesNotContain("nutrition-door-add").contains("nutrition-door-alone");
        assertThat(main).doesNotContain("<dialog class=\"checkin-dialog\" id=\"pasto\"");
    }

    @Test
    @DisplayName("?pasto sulla home apre il foglio del pasto, e l'avviso del peso apre il foglio della pesata")
    void theSheetsOpenFromTheHome() throws Exception {
        HomePages home = new HomePages();
        String main = home.render(Map.of(), "pasto", "true");
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(TheWeightSheetComesBackAsTypedTest.sheet(main, "pasto")))
                .contains("open").contains("data-sheet-autoopen-drop=\"pasto\"");

        HomePages due = new HomePages();
        when(due.weights.reminderDue(any())).thenReturn(true);
        List<?> banners = (List<?>) due.model(Map.of()).getAttribute("setupBanners");
        assertThat(banners).extracting(banner -> ((app.hybrx.dto.SetupBanner) banner).href())
                .contains("/weight?pesa=true#pesa");
    }
}
