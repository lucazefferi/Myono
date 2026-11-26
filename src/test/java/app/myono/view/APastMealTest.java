package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.LocalDate;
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
import app.myono.service.NutritionService;

/**
 * <b>«Registra un pasto passato»</b> (Luca, 14/11, sulla segnalazione di un tester: <i>«non riesco a inserire
 * l'allenamento nella giornata precedente [...] Stessa cosa con l'alimentazione»</i>; poi sui mock: <i>«Registra pasto
 * metti un bottone solo "registra pasto passato" che apre selezione ieri o data»</i>, <i>«tienilo che sia un bottone,
 * che si capisca che è un bottone interagibile»</i>).
 *
 * <p><b>Prima</b> il pasto finiva sempre nel giorno in cui lo si scriveva. Adesso sotto la casella c'è un bottone vero;
 * toccato apre Ieri e il calendario del telefono, fino a tre giorni indietro, e il server verifica il giorno. Qui il
 * modulo reso (sulla home e su {@code /diet}), il legame fra quello che il modulo manda e quello che il server prende, il
 * rifiuto di un giorno fuori, e il foglio di stile che lo apre e lo colora nei due stili.
 */
class APastMealTest {

    /** Sabato 26/09 nella casa di prova: ieri il 25, tre giorni fa il 23. */
    private static final LocalDate TODAY = BodyPages.NOW.today();

    private static String fold(String page) {
        return TemplatePages.element(page, "<details class=\"meal-log\"");
    }

    private static String past(String form) {
        return TemplatePages.element(form, "<div class=\"meal-past");
    }

    private static String opening(String element) {
        return element.substring(0, element.indexOf('>') + 1);
    }

    @Test
    @DisplayName("sotto la casella un bottone vero con il calendario, chiuso; dentro Oggi, Ieri, Scegli la data, il calendario da tre giorni fa a ieri e la frase per giorno")
    void theButtonUnderTheField() throws Exception {
        String form = TemplatePages.element(fold(new HomePages().render(Map.of())), "<form");
        String past = past(form);

        assertThat(past).as("nel modulo del pasto").isNotEmpty();
        assertThat(form.indexOf("class=\"meal-row-fields\"")).as("sotto la casella")
                .isLessThan(form.indexOf("class=\"meal-past"));
        assertThat(form.indexOf("class=\"meal-past")).as("sopra al come e al costo").isLessThan(form.indexOf("meal-help"));
        assertThat(opening(past)).doesNotContain("is-open");

        String toggle = TemplatePages.element(past, "<button type=\"button\"");
        assertThat(opening(toggle)).as("un bottone che non spedisce, con la sua materia")
                .contains("btn btn-secondary").contains("data-meal-past-toggle").contains("aria-expanded=\"false\"")
                .contains("aria-controls=\"meal-past-choice\"");
        assertThat(toggle).as("il calendario davanti").contains("<svg class=\"ico\"")
                .contains("Registra un pasto passato").contains("Pasto di un altro giorno");

        assertThat(past).containsPattern("<input type=\"radio\" name=\"when\" value=\"today\" autocomplete=\"off\" checked")
                .containsPattern("<input type=\"radio\" name=\"when\" value=\"yesterday\" autocomplete=\"off\">")
                .containsPattern("<input type=\"radio\" name=\"when\" value=\"date\" autocomplete=\"off\">")
                .contains(">Oggi<").contains(">Ieri<").contains(">Scegli la data<");
        String day = opening(TemplatePages.element(past, "<input type=\"date\""));
        assertThat(day).contains("name=\"day\"").contains("min=\"2026-09-23\"").contains("max=\"2026-09-25\"")
                .doesNotContain("is-chosen").doesNotContainPattern("value=\"[^\"]");

        assertThat(past).as("senza script la frase che non sa il giorno, visibile")
                .containsPattern("<span data-meal-past-says=\"\">Fino a tre giorni indietro\\. Il pasto va nel totale di quel giorno");
        assertThat(past).containsPattern("<span data-meal-past-says=\"2026-09-25\" hidden=\"hidden\">Fino a tre giorni indietro\\. "
                + "Il pasto va nel totale di ieri, e il coach rilegge quella giornata\\.")
                .containsPattern("data-meal-past-says=\"2026-09-24\"[^>]*>[^<]*totale di giovedì 24,")
                .containsPattern("data-meal-past-says=\"2026-09-23\"[^>]*>[^<]*totale di mercoledì 23,");
    }

    @Test
    @DisplayName("lo stesso modulo nel foglio di /diet")
    void theSameOnTheFoodPage() {
        String page = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());
        String sheet = TemplatePages.element(page, "<dialog class=\"checkin-dialog\" id=\"pasto\"");
        assertThat(past(sheet)).contains("data-meal-past-toggle").contains("name=\"when\"").contains("name=\"day\"");
    }

    /**
     * Un legame fra due file si prova sui due lati: ogni scelta che il modulo manda il server la prende, e il calendario
     * finisce dove il server smette di prendere.
     */
    @Test
    @DisplayName("ogni scelta del modulo è un giorno che il server prende, e il calendario si ferma dove si ferma il server")
    void whatTheFormSendsTheServerTakes() throws Exception {
        String past = past(TemplatePages.element(fold(new HomePages().render(Map.of())), "<form"));
        List<String> values = new ArrayList<>();
        Matcher radio = Pattern.compile("name=\"when\" value=\"([^\"]+)\"").matcher(past);
        while (radio.find()) {
            values.add(radio.group(1));
        }
        assertThat(values).containsExactly("today", "yesterday", "date");
        assertThat(NutritionService.dayOfMeal(TODAY, "today", "")).isEqualTo(TODAY);
        assertThat(NutritionService.dayOfMeal(TODAY, "yesterday", "")).isEqualTo(TODAY.minusDays(1));

        String day = opening(TemplatePages.element(past, "<input type=\"date\""));
        LocalDate min = LocalDate.parse(attribute(day, "min"));
        LocalDate max = LocalDate.parse(attribute(day, "max"));
        assertThat(NutritionService.dayOfMeal(TODAY, "date", min.toString())).isEqualTo(min);
        assertThat(NutritionService.dayOfMeal(TODAY, "date", max.toString())).isEqualTo(max);
        assertThat(NutritionService.dayOfMeal(TODAY, "date", min.minusDays(1).toString())).isNull();
        assertThat(min).isEqualTo(TODAY.minusDays(NutritionService.DAYS_BACK));
    }

    @Test
    @DisplayName("il giorno scelto arriva al pasto")
    void theDayReachesTheMeal() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        LocalDate yesterday = TODAY.minusDays(1);
        when(food.nutrition.dayOfMeal(BodyPages.ATHLETE, "yesterday", null)).thenReturn(yesterday);
        when(food.nutrition.log(eq(BodyPages.ATHLETE), any(), any(), any())).thenReturn(MealLogged.ok());

        food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pane e marmellata")
                .param("when", "yesterday").header("HX-Request", "true")).andReturn();

        verify(food.nutrition).log(eq(BodyPages.ATHLETE), eq("pane e marmellata"), any(), eq(yesterday));
    }

    @Test
    @DisplayName("un giorno fuori si rifiuta prima di leggere la foto: con lo script la frase nel suo posto, senza la piega torna aperta con la scelta")
    void aDayOutOfReachIsRefused() throws Exception {
        BodyPages.Food food = new BodyPages.Food();
        when(food.nutrition.dayOfMeal(eq(BodyPages.ATHLETE), any(), any())).thenReturn(null);

        MvcResult refused = food.mvc.perform(MockMvcRequestBuilders.multipart("/nutrition").param("meal", "pane")
                .param("when", "date").param("day", "2026-09-01").header("HX-Request", "true")).andReturn();
        assertThat(refused.getModelAndView().getViewName()).isEqualTo("fragments/nutrition-card :: sheetError");
        assertThat(refused.getModelAndView().getModel()).containsEntry("nutritionError", "nutrition.error.dayOutOfReach");
        assertThat(refused.getResponse().getHeader("HX-Retarget")).isEqualTo("#pasto-error");
        verify(food.photos, never()).from(any(), any());
        verify(food.nutrition, never()).log(any(), any(), any(), any());

        BodyPages.Answer back = BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition")
                .param("meal", "pane").param("when", "date").param("day", "2026-09-01").param("back", "/dashboard"));
        assertThat(back.redirect()).isEqualTo("/dashboard?pasto=true#pasto");
        assertThat(back.flash()).containsEntry("nutritionError", "nutrition.error.dayOutOfReach")
                .containsEntry("mealWhen", "date").containsEntry("mealDay", "2026-09-01").containsEntry("mealTyped", "pane");

        String fold = fold(new HomePages().render(back.flash()));
        assertThat(opening(fold)).contains(" open");
        assertThat(fold).contains("Un pasto si registra fino a tre giorni indietro");
        String past = past(fold);
        assertThat(opening(past)).as("la scelta torna aperta").contains("is-open");
        assertThat(past).contains("aria-expanded=\"true\"")
                .containsPattern("name=\"when\" value=\"date\" autocomplete=\"off\" checked")
                .doesNotContainPattern("name=\"when\" value=\"today\" autocomplete=\"off\" checked");
        assertThat(opening(TemplatePages.element(past, "<input type=\"date\"")))
                .contains("is-chosen").contains("value=\"2026-09-01\"");

        BodyPages.Answer huge = BodyPages.perform(food.mvc, MockMvcRequestBuilders.multipart("/nutrition")
                .param("meal", "pane").param("when", "x".repeat(5000)).param("day", "y".repeat(5000)));
        assertThat((String) huge.flash().get("mealWhen")).as("quello che torna è tagliato").hasSize(10);
        assertThat((String) huge.flash().get("mealDay")).hasSize(10);
    }

    @Test
    @DisplayName("riaperta dopo un rifiuto su ieri, la frase dice ieri")
    void aRefusalOnYesterdaySaysYesterday() throws Exception {
        String past = past(fold(new HomePages().render(Map.of("nutritionError", "nutrition.error.providerDown",
                "nutritionSheet", "pasto", "mealWhen", "yesterday"))));
        assertThat(past).containsPattern("<span data-meal-past-says=\"2026-09-25\">[^<]*totale di ieri")
                .contains("<span data-meal-past-says=\"\" hidden=\"hidden\">");
    }

    @Test
    @DisplayName("il foglio: con lo script la scelta si vede solo aperta, senza script il bottone non c'è e la scelta sì")
    void theStylesheetOpensIt() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> choice = Cascade.chain("html[data-style=bento]", "body", "main.app-shell", "section.nutrition-today",
                "div.nutrition-actions", "details.meal-log[open]", "form.meal-form", "div.meal-log-body", "div.meal-past",
                "fieldset.meal-past-choice");
        assertThat(css.winner(choice, "display", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(choice, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT)).as("senza script si vede").isNull();
        List<Cascade.El> open = new ArrayList<>(choice);
        open.set(8, Cascade.El.of("div.meal-past.is-open"));
        assertThat(css.winner(open, "display", Cascade.Context.PHONE).value()).isEqualTo("block");

        List<Cascade.El> toggle = new ArrayList<>(choice.subList(0, 9));
        toggle.add(Cascade.El.of("button.btn.btn-secondary.btn-small.meal-past-toggle"));
        assertThat(css.winner(toggle, "display", Cascade.Context.PHONE).value()).isEqualTo("inline-flex");
        assertThat(css.winner(toggle, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT).value()).isEqualTo("none");
    }

    @Test
    @DisplayName("sulla piega piena di Bento il bottone è il velo chiaro con l'inchiostro della piega; in Galassia vetro scuro con la scritta chiara")
    void itReadsOnTheFold() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = Cascade.Context.PHONE;
        List<Cascade.El> bento = Cascade.chain("html[data-style=bento]", "body", "main.app-shell", "section.nutrition-today",
                "div.nutrition-actions", "details.meal-log[open]", "form.meal-form", "div.meal-log-body", "div.meal-past",
                "button.btn.btn-secondary.btn-small.meal-past-toggle");
        assertThat(css.winner(bento, "background", phone).value()).isEqualTo("rgba(255, 255, 255, .3)");
        assertThat(css.winner(bento, "color", phone).value()).isEqualTo("var(--on-accent)");
        assertThat(css.winner(bento, "border", phone).value()).contains("var(--on-accent) 50%");

        List<Cascade.El> galassia = new ArrayList<>(bento);
        galassia.set(0, Cascade.El.of("html[data-style=galassia]"));
        assertThat(css.winner(galassia, "background", phone).value()).contains("rgb(12 13 24 / .72)");
        assertThat(css.winner(galassia, "color", phone).value()).isEqualTo("#fff");
    }

    private static String attribute(String tag, String name) {
        Matcher found = Pattern.compile("\\b" + name + "=\"([^\"]*)\"").matcher(tag);
        assertThat(found.find()).as(name).isTrue();
        return found.group(1);
    }
}
