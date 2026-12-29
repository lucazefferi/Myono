package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import app.myono.dto.MealLogged;

/**
 * <b>«Registra un pasto» è dentro al monitor, sulla home, come era prima</b> (Luca, 27/09: <i>«Registra un pasto
 * deve rimanere in home col monitor come era prima, al massimo migliora un po la grafica basandoti sulle nuove
 * grafiche»</i>).
 *
 * <p>Dal taglio 6 (26/09) il pasto dalla home si scriveva in un foglio dal basso, aperto dal {@code +} della riga
 * «Alimentazione» sopra al monitor. Prima del taglio era una piega in fondo alla carta delle cifre: la riga «+
 * Registra un pasto» che si apre sul posto, e dentro una riga sola - la macchina fotografica, la casella con la
 * foto scelta nel segnaposto e la X grigia che la toglie, l'invio. Torna quella, con i segni della casa di oggi;
 * il {@code +} sulla riga «Alimentazione» se ne va (due modi della stessa cosa a due palmi), e su {@code /diet}
 * resta il foglio. <b>Il modulo è uno</b>: la piega e il foglio rendono lo stesso frammento
 * ({@code nutrition-card :: mealForm}), così la foto, il segnaposto, la X, il limite del testo e i bersagli di
 * htmx non possono andare per due strade.
 *
 * <p><b>Dal 07/12 non è più una piega: la casella è sempre aperta</b> (Luca, con la cattura della piega aperta: <i>«Box di
 * testo, icona foto e invio sempre aperti nel box alimentazione, elimina le scritte sopra e sotto»</i>). Niente riga «+
 * Registra un pasto», niente frase delle quantità: la tessera rosa è la riga, con «Inserisci pasto» in grigio nella
 * casella. Il rifiuto di un pasto arriva nel suo posto sotto la riga, con o senza script.
 */
class TheMealLogIsInTheMonitorTest {

    /** The field with words in it. */
    private static final String WRITTEN = "name=\"meal\"[^>]*>[^<]";

    /** La casella del pasto, dal suo tag d'apertura alla chiusura. */
    private static String fold(String page) {
        return TemplatePages.element(page, "<div class=\"meal-log\" id=\"pasto\"");
    }

    private static String opening(String element) {
        return element.substring(0, element.indexOf('>') + 1);
    }

    @Test
    @DisplayName("sulla home la casella è nella carta delle cifre, sempre aperta: niente riga da aprire, niente + e niente foglio")
    void theFoldIsAtTheFootOfTheMonitor() throws Exception {
        String main = new HomePages().render(Map.of());

        String today = TemplatePages.element(main, "<section class=\"nutrition-today\"");
        String fold = fold(today);
        assertThat(fold).as("la casella dentro alla carta delle cifre").isNotEmpty();
        assertThat(today.indexOf("class=\"macro-rings\"")).isPositive().as("sotto gli anelli").isLessThan(today.indexOf("class=\"meal-log\""));
        assertThat(today).as("non è più una piega (07/12)").doesNotContain("<details class=\"meal-log\"");
        assertThat(fold).doesNotContain("<summary").doesNotContain("meal-log-plus").doesNotContain("Registra un pasto<");
        assertThat(opening(TemplatePages.element(fold, "<textarea name=\"meal\"")))
                .as("in grigio nella casella (Luca, 07/12: «Dentro il box di testo, in grigio \"inserisci pasto\"»)")
                .contains("placeholder=\"Inserisci pasto\"").contains("aria-label=\"Inserisci pasto\"");
        assertThat(fold).as("niente scritte sotto").doesNotContain("meal-help").doesNotContain("class=\"meal-past");

        assertThat(main).as("la riga «Alimentazione» non c'è più (Luca, 29/09)").doesNotContain("nutrition-door");
        assertThat(main).as("sulla home il pasto non è più un foglio").doesNotContain("<dialog class=\"checkin-dialog\" id=\"pasto\"");
        assertThat(main.split("id=\"pasto\"", -1).length - 1).isEqualTo(1);
    }

    @Test
    @DisplayName("dentro, una riga sola: la macchina fotografica, la casella con la X, l'invio; il modulo manda la foto")
    void oneRowAndThePhotoTravels() throws Exception {
        String form = TemplatePages.element(fold(new HomePages().render(Map.of())), "<form");

        assertThat(opening(form)).contains("action=\"/nutrition\"").contains("method=\"post\"")
                .contains("enctype=\"multipart/form-data\"").contains("hx-post=\"/nutrition\"")
                .contains("hx-encoding=\"multipart/form-data\"").contains("hx-target=\"#nutrition\"")
                .contains("hx-swap=\"outerHTML\"").contains("hx-indicator=\"#meal-status\"")
                .contains("hx-disabled-elt=\"find .meal-send, find .meal-analyse\"");
        assertThat(form).contains("name=\"back\" value=\"/dashboard\"").contains("id=\"pasto-error\"")
                .contains("id=\"meal-status\"")
                .as("la frase del costo è tolta (Luca, 16/11: «limita quel testo dalla sezione inserire nuovo pasto»)")
                .doesNotContain("Ogni pasto registrato usa una interazione AI");

        String row = TemplatePages.element(form, "<div class=\"meal-row-fields\"");
        int camera = row.indexOf("<label class=\"meal-photo\"");
        int field = row.indexOf("<span class=\"meal-field\"");
        int send = row.indexOf("<button class=\"meal-send\" type=\"submit\"");
        assertThat(camera).as("la macchina fotografica").isPositive();
        assertThat(field).as("poi la casella").isGreaterThan(camera);
        assertThat(send).as("poi l'invio, sulla stessa riga").isGreaterThan(field);
        assertThat(row).containsPattern("<input type=\"file\" id=\"meal-photo\" name=\"photo\" accept=\"image/\\*\" multiple[^>]*>");
        String text = opening(TemplatePages.element(row, "<textarea name=\"meal\""));
        assertThat(text).as("il nome della foto nel segnaposto, il valore vuoto: viaggia al modello come parole")
                .contains("data-chosen-name").contains("placeholder=\"Inserisci pasto\"");
        assertThat(row).doesNotContainPattern(WRITTEN);
        // Since 29/12 a text that grows to three lines, and the return key still sends (Davide: «si allunga se aumentano le
        // righe, fino a massimo 3 righe»).
        assertThat(text).contains("rows=\"1\"").contains("data-grows=\"send\"").contains("enterkeyhint=\"send\"");
        assertThat(TemplatePages.element(row, "<button type=\"button\" class=\"meal-photo-clear\""))
                .as("la X grigia: non spedisce, nascosta finché non c'è una foto").contains("data-chosen-clear").contains(" hidden");
        assertThat(form).containsPattern("<button class=\"btn btn-primary meal-analyse\" type=\"submit\" hidden");
    }

    @Test
    @DisplayName("il rifiuto di un pasto torna nella casella con le parole scritte; quello degli obiettivi no")
    void itOpensWhenThereIsSomethingToRead() throws Exception {
        String refused = new HomePages().render(Map.of("nutritionError", "nutrition.error.providerDown",
                "nutritionSheet", "pasto", "mealTyped", "pasta al pomodoro"));
        String fold = fold(refused);
        assertThat(TemplatePages.element(fold, "<div id=\"pasto-error\""))
                .containsPattern("<p class=\"alert alert-error\" data-arrive-here>Non è stato possibile fare la stima");
        assertThat(fold).contains(">pasta al pomodoro</textarea>");

        assertThat(fold(new HomePages().render(Map.of(), "pasto", "true"))).as("?pasto, senza script").isNotEmpty();
        String targets = fold(new HomePages().render(Map.of("nutritionError", "nutrition.targets.error.range",
                "nutritionSheet", "obiettivi")));
        assertThat(targets).as("un rifiuto degli obiettivi non scrive nella casella").doesNotContain("alert-error")
                .doesNotContainPattern(WRITTEN);
    }

    @Test
    @DisplayName("con lo script: un pasto riuscito torna con la casella vuota, il rifiuto arriva nel suo posto della casella")
    void withAScriptTheAnswersLandInTheFold() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.ok());
        MvcResult swap = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pane")
                .param("back", "/dashboard").header("HX-Request", "true")).andReturn();
        String card = BodyPages.Food.card(swap.getModelAndView().getViewName(), swap.getModelAndView().getModel());
        // Fino al 02/10 restava aperta, con il parere del coach sul pasto sotto al modulo: tolto (Luca, «Elimina questo
        // commento automatico che parte a ogni caricamento di un pasto»). Il pasto è nelle cifre sopra.
        assertThat(fold(card)).doesNotContainPattern(WRITTEN);
        assertThat(card).doesNotContain("meal-advice");

        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        MvcResult refused = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pane")
                .param("back", "/dashboard").header("HX-Request", "true")).andReturn();
        String retarget = refused.getResponse().getHeader("HX-Retarget");
        assertThat(retarget).isEqualTo("#pasto-error");
        assertThat(fold(new HomePages().render(Map.of()))).contains("id=\"" + retarget.substring(1) + "\"");
    }

    @Test
    @DisplayName("senza script il pasto torna sulla home: riuscito sul monitor, respinto sulla casella con la frase")
    void withoutAScriptItComesBackToTheFold() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.ok());
        BodyPages.Answer done = BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition")
                .param("meal", "pane").param("back", "/dashboard"));
        assertThat(done.redirect()).isEqualTo("/dashboard#nutrition");
        assertThat(done.flash()).doesNotContainKey("nutritionAdvice");

        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pane")
                .param("back", "/dashboard")).redirect()).isEqualTo("/dashboard?pasto=true#pasto");
    }

    @Test
    @DisplayName("senza modello niente casella, e niente pasto passato")
    void withoutTheModelNoFold() throws Exception {
        HomePages home = new HomePages();
        when(home.nutrition.isEstimateAvailable()).thenReturn(false);
        String main = home.render(Map.of());
        assertThat(fold(main)).isEmpty();
        assertThat(main).doesNotContain("nutrition-door").doesNotContain("class=\"meal-past");
    }

    /**
     * Un modulo solo: la piega della home e il foglio di {@code /diet} rendono lo stesso frammento, e nel sorgente
     * il modulo del pasto è scritto una volta.
     */
    @Test
    @DisplayName("un modulo solo, per la piega e per il foglio")
    void oneForm() throws IOException {
        String source = Files.readString(Path.of("src/main/resources/templates/fragments/nutrition-card.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", " ");
        assertThat(count(source, "th:action=\"@{/nutrition}\"")).as("il modulo del pasto nel sorgente").isEqualTo(1);
        assertThat(count(source, "data-chosen-name")).isEqualTo(1);
        assertThat(count(source, "data-chosen-clear")).isEqualTo(1);
        assertThat(count(source, "~{fragments/nutrition-card :: mealForm(")).as("la piega e il foglio").isEqualTo(2);

        String sheet = TheWeightSheetComesBackAsTypedTest.sheet(
                BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model()), "pasto");
        assertThat(TemplatePages.element(sheet, "<div class=\"meal-row-fields\""))
                .as("nel foglio la riga senza l'invio: il salva sta in fondo").doesNotContain("meal-send");
        assertThat(sheet).as("nel foglio il segnaposto con l'esempio, e la frase delle quantità").contains("placeholder=\"O scrivi:")
                .contains("meal-help");
    }

    /**
     * La grafica, chiesta alla cascata sulla catena vera: la macchina fotografica e l'invio con la regola comune dei
     * bottoni (metallo bombato, fianco da quattro), l'invio pieno nell'accento; con e senza script.
     */
    @Test
    @DisplayName("la grafica: la macchina fotografica e l'invio bottoni della casa")
    void theHouseSigns() throws IOException {
        List<Cascade.El> fold = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "section.nutrition-today", "div.nutrition-frame", "div.meal-slot", "div#pasto.meal-log");
        List<Cascade.El> row = with(with(with(fold, "form.meal-form"), "div.meal-log-body"), "div.meal-row-fields");
        List<Cascade.El> camera = with(row, "label.meal-photo");
        List<Cascade.El> send = with(row, "button.meal-send");
        Cascade dark = Cascade.app();
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(dark.winner(row, "display", where).value()).isEqualTo("flex");
            for (List<Cascade.El> button : List.of(camera, send)) {
                assertThat(Cascade.px(dark.winner(button, "width", where))).as("%s", button).isEqualTo(44);
                assertThat(Cascade.px(dark.winner(button, "height", where))).as("%s", button).isEqualTo(44);
                assertThat(dark.winner(button, "flex-shrink", where).value()).as("%s non cede", button).isEqualTo("0");
                assertThat(dark.winner(button, "background", where).value()).as("%s", button).isEqualTo("var(--button-face)");
                assertThat(dark.winner(button, "box-shadow", where).value()).as("%s", button).contains("var(--button-edge)")
                        .contains("var(--button-bevel)");
            }
            assertThat(dark.winner(send, "--solid", where).value()).as("l'invio pieno nell'accento").isEqualTo("var(--accent)");
        }
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }

    private static int count(String text, String what) {
        Matcher m = Pattern.compile(Pattern.quote(what)).matcher(text);
        int n = 0;
        while (m.find()) {
            n++;
        }
        return n;
    }
}
