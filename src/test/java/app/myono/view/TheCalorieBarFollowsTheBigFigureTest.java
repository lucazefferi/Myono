package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.myono.controller.CurrentAthlete;
import app.myono.controller.NutritionCardModel;
import app.myono.controller.NutritionController;
import app.myono.controller.PhotoIntake;
import app.myono.controller.PhotoUploadLimit;
import app.myono.dto.CalorieBalance;
import app.myono.dto.DailyEnergy;
import app.myono.dto.MacroTargetForm;
import app.myono.dto.MealLogged;
import app.myono.dto.NutritionDay;
import app.myono.model.NutritionSource;
import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.DailyEnergyService;
import app.myono.service.NutritionService;
import app.myono.service.UserService;

/**
 * La barra delle calorie nel monitor nutrizionale, sopra le tre dei macronutrienti.
 *
 * <p>Chiesta da Davide il 25/09: <i>«aggiungere qua una barra (colore magenta direi) con tracking
 * delle calorie sul target come i macro»</i>. Le sue decisioni: misura il <b>netto</b> - mangiate
 * meno spese in allenamento, lo stesso numero della cifra grande - sull'obiettivo; un netto negativo
 * è una barra vuota; oltre il 100% la barra resta piena e il numero diventa arancione, per tutte e
 * quattro le barre.
 *
 * <p>La carta la disegnano due controller, e un pezzo messo su uno solo c'è al caricamento e sparisce
 * al primo scambio ({@code NutritionCardModel}): per questo l'ultima prova passa dal controller dei
 * pasti vero e rende il frammento che lui restituisce.
 */
class TheCalorieBarFollowsTheBigFigureTest {

    private static final NutritionDay.Targets TARGETS =
            new NutritionDay.Targets(2300, 300, 150, 70, false, false);

    @Test
    @DisplayName("l'esempio di Davide: 910 mangiate, 389 spese, obiettivo 2300 - 521 su 2300, il 23%")
    void davidesExample() {
        CalorieBalance balance = new CalorieBalance(910, 389);

        assertThat(balance.netKcal()).isEqualTo(521);
        assertThat(balance.netBar(2300)).usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(20, false, 0));
    }

    /**
     * Davide, 20/11: «questa sezione deve mostrare il totale delle assunte. Le effettive sono già sopra»; Luca: «il tetto
     * deve rimanere quello stimato da app o scelto da utente come ora».
     */
    @Test
    @DisplayName("la riga mostra le assunte sull'obiettivo di sempre: 2582 mangiate, 133 spese, 2600 di obiettivo - 2582 su 2600")
    void theRowShowsTheIntake() {
        CalorieBalance balance = new CalorieBalance(2582, 133);

        assertThat(balance.netKcal()).as("la cifra grande resta il netto").isEqualTo(2449);
        assertThat(balance.netBar(2600).percent()).isEqualTo(94);
        assertThat(balance.intakeBar(2600).percent()).isEqualTo(99);
        assertThat(new CalorieBalance(2900, 133).intakeBar(2600).over()).isTrue();
        assertThat(new CalorieBalance(900, 0).intakeBar(null)).isNull();
    }

    @Test
    @DisplayName("un netto negativo - allenamento prima del primo pasto - è una barra vuota, mai negativa")
    void aNegativeNetIsAnEmptyBar() {
        assertThat(new CalorieBalance(0, 389).netBar(2300)).usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(0, false, 0));
        assertThat(new CalorieBalance(0, 0).netBar(2300)).usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(0, false, 0));
    }

    @Test
    @DisplayName("senza allenamento il netto è il mangiato: metà, esatto, oltre")
    void halfExactAndOver() {
        assertThat(new CalorieBalance(1150, 0).netBar(2300)).usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(50, false, 0));
        assertThat(new CalorieBalance(2300, 0).netBar(2300))
                .as("esatto è centrato, non oltre").usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(100, false, 0));
        assertThat(new CalorieBalance(2700, 100).netBar(2300))
                .as("2600 su 2300: piena, e oltre").usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(100, true, 0));
    }

    @Test
    @DisplayName("senza obiettivo - un profilo senza peso - non c'è nessuna barra")
    void noTargetNoBar() {
        assertThat(new CalorieBalance(910, 389).netBar(null)).isNull();
    }

    @Test
    @DisplayName("un macronutriente oltre l'obiettivo: barra piena e il numero con la classe dell'arancione")
    void aMacroOverItsTarget() throws Exception {
        assertThat(new NutritionDay.Macro("carbs", 350, 300, "g").bar()).usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(100, true, 0));
        assertThat(new NutritionDay.Macro("carbs", 300, 300, "g").bar()).usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(100, false, 0));

        String html = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(1500, 350, 45, 25), 0));

        assertThat(row(html, "macro-carbs")).contains("macro-over").contains("fill-100");
        assertThat(row(html, "macro-protein")).doesNotContain("macro-over");
    }

    @Test
    @DisplayName("la riga delle calorie sta sopra le tre dei macronutrienti, e senza obiettivo non c'è")
    void theRowSitsAboveTheMacros() throws Exception {
        String html = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(910, 120, 45, 25), 389));

        assertThat(html.indexOf("macro-kcal")).isPositive().isLessThan(html.indexOf("macro-carbs"));
        // Davide, 20/11: la riga mostra il totale delle assunte (910) sull'obiettivo (2300), che non cambia con le spese.
        assertThat(row(html, "macro-kcal")).contains(">910<").contains("/ 2300 kcal").contains("fill-40")
                .doesNotContain("macro-over");

        Map<String, Object> noWeight = cardFor(meal(910, 120, 45, 25), 389);
        noWeight.put("nutrition", new NutritionDay(LocalDate.of(2026, 9, 25), List.of(meal(910, 120, 45, 25)),
                new NutritionDay.Targets(null, null, null, null, false, false)));
        assertThat(TheNutritionCardWarnsWhenTargetsDisagreeTest.render(noWeight)).doesNotContain("macro-kcal");
    }

    @Test
    @DisplayName("dopo un pasto registrato la carta che torna ha la barra: la disegna anche il controller dei pasti")
    void theCardThatComesBackAfterAMealHasTheBar() throws Exception {
        UUID athlete = UUID.randomUUID();
        NutritionService nutrition = mock(NutritionService.class);
        when(nutrition.dayOfMeal(eq(athlete), any(), any())).thenReturn(LocalDate.of(2026, 9, 25));
        when(nutrition.log(eq(athlete), eq("pasta al pomodoro e pollo"), any(), any()))
                .thenReturn(MealLogged.ok());
        when(nutrition.today(athlete)).thenReturn(new NutritionDay(LocalDate.of(2026, 9, 25),
                List.of(meal(910, 120, 45, 25)), TARGETS));
        when(nutrition.card(athlete)).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(athlete), TARGETS));
        // La home passa gli obiettivi che ha già letto (15/11): la stessa carta.
        when(nutrition.card(org.mockito.ArgumentMatchers.eq(athlete), org.mockito.ArgumentMatchers.anyList())).thenAnswer(ask -> new app.myono.service.NutritionService.Card(nutrition.today(athlete), TARGETS));
        when(nutrition.recentDays(athlete)).thenReturn(List.of());
        UserService users = mock(UserService.class);
        when(users.getMacroTargets(athlete)).thenReturn(new MacroTargetForm(null, null, null, null));
        DailyEnergyService energy = mock(DailyEnergyService.class);
        when(energy.today(eq(athlete), any())).thenReturn(new DailyEnergy(389, true));
        CurrentAthlete current = mock(CurrentAthlete.class);
        when(current.profile()).thenReturn(Optional.empty());
        CurrentUserProvider signedIn = mock(CurrentUserProvider.class);
        when(signedIn.get()).thenReturn(new CurrentUser(athlete, "atleta@example.com", "Atleta", Role.USER));
        PhotoIntake photos = mock(PhotoIntake.class);
        when(photos.from(any(), any())).thenReturn(new PhotoIntake.Taken(List.of(), null));
        NutritionController controller = new NutritionController(nutrition, users,
                new NutritionCardModel(nutrition, users, energy, current, mock(app.myono.service.DashboardCommentService.class),
                        mock(app.myono.service.DietPlanStore.class), mock(app.myono.service.NutritionTrendService.class)),
                signedIn,
                mock(PhotoUploadLimit.class), photos, org.mockito.Mockito.mock(app.myono.service.DashboardService.class), org.mockito.Mockito.mock(app.myono.service.TrashService.class));

        ExtendedModelMap model = new ExtendedModelMap();
        String view = controller.logMeal("pasta al pomodoro e pollo", null, null, null, null, "true", model,
                new RedirectAttributesModelMap(), new org.springframework.mock.web.MockHttpServletResponse());
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        String html = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(model);

        assertThat(view).isEqualTo("fragments/nutrition-card :: nutritionCard");
        assertThat(row(html, "macro-kcal")).contains(">910<").contains("/ 2300 kcal").contains("fill-40");
    }

    /**
     * Con il telefono che somma la giornata il monitor toglie le attive del giorno (Luca, 20/10: «le attive del giorno»), e
     * la riga lo dice: «Allenamento (attive)» accanto alle attive di una camminata in Salute era un'etichetta falsa.
     */
    @Test
    @DisplayName("con la giornata dal telefono la riga di quello che si toglie dice «Attive di oggi»")
    void theDaysActiveSayWhatTheyAre() throws Exception {
        Map<String, Object> training = cardFor(meal(910, 120, 45, 25), 389);
        Map<String, Object> day = cardFor(meal(910, 120, 45, 25), 412);
        day.put("nutritionBalance", new CalorieBalance(910, 412, true));

        String fromTraining = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(training);
        String fromThePhone = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(day);

        assertThat(fromTraining).contains("Allenamento (attive)").doesNotContain("Attive di oggi");
        assertThat(fromThePhone).contains("Attive di oggi").doesNotContain("Allenamento (attive)").contains(">412<");
    }

    private static NutritionDay.Entry meal(int kcal, int carbs, int protein, int fat) {
        return new NutritionDay.Entry(UUID.randomUUID(), "Pasta al pomodoro e pollo", kcal,
                new BigDecimal(carbs), new BigDecimal(protein), new BigDecimal(fat),
                NutritionSource.TEXT, false, Instant.parse("2026-09-25T11:00:00Z"));
    }

    private static Map<String, Object> cardFor(NutritionDay.Entry entry, int burned) {
        Map<String, Object> model = new HashMap<>();
        model.put("nutrition", new NutritionDay(LocalDate.of(2026, 9, 25), List.of(entry), TARGETS));
        model.put("nutritionEstimateAvailable", true);
        model.put("nutritionEstimate", TARGETS);
        model.put("macroTargets", new MacroTargetForm(null, null, null, null));
        model.put("nutritionHistory", List.of());
        model.put("nutritionBalance", new CalorieBalance(entry.kcal(), burned));
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return model;
    }

    /** One {@code <li>} of the monitor, by its row class: what the athlete reads on that line. */
    private static String row(String html, String rowClass) {
        Matcher li = Pattern.compile("(?s)<li class=\"macro\\s[^\"]*\\b" + rowClass + "\\b[^\"]*\">.*?</li>")
                .matcher(html);
        assertThat(li.find()).as("la riga " + rowClass).isTrue();
        return li.group();
    }

    /** La percentuale scritta sulla tessera e' quella vera: non si ferma a cento come la barra (bento, 29/09). */
    @Test
    @DisplayName("la percentuale sulla tessera non e' tagliata a cento, e senza obiettivo e' zero")
    void thePercentIsTheRealOne() {
        assertThat(new NutritionDay.Macro("carbs", 139, 268, "g").bar().percent()).isEqualTo(52);
        assertThat(new NutritionDay.Macro("carbs", 350, 300, "g").bar().percent()).isEqualTo(117);
        assertThat(new NutritionDay.Macro("carbs", 350, 300, "g").bar().fill()).isEqualTo(100);
        assertThat(new NutritionDay.Macro("fat", 34, null, "g").bar().percent()).isZero();
    }
}
