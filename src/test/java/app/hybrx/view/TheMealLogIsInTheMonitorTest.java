package app.hybrx.view;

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

import app.hybrx.dto.MealLogged;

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
 * <p>La piega si apre da sola quando c'è da leggere: il rifiuto di un pasto (senza script dal flash, con lo
 * script la frase arriva nel suo posto dentro alla piega aperta) e il parere sul piatto appena registrato, che
 * sulla home sta nella piega e non sopra ai pasti.
 */
class TheMealLogIsInTheMonitorTest {

    /** La piega del pasto, dal suo tag d'apertura alla chiusura. */
    private static String fold(String page) {
        return TemplatePages.element(page, "<details class=\"meal-log\"");
    }

    private static String opening(String element) {
        return element.substring(0, element.indexOf('>') + 1);
    }

    @Test
    @DisplayName("sulla home la piega è in fondo alla carta delle cifre, chiusa; niente + sulla riga e niente foglio")
    void theFoldIsAtTheFootOfTheMonitor() throws Exception {
        String main = new HomePages().render(Map.of());

        String today = TemplatePages.element(main, "<section class=\"nutrition-today\"");
        String fold = fold(today);
        assertThat(fold).as("la piega dentro alla carta delle cifre").isNotEmpty();
        assertThat(today.indexOf("class=\"macro-list\"")).as("sotto le barre").isLessThan(today.indexOf("class=\"meal-log\""));
        assertThat(opening(fold)).contains("id=\"pasto\"").doesNotContain(" open");
        assertThat(TemplatePages.element(fold, "<summary")).contains("class=\"meal-log-plus\"").contains("Registra un pasto");

        String door = TemplatePages.element(main, "class=\"card nutrition-door\"");
        assertThat(door).as("la riga porta a /diet, e basta").contains("href=\"/diet\"")
                .doesNotContain("nutrition-door-add").doesNotContain("pasto");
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
                .contains("id=\"meal-status\"").contains("Ogni pasto registrato usa una interazione AI");

        String row = TemplatePages.element(form, "<div class=\"meal-row-fields\"");
        int camera = row.indexOf("<label class=\"meal-photo\"");
        int field = row.indexOf("<span class=\"meal-field\"");
        int send = row.indexOf("<button class=\"meal-send\" type=\"submit\"");
        assertThat(camera).as("la macchina fotografica").isPositive();
        assertThat(field).as("poi la casella").isGreaterThan(camera);
        assertThat(send).as("poi l'invio, sulla stessa riga").isGreaterThan(field);
        assertThat(row).containsPattern("<input type=\"file\" id=\"meal-photo\" name=\"photo\" accept=\"image/\\*\" multiple>");
        String text = opening(TemplatePages.element(row, "<input type=\"text\" name=\"meal\""));
        assertThat(text).as("il nome della foto nel segnaposto, il valore vuoto: viaggia al modello come parole")
                .contains("data-chosen-name").contains("placeholder=\"O scrivi:").doesNotContainPattern("value=\"[^\"]");
        assertThat(TemplatePages.element(row, "<button type=\"button\" class=\"meal-photo-clear\""))
                .as("la X grigia: non spedisce, nascosta finché non c'è una foto").contains("data-chosen-clear").contains(" hidden");
        assertThat(form).containsPattern("<button class=\"btn btn-primary meal-analyse\" type=\"submit\" hidden");
    }

    @Test
    @DisplayName("si apre da sola con il rifiuto di un pasto (con le parole scritte), con il parere, e con ?pasto")
    void itOpensWhenThereIsSomethingToRead() throws Exception {
        String refused = new HomePages().render(Map.of("nutritionError", "nutrition.error.providerDown",
                "nutritionSheet", "pasto", "mealTyped", "pasta al pomodoro"));
        String fold = fold(refused);
        assertThat(opening(fold)).contains(" open");
        assertThat(TemplatePages.element(fold, "<div id=\"pasto-error\""))
                .containsPattern("<p class=\"alert alert-error\" data-arrive-here>Non è stato possibile fare la stima");
        assertThat(fold).contains("value=\"pasta al pomodoro\"");

        String advised = new HomePages().render(Map.of("nutritionAdvice", "Buon piatto: tante proteine."));
        assertThat(opening(fold(advised))).contains(" open");
        assertThat(fold(advised)).as("il parere nella piega, sotto al modulo")
                .containsPattern("<p class=\"meal-advice\" data-arrive-here>Buon piatto: tante proteine.</p>");
        assertThat(TemplatePages.element(advised, "<section class=\"nutrition-meals\"")).as("e non anche sopra ai pasti")
                .doesNotContain("Buon piatto");

        assertThat(opening(fold(new HomePages().render(Map.of(), "pasto", "true")))).as("?pasto, senza script").contains(" open");
        assertThat(opening(fold(new HomePages().render(Map.of("nutritionError", "nutrition.targets.error.range",
                "nutritionSheet", "obiettivi"))))).as("un rifiuto degli obiettivi non la apre").doesNotContain(" open");
    }

    @Test
    @DisplayName("con lo script: il parere arriva nella piega aperta del monitor scambiato, il rifiuto nel suo posto della piega")
    void withAScriptTheAnswersLandInTheFold() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any())).thenReturn(MealLogged.of("Buon piatto."));
        MvcResult swap = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pane")
                .param("back", "/dashboard").header("HX-Request", "true")).andReturn();
        String card = BodyPages.Food.card(swap.getModelAndView().getViewName(), swap.getModelAndView().getModel());
        assertThat(opening(fold(card))).contains(" open");
        assertThat(fold(card)).contains("Buon piatto.");

        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any())).thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        MvcResult refused = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pane")
                .param("back", "/dashboard").header("HX-Request", "true")).andReturn();
        String retarget = refused.getResponse().getHeader("HX-Retarget");
        assertThat(retarget).isEqualTo("#pasto-error");
        assertThat(fold(new HomePages().render(Map.of()))).contains("id=\"" + retarget.substring(1) + "\"");
    }

    @Test
    @DisplayName("senza script il pasto torna sulla home, sulla piega: riuscito con il parere, respinto con la frase")
    void withoutAScriptItComesBackToTheFold() {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any())).thenReturn(MealLogged.of("Buon piatto."));
        BodyPages.Answer done = BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition")
                .param("meal", "pane").param("back", "/dashboard"));
        assertThat(done.redirect()).isEqualTo("/dashboard#pasto");
        assertThat(done.flash()).containsEntry("nutritionAdvice", "Buon piatto.");

        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any())).thenReturn(MealLogged.failed("nutrition.error.providerDown"));
        assertThat(BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pane")
                .param("back", "/dashboard")).redirect()).isEqualTo("/dashboard?pasto=true#pasto");
    }

    @Test
    @DisplayName("senza modello niente piega, e la riga resta la porta")
    void withoutTheModelNoFold() throws Exception {
        HomePages home = new HomePages();
        when(home.nutrition.isEstimateAvailable()).thenReturn(false);
        String main = home.render(Map.of());
        assertThat(fold(main)).isEmpty();
        assertThat(TemplatePages.element(main, "class=\"card nutrition-door\"")).contains("href=\"/diet\"");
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
    }

    /**
     * La grafica, chiesta alla cascata sulla catena vera: il {@code +} disegnato come la casa lo disegna, la riga
     * alta 44; la macchina fotografica e l'invio con la regola comune dei bottoni (metallo bombato, fianco da quattro),
     * l'invio pieno nell'accento; nei due temi, con e senza script.
     */
    @Test
    @DisplayName("la grafica: il + della casa in una riga da 44, la macchina fotografica e l'invio bottoni della casa")
    void theHouseSigns() throws IOException {
        List<Cascade.El> fold = Cascade.chain("html", "body", "main.app-shell", "div#nutrition.nutrition-page",
                "section.nutrition-today", "details#pasto.meal-log");
        List<Cascade.El> summary = with(fold, "summary");
        List<Cascade.El> plus = with(summary, "span.meal-log-plus");
        List<Cascade.El> row = with(with(with(fold, "form.meal-form"), "div.meal-log-body"), "div.meal-row-fields");
        List<Cascade.El> camera = with(row, "label.meal-photo");
        List<Cascade.El> send = with(row, "button.meal-send");
        Cascade dark = Cascade.app();
        Cascade light = ButtonDominoStyleTest.light();
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(Cascade.px(dark.winner(summary, "min-height", where))).as("la riga da 44").isGreaterThanOrEqualTo(44);
            assertThat(Cascade.px(dark.winner(plus, "font-size", where))).as("il glifo non si vede").isZero();
            for (String bar : List.of("::before", "::after")) {
                assertThat(dark.winner(plus, "background", where, bar).value()).as(bar).isEqualTo("currentColor");
                assertThat(dark.winner(plus, "margin", where, bar).value()).as(bar).isEqualTo("auto");
            }
            assertThat(dark.winner(row, "display", where).value()).isEqualTo("flex");
            for (List<Cascade.El> button : List.of(camera, send)) {
                assertThat(Cascade.px(dark.winner(button, "width", where))).as("%s", button).isEqualTo(44);
                assertThat(Cascade.px(dark.winner(button, "height", where))).as("%s", button).isEqualTo(44);
                assertThat(dark.winner(button, "flex-shrink", where).value()).as("%s non cede", button).isEqualTo("0");
                for (Cascade sheet : List.of(dark, light)) {
                    List<Cascade.El> chain = sheet == light ? ButtonDominoStyleTest.inLight(button) : button;
                    assertThat(sheet.winner(chain, "background", where).value()).as("%s", button).isEqualTo("var(--button-face)");
                    assertThat(sheet.winner(chain, "box-shadow", where).value()).as("%s", button).contains("var(--button-edge)")
                            .contains("var(--button-bevel)");
                }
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

    /**
     * Aperta o chiusa, la tessera «Registra un pasto» tiene la scritta ferma e cambia solo il segno (Luca, 29/09, con lo
     * screenshot: «quando aperto la scritta cambia spaziatura e si estende a sinistra»): il binario delle pieghe aperte
     * (bordo e rientro a sinistra, titolo con margine negativo) la spostava. Il segno: «+» chiuso, V rovesciata (il chevron delle altre pieghe) aperto.
     */
    @Test
    @DisplayName("aperta, la testata non si sposta: niente binario, e il + diventa una V rovesciata")
    void theOpenSummaryStaysPut() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".nutrition-actions > .meal-log[open] { padding-left: 16px; border-left: 1px solid transparent; }")
                .contains(".nutrition-actions > .meal-log[open] > summary { margin-left: 0; padding-left: 0; }");
        int at = css.indexOf(".nutrition-actions > .meal-log[open] .meal-log-plus::after {");
        assertThat(at).as("la V rovesciata").isPositive();
        assertThat(css.substring(at, css.indexOf('}', at))).contains("display: block").contains("rotate(-135deg)").doesNotContain("clip-path");
        assertThat(css).contains(".nutrition-actions > .meal-log[open] .meal-log-plus::before { display: none; }");
    }
}
