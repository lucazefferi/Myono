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
 * rifiuto di un giorno fuori, e il foglio di stile che lo apre.
 *
 * <p><b>Dal 07/12 sulla home è la barra in fondo al box</b> (Luca: <i>«Attuale comandi dettagli alimentazione diventa
 * "registra un pasto passato"»</i>): fuori dal modulo della casella sempre aperta, con ogni campo legato al modulo
 * dall'attributo {@code form}, così parte con il pasto. Nel foglio di {@code /diet} resta nel modulo, sotto la casella.
 */
class APastMealTest {

    /** Sabato 26/09 nella casa di prova: ieri il 25, tre giorni fa il 23. */
    private static final LocalDate TODAY = BodyPages.NOW.today();

    /** La casella del pasto sulla home, sempre aperta dal 07/12. */
    private static String box(String page) {
        return TemplatePages.element(page, "<div class=\"meal-log\" id=\"pasto\"");
    }

    /** Il foglio del pasto su {@code /diet}. */
    private static String sheet() {
        String page = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());
        return TemplatePages.element(page, "<dialog class=\"checkin-dialog\" id=\"pasto\"");
    }

    private static String past(String form) {
        return TemplatePages.element(form, "<div class=\"meal-past");
    }

    private static String opening(String element) {
        return element.substring(0, element.indexOf('>') + 1);
    }

    @Test
    @DisplayName("nel foglio sotto la casella un bottone vero con il calendario, chiuso; dentro Oggi, Ieri, Scegli la data, il calendario da tre giorni fa a ieri e la frase per giorno")
    void theButtonUnderTheField() throws Exception {
        String form = TemplatePages.element(sheet(), "<form");
        String past = past(form);

        assertThat(past).as("nel modulo del pasto").isNotEmpty();
        assertThat(form.indexOf("class=\"meal-row-fields\"")).as("sotto la casella")
                .isLessThan(form.indexOf("class=\"meal-past"));
        assertThat(form.indexOf("class=\"meal-past")).as("sopra al come e al costo").isLessThan(form.indexOf("meal-help"));
        assertThat(opening(past)).doesNotContain("is-open").doesNotContain("is-bar");
        assertThat(past).as("nel modulo nessun campo ha bisogno di dire a chi appartiene").doesNotContain(" form=\"");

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

    /**
     * Sulla home la scelta del giorno sta fuori dal modulo, in fondo al box: ogni suo campo dice a quale modulo appartiene
     * con l'attributo {@code form}, e quel modulo esiste. Senza, il pasto partiva sempre per oggi qualunque giorno si
     * scegliesse: la prova l'ha vista rossa togliendo {@code th:form}.
     */
    @Test
    @DisplayName("sulla home la barra in fondo al box, fuori dal modulo: ogni campo appartiene al modulo del pasto, che esiste")
    void onTheHomeTheBarAtTheFoot() throws Exception {
        String main = new HomePages().render(Map.of());
        String today = TemplatePages.element(main, "<section class=\"nutrition-today\"");
        String actions = TemplatePages.element(today, "<div class=\"nutrition-actions\"");
        String past = past(today);

        assertThat(opening(past)).contains("is-bar").doesNotContain("is-open");
        assertThat(actions).as("fuori dai comandi").doesNotContain("class=\"meal-past");
        assertThat(today.indexOf("class=\"meal-past")).as("dopo i comandi").isGreaterThan(today.indexOf("class=\"nutrition-actions\""));
        assertThat(box(main)).as("niente nella casella: né la scelta né la frase delle quantità")
                .doesNotContain("class=\"meal-past").doesNotContain("meal-help");

        String form = opening(TemplatePages.element(box(main), "<form"));
        String id = attribute(form, "id");
        Matcher field = Pattern.compile("<input type=\"(radio|date)\"[^>]*>").matcher(past);
        int fields = 0;
        while (field.find()) {
            assertThat(field.group()).as("ogni campo del giorno parte con il pasto").contains(" form=\"" + id + "\"");
            fields++;
        }
        assertThat(fields).as("tre scelte e il calendario").isEqualTo(4);
        assertThat(TemplatePages.element(past, "<button type=\"button\"")).as("la barra dice cosa fa, con la V")
                .contains("Registra un pasto passato").contains("class=\"nutrition-fold-v\"");
    }

    @Test
    @DisplayName("lo stesso modulo nel foglio di /diet")
    void theSameOnTheFoodPage() {
        assertThat(past(sheet())).contains("data-meal-past-toggle").contains("name=\"when\"").contains("name=\"day\"");
    }

    /**
     * Un legame fra due file si prova sui due lati: ogni scelta che il modulo manda il server la prende, e il calendario
     * finisce dove il server smette di prendere.
     */
    @Test
    @DisplayName("ogni scelta del modulo è un giorno che il server prende, e il calendario si ferma dove si ferma il server")
    void whatTheFormSendsTheServerTakes() throws Exception {
        String past = past(new HomePages().render(Map.of()));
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
    @DisplayName("un giorno fuori si rifiuta prima di leggere la foto: con lo script la frase nel suo posto, senza la home torna con la frase e la scelta aperta")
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

        String main = new HomePages().render(back.flash());
        assertThat(box(main)).contains("Un pasto si registra fino a tre giorni indietro");
        String past = past(main);
        assertThat(opening(past)).as("la scelta torna aperta").contains("is-open");
        assertThat(past).contains("aria-expanded=\"true\"")
                .containsPattern("name=\"when\" value=\"date\"[^>]* checked")
                .doesNotContainPattern("name=\"when\" value=\"today\"[^>]* checked");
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
        String past = past(new HomePages().render(Map.of("nutritionError", "nutrition.error.providerDown",
                "nutritionSheet", "pasto", "mealWhen", "yesterday")));
        assertThat(past).containsPattern("<span data-meal-past-says=\"2026-09-25\">[^<]*totale di ieri")
                .contains("<span data-meal-past-says=\"\" hidden=\"hidden\">");
    }

    @Test
    @DisplayName("il foglio: con lo script la scelta si vede solo aperta, senza script il bottone non c'è e la scelta sì")
    void theStylesheetOpensIt() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> choice = Cascade.chain("html[data-style=bento]", "body", "main.app-shell", "dialog.checkin-dialog",
                "form.checkin-form.meal-form", "div.meal-log-body", "div.meal-past", "fieldset.meal-past-choice");
        assertThat(css.winner(choice, "display", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(choice, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT)).as("senza script si vede").isNull();
        List<Cascade.El> open = new ArrayList<>(choice);
        open.set(6, Cascade.El.of("div.meal-past.is-open"));
        assertThat(css.winner(open, "display", Cascade.Context.PHONE).value()).isEqualTo("block");

        List<Cascade.El> toggle = new ArrayList<>(choice.subList(0, 7));
        toggle.add(Cascade.El.of("button.btn.btn-secondary.btn-small.meal-past-toggle"));
        assertThat(css.winner(toggle, "display", Cascade.Context.PHONE).value()).isEqualTo("inline-flex");
        assertThat(css.winner(toggle, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT).value()).isEqualTo("none");
    }

    /**
     * Sulla home il bottone è la barra di «Dettagli alimentazione» com'era (07/12): a tutta larghezza, senza la faccia dei
     * bottoni, la scritta nell'inchiostro e niente icona del calendario; senza script resta nascosto, e la scelta si vede.
     */
    @Test
    @DisplayName("sulla home il bottone è la barra in fondo al box: a tutta larghezza, senza faccia, senza icona, nei due stili")
    void onTheHomeItIsTheBar() throws IOException {
        Cascade css = Cascade.app();
        Cascade.Context phone = Cascade.Context.PHONE;
        for (String style : List.of("bento", "galassia")) {
            List<Cascade.El> bar = Cascade.chain("html[data-style=" + style + "]", "body", "main.app-shell", "div#nutrition.nutrition-page",
                    "section.nutrition-today", "div.meal-past.is-bar", "button.btn.btn-secondary.btn-small.meal-past-toggle");
            assertThat(css.winner(bar, "display", phone).value()).as(style).isEqualTo("flex");
            assertThat(css.winner(bar, "width", phone).value()).as(style).isEqualTo("100%");
            assertThat(css.winner(bar, "background", phone).value()).as(style).isEqualTo("none");
            assertThat(css.winner(bar, "box-shadow", phone).value()).as(style).isEqualTo("none");
            assertThat(css.winner(bar, "color", phone).value()).as(style).isEqualTo("var(--ink)");
            assertThat(css.winner(bar, "display", Cascade.Context.PHONE_WITHOUT_SCRIPT).value()).as(style).isEqualTo("none");
            List<Cascade.El> icon = new ArrayList<>(bar);
            icon.add(Cascade.El.of("svg.ico"));
            assertThat(css.winner(icon, "display", phone).value()).as(style).isEqualTo("none");
        }
    }

    private static String attribute(String tag, String name) {
        Matcher found = Pattern.compile("\\b" + name + "=\"([^\"]*)\"").matcher(tag);
        assertThat(found.find()).as(name).isTrue();
        return found.group(1);
    }
}
