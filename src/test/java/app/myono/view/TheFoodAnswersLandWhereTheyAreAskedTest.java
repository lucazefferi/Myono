package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.myono.dto.MealLogged;

/**
 * <b>Ogni risposta del cibo arriva dove la pagina la aspetta</b> (taglio 6, verifica delle prove, 26/09).
 *
 * <p>Le risposte e i loro bersagli stanno in due file: il controller dice {@code HX-Retarget: #fix-…-error}, il
 * template scrive {@code id="fix-…-error"}; il modulo del pasto dice {@code hx-target="#nutrition"} - nel foglio di
 * {@code /diet} e, dal 27/09, nella piega del monitor della home - e il contenitore si chiama così. Le prove guardavano un lato solo: rinominare un id nel template
 * spegneva il rifiuto senza una parola, con il salva che girava (V9, V9b), e un {@code hx-target} che punta a
 * un contenitore che sulla home non c'è registrava il pasto, lo pagava, e la home non cambiava (V13). Qui si
 * legano i due lati sulla pagina resa: ogni {@code hx-target} ha il suo elemento, e ogni {@code HX-Retarget}
 * che il controller manda nomina un id della pagina da cui il foglio è partito.
 *
 * <p>E i due comportamenti che senza script o con la foto si provavano in un caso solo: la foto si toglie solo
 * quando il rifiuto è della foto (V22), e i redirect senza script tornano dove l'atleta era (V25).
 */
class TheFoodAnswersLandWhereTheyAreAskedTest {

    private static final Pattern TARGET = Pattern.compile("\\bhx-target=\"#([\\w-]+)\"");

    @Test
    @DisplayName("ogni hx-target di /diet e della home nomina un elemento che c'è")
    void everyTargetExists() throws Exception {
        String diet = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());
        String home = new HomePages().render(Map.of());
        for (String page : new String[] {diet, home}) {
            Matcher target = TARGET.matcher(page);
            int seen = 0;
            while (target.find()) {
                seen++;
                assertThat(page).as("hx-target=\"#%s\"", target.group(1))
                        .containsPattern("\\bid=\"" + Pattern.quote(target.group(1)) + "\"");
            }
            assertThat(seen).isPositive();
        }
        assertThat(TheWeightSheetComesBackAsTypedTest.opening(TemplatePages.element(
                where(home, "pasto", true), "<form class=\"meal-form\"")))
                .as("il pasto della home - nel monitor dal 27/09, sempre aperto dal 07/12 - scambia il monitor della home")
                .contains("hx-target=\"#nutrition\"");
    }

    /**
     * Dove un modulo sta sulla pagina: il suo foglio, e sulla home il pasto nella casella del monitor (27/09:
     * «Registra un pasto deve rimanere in home col monitor come era prima»; sempre aperta dal 07/12).
     */
    private static String where(String page, String id, boolean home) {
        if (home && id.equals("pasto")) {
            String fold = TemplatePages.element(page, "<div class=\"meal-log\" id=\"pasto\"");
            assertThat(fold).as("la casella del pasto sulla home").isNotEmpty();
            return fold;
        }
        return TheWeightSheetComesBackAsTypedTest.sheet(page, id);
    }

    @Test
    @DisplayName("il posto della frase di un rifiuto è nel foglio che l'ha mandato: pasto, correzione, obiettivi")
    void everyRetargetExists() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        when(food.nutrition.correct(eq(BodyPages.ATHLETE), eq(BodyPages.Food.RISO), any()))
                .thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");
        String diet = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());
        String home = new HomePages().render(Map.of());

        String[][] asked = {
                {"/nutrition", "pasto", "diet"},
                {"/nutrition", "pasto", "home"},
                {"/nutrition/" + BodyPages.Food.RISO + "/correct", "fix-" + BodyPages.Food.RISO, "diet"},
                {"/nutrition/targets", "obiettivi", "diet"},
                {"/nutrition/" + BodyPages.Food.RISO + "/correct", "fix-" + BodyPages.Food.RISO, "home"},
                {"/nutrition/targets", "obiettivi", "home"}};
        for (String[] one : asked) {
            var request = one[0].equals("/nutrition")
                    ? MockMvcRequestBuilders.multipart(one[0]).param("meal", "pasta")
                    : MockMvcRequestBuilders.post(one[0]).param("description", "riso").param("kcal", "99999");
            if (one[2].equals("home")) {
                request = request.param("back", "/dashboard");
            }
            MvcResult refused = food.mvc.perform(request.header("HX-Request", "true")).andReturn();
            String retarget = refused.getResponse().getHeader("HX-Retarget");
            assertThat(retarget).as(one[0]).isEqualTo("#" + one[1] + "-error");
            String sheet = where(one[2].equals("home") ? home : diet, one[1], one[2].equals("home"));
            assertThat(sheet).as("%s: il posto della frase dentro al foglio %s", one[0], one[1])
                    .contains("id=\"" + retarget.substring(1) + "\"");
        }
    }

    @Test
    @DisplayName("con lo script la foto si toglie solo quando il rifiuto è della foto")
    void thePhotoGoesOnlyWhenItIsTheReason() throws Exception {
        MockMultipartFile photo = new MockMultipartFile("photo", "piatto.jpg", "image/jpeg", new byte[] {1, 2, 3});
        for (String[] refusal : new String[][] {{"nutrition.error.providerDown", "false"},
                {"nutrition.error.notReadable", "true"}, {"photo.error.tooMany", "true"}}) {
            BodyPages.Food food = new BodyPages.Food();
            when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed(refusal[0]));
            when(food.photos.from(any(), any())).thenReturn(new app.myono.controller.PhotoIntake.Taken(java.util.List.of(),
                    refusal[0].startsWith("photo.") ? refusal[0] : null));

            MvcResult refused = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").file(photo)
                    .param("meal", "pasta").header("HX-Request", "true")).andReturn();

            assertThat(refused.getModelAndView().getModel().get("photoAgain")).as(refusal[0])
                    .isEqualTo(Boolean.parseBoolean(refusal[1]));
        }
    }

    @Test
    @DisplayName("senza script ogni risposta torna dove l'atleta era: /diet, i suoi pasti, o la home")
    void withoutAScriptEveryAnswerGoesBack() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.ok());
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn(null);

        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pasta"))
                .redirect()).isEqualTo("/diet#pasti");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pasta")
                .param("back", "/dashboard")).redirect()).as("dalla home, il monitor: dal 02/10 non c'e' piu' il parere sul pasto da leggere nella piega")
                .isEqualTo("/dashboard#nutrition");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pasta")
                .param("back", "https://altrove.example")).redirect()).as("un posto fuori dall'elenco è /diet")
                .isEqualTo("/diet#pasti");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/targets").param("kcal", "2100"))
                .redirect()).isEqualTo("/diet#nutrition");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/" + BodyPages.Food.RISO + "/delete"))
                .redirect()).isEqualTo("/diet#nutrition");
        // Dal 27/09 il monitor è anche sulla home, e ogni suo modulo dice da dove viene.
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/targets").param("kcal", "2100")
                .param("back", "/dashboard")).redirect()).isEqualTo("/dashboard#nutrition");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/" + BodyPages.Food.RISO + "/delete")
                .param("back", "/dashboard")).redirect()).isEqualTo("/dashboard#nutrition");
        when(food.users.updateMacroTargets(eq(BodyPages.ATHLETE), any())).thenReturn("nutrition.targets.error.range");
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/targets").param("kcal", "90000")
                .param("back", "/dashboard")).redirect()).as("un rifiuto degli obiettivi dalla home riapre il foglio sulla home")
                .isEqualTo("/dashboard?obiettivi=true#obiettivi");
        when(food.nutrition.correct(eq(BodyPages.ATHLETE), eq(BodyPages.Food.RISO), any()))
                .thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.post("/nutrition/" + BodyPages.Food.RISO + "/correct")
                .param("description", "riso").param("back", "/dashboard")).redirect())
                .isEqualTo("/dashboard?correggi=" + BodyPages.Food.RISO + "#fix-" + BodyPages.Food.RISO);

        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pasta")
                .param("back", "/dashboard")).redirect()).as("un rifiuto dalla home riapre il foglio sulla home")
                .isEqualTo("/dashboard?pasto=true#pasto");
    }
}
