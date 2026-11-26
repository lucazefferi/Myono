package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.myono.controller.PhotoIntake;
import app.myono.dto.MealLogged;

/**
 * Il pasto, la correzione e gli obiettivi sono fogli (15b), e un rifiuto con lo script <b>non scambia il
 * foglio</b> (taglio 6, 26/09).
 *
 * <p>Il testo scritto e la foto scelta restano dove sono: il server risponde 200 con la sola frase, e
 * {@code HX-Retarget} e {@code HX-Reswap} la mettono nel posto dell'errore di quel foglio. Quale foglio lo
 * dice il metodo che risponde, mai il browser. Senza script il redirect riapre il foglio con quello che
 * era stato scritto, e dice che la foto va scelta di nuovo: un file non viaggia nel flash. Il foglio del
 * pasto ha due salva - «Registra» e «Analizza foto» - e l'attesa li spegne tutti e due: {@code find}
 * di htmx è un {@code querySelector}, un elemento solo, e con una foto il primo è nascosto (critica della
 * pagina, E2: due tocchi, due stime pagate).
 */
class AMealIsASheetTest {

    @Test
    @DisplayName("il foglio del pasto: la foto e il testo nel modulo, due salva e l'attesa che li spegne tutti e due")
    void theMealSheet() {
        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(
                BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model()), "pasto");

        String form = TemplatePages.element(sheet, "<form");
        assertThat(form).contains("hx-post=\"/nutrition\"").contains("hx-encoding=\"multipart/form-data\"")
                .contains("enctype=\"multipart/form-data\"").contains("hx-target=\"#nutrition\"")
                .contains("hx-swap=\"outerHTML\"")
                .contains("hx-disabled-elt=\"find .meal-log-save, find .meal-analyse\"")
                .contains("hx-indicator=\"#meal-status\"");
        assertThat(form).contains("type=\"file\"").contains("name=\"photo\"").contains("data-chosen-name")
                .contains("data-chosen-clear").contains("id=\"pasto-error\"").contains("id=\"meal-status\"")
                .contains("Con le quantità, anche a occhio.")
                .as("la frase del costo è tolta (Luca, 16/11: «limita quel testo dalla sezione inserire nuovo pasto»)")
                .doesNotContain("Ogni pasto registrato usa una interazione AI");
        assertThat(form).containsPattern("<button class=\"btn btn-primary checkin-submit meal-log-save\" type=\"submit\"")
                .containsPattern("<button class=\"btn btn-primary checkin-submit meal-analyse\" type=\"submit\" hidden");
    }

    @Test
    @DisplayName("con lo script, un pasto respinto risponde con la sola frase, dentro al foglio che l'ha mandato")
    void aRefusalStaysInTheSheet() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed("nutrition.error.providerDown"));

        MvcResult answer = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition")
                .param("meal", "pasta al pomodoro").header("HX-Request", "true")).andReturn();

        assertThat(answer.getResponse().getStatus()).isEqualTo(200);
        assertThat(answer.getResponse().getHeader("HX-Retarget")).isEqualTo("#pasto-error");
        assertThat(answer.getResponse().getHeader("HX-Reswap")).isEqualTo("innerHTML");
        assertThat(answer.getModelAndView().getViewName()).isEqualTo("fragments/nutrition-card :: sheetError");
        String said = BodyPages.Food.card(answer.getModelAndView().getViewName(), answer.getModelAndView().getModel());
        assertThat(said).containsPattern("<p class=\"alert alert-error\" data-arrive-here>Non è stato possibile fare la stima")
                .doesNotContain("nutrition-today").doesNotContain("data-photo-again");
    }

    @Test
    @DisplayName("una foto respinta lo dice, e il foglio la toglie: rimandarla la farebbe pagare di nuovo")
    void aRefusedPhotoIsDropped() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.photos.from(any(), any())).thenReturn(new PhotoIntake.Taken(List.of(), "photo.error.notAnImage"));
        MockMultipartFile photo = new MockMultipartFile("photo", "IMG_2307.heic", "image/heic", new byte[] {1, 2});

        MvcResult htmx = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").file(photo)
                .header("HX-Request", "true")).andReturn();
        String said = BodyPages.Food.card(htmx.getModelAndView().getViewName(), htmx.getModelAndView().getModel());
        assertThat(said).contains("data-photo-again").contains("La foto va scelta di nuovo.");

        BodyPages.Answer plain = BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition")
                .file(photo).param("meal", "risotto"));
        assertThat(plain.redirect()).isEqualTo("/diet?pasto=true#pasto");
        assertThat(plain.flash()).containsEntry("nutritionSheet", "pasto").containsEntry("mealTyped", "risotto")
                .containsEntry("photoAgain", true);
    }

    @Test
    @DisplayName("senza script: il foglio riaperto; la correzione e gli obiettivi con il loro foglio; dalla home, la home")
    void withoutAScriptTheSheetReopens() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed("nutrition.error.tooLong"));
        when(food.nutrition.correct(eq(BodyPages.ATHLETE), eq(BodyPages.Food.RISO), any()))
                .thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");

        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "x"))
                .redirect()).isEqualTo("/diet?pasto=true#pasto");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "x")
                .param("back", "/dashboard")).redirect()).isEqualTo("/dashboard?pasto=true#pasto");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "x")
                .param("back", "//altrove.example")).redirect()).as("un indirizzo che non è nella lista è /diet")
                .isEqualTo("/diet?pasto=true#pasto");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/" + BodyPages.Food.RISO + "/correct")
                .param("description", "riso")).redirect())
                .isEqualTo("/diet?correggi=" + BodyPages.Food.RISO + "#fix-" + BodyPages.Food.RISO);
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/targets").param("kcal", "90000"))
                .redirect()).isEqualTo("/diet?obiettivi=true#obiettivi");
    }

    @Test
    @DisplayName("riusciti: il contenitore intero, sulla pagina e sulla home; senza script la pagina da cui si è partiti")
    void successGoesBackWhereItCameFrom() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.ok());

        MvcResult page = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").param("meal", "x")
                .header("HX-Request", "true")).andReturn();
        assertThat(page.getModelAndView().getViewName()).isEqualTo("fragments/nutrition-card :: nutritionCard");
        MvcResult home = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").param("meal", "x")
                .param("back", "/dashboard").header("HX-Request", "true")).andReturn();
        assertThat(home.getModelAndView().getViewName()).isEqualTo("fragments/nutrition-card :: nutritionCard");
        String monitor = BodyPages.Food.card(home.getModelAndView().getViewName(), home.getModelAndView().getModel());
        assertThat(monitor).contains("id=\"nutrition\"")
                .as("nessun commento del coach sotto al pasto, dal 02/10").doesNotContain("meal-advice");

        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "x"))
                .redirect()).isEqualTo("/diet#pasti");
        // Dalla home, sul monitor, dove le cifre sono cambiate. Fino al 02/10 sulla piega del pasto, dove arrivava il
        // parere del coach sul pasto, tolto (TheMealLogIsInTheMonitorTest).
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "x")
                .param("back", "/dashboard")).redirect()).isEqualTo("/dashboard#nutrition");
    }

    @Test
    @DisplayName("gli obiettivi e la correzione respinti con lo script: la frase nel loro foglio")
    void theOtherSheetsToo() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");
        when(food.nutrition.correct(eq(BodyPages.ATHLETE), eq(BodyPages.Food.RISO), any()))
                .thenReturn(MealLogged.failed("nutrition.error.providerDown"));

        assertThat(food.mvc.perform(MockMvcRequestBuilders.post("/nutrition/targets").param("kcal", "90000")
                .header("HX-Request", "true")).andReturn().getResponse().getHeader("HX-Retarget"))
                .isEqualTo("#obiettivi-error");
        assertThat(food.mvc.perform(MockMvcRequestBuilders.post("/nutrition/" + BodyPages.Food.RISO + "/correct")
                .param("description", "riso").header("HX-Request", "true")).andReturn().getResponse()
                .getHeader("HX-Retarget")).isEqualTo("#fix-" + BodyPages.Food.RISO + "-error");
    }

    @Test
    @DisplayName("?pasto, ?correggi, ?obiettivi, ?settimana aprono il loro foglio; un pasto che non è di oggi o d'altri niente")
    void theParametersOpenTheSheets() {
        for (String[] asked : new String[][] {{"pasto", "true", "pasto"}, {"obiettivi", "true", "obiettivi"},
                {"settimana", "true", "settimana"}, {"correggi", BodyPages.Food.RISO.toString(), "fix-" + BodyPages.Food.RISO}}) {
            String page = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of(), asked[0], asked[1]).model());
            String sheet = TheWeightSheetComesBackAsTypedTest.sheet(page, asked[2]);
            assertThat(TheWeightSheetComesBackAsTypedTest.opening(sheet)).as(asked[0]).contains("open")
                    .contains("data-sheet-autoopen-drop=\"" + asked[0] + "\"");
            assertThat(page.split("data-sheet-autoopen=", -1).length - 1).isEqualTo(1);
        }
        for (String stranger : new String[] {UUID.randomUUID().toString(), "abc"}) {
            BodyPages.Answer answer = new BodyPages.Diet().get(Map.of(), "correggi", stranger);
            assertThat(answer.status()).as("«%s»: la pagina, non un errore", stranger).isEqualTo(200);
            assertThat(BodyPages.render("diet/index", answer.model())).doesNotContain("data-sheet-autoopen=");
        }
    }
}
