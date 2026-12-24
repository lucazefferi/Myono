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
 * La barra delle calorie nel monitor nutrizionale, sopra i tre anelli dei macronutrienti (dal 01/12; sopra le loro tre
 * barre fino ad allora).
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
     * Sotto la barra, dal 01/12 (Luca, sul mock: <i>«deve essere "deficit calorico" se manca al target e "surplus calorico" se
     * supera il target»</i>): quanto manca o quanto si è passato, sulle calorie effettive come la barra. Le assunte le dice la
     * riga piccola accanto alla cifra grande; la barra «Calorie» delle assunte (Davide, 20/11) è andata con le quattro barre.
     */
    @Test
    @DisplayName("sotto la barra il deficit o il surplus delle effettive: 2885 mangiate, 429 attive, 2600 - deficit di 144")
    void theGapIsOnTheNet() {
        CalorieBalance balance = new CalorieBalance(2885, 429);

        assertThat(balance.netBar(2600).percent()).isEqualTo(94);
        assertThat(balance.gapTo(2600)).isEqualTo(new CalorieBalance.TargetGap(144, false));
        assertThat(new CalorieBalance(2900, 133).gapTo(2600)).as("2767 su 2600: surplus")
                .isEqualTo(new CalorieBalance.TargetGap(167, true));
        assertThat(new CalorieBalance(2600, 0).gapTo(2600)).as("proprio sull'obiettivo: deficit di zero")
                .isEqualTo(new CalorieBalance.TargetGap(0, false));
        assertThat(new CalorieBalance(900, 0).gapTo(null)).isNull();
    }

    /**
     * Oltre l'obiettivo la barra resta nel colore della tavolozza, e diventa arancione solo il numero delle calorie effettive
     * (Luca, 01/12: «la barra delle calorie deve rimanere color palette e diventa arancio solo il numero delle calorie effettive
     * quando sforano»).
     */
    @Test
    @DisplayName("oltre l'obiettivo è arancione il numero delle effettive, non la barra")
    void overTheTargetTheFigureTurns() throws Exception {
        String over = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(2900, 120, 45, 25), 100));
        assertThat(over).containsPattern("class=\"nutrition-kcal-value is-over\"");
        assertThat(progress(over)).contains("fill-100").doesNotContain("is-over").contains("Surplus calorico");
        String under = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(910, 120, 45, 25), 389));
        assertThat(under).doesNotContain("nutrition-kcal-value is-over");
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

        assertThat(row(html, "macro-carbs")).contains("macro-over").contains("stroke-dasharray=\"100 100\"");
        assertThat(row(html, "macro-protein")).doesNotContain("macro-over");
    }

    @Test
    @DisplayName("la barra delle effettive sta sopra i tre anelli, con il deficit sotto, e senza obiettivo non c'è")
    void theRowSitsAboveTheMacros() throws Exception {
        String html = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(910, 120, 45, 25), 389));

        // Dal 01/12 (il mock del box): la barra larga delle effettive, 521 su 2300, e sotto il deficit di 1779; la barra
        // delle assunte fra le quattro (Davide, 20/11) è andata con le quattro barre, e le assunte le dice la testata.
        assertThat(html.indexOf("nutrition-progress")).isPositive().isLessThan(html.indexOf("macro-rings"));
        assertThat(progress(html)).contains("fill-20").contains("23% dell&#39;obiettivo").contains("Deficit calorico")
                .contains("1779 kcal").doesNotContain("is-over");

        Map<String, Object> noWeight = cardFor(meal(910, 120, 45, 25), 389);
        noWeight.put("nutrition", new NutritionDay(LocalDate.of(2026, 9, 25), List.of(meal(910, 120, 45, 25)),
                new NutritionDay.Targets(null, null, null, null, false, false)));
        assertThat(TheNutritionCardWarnsWhenTargetsDisagreeTest.render(noWeight)).doesNotContain("nutrition-progress");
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
        assertThat(progress(html)).contains("fill-20").contains("1779 kcal");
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

        // «Allenamento (attive)» si chiama «Attive» dal 01/12, come nel mock del box.
        assertThat(fromTraining).contains(">Attive<").doesNotContain("Attive di oggi");
        assertThat(fromThePhone).contains("Attive di oggi").doesNotContain(">Attive<").contains(">412<");
    }

    /** A meal with these figures: also {@code TheFoodBoxOfVetroTest}'s. */
    static NutritionDay.Entry meal(int kcal, int carbs, int protein, int fat) {
        return new NutritionDay.Entry(UUID.randomUUID(), "Pasta al pomodoro e pollo", kcal,
                new BigDecimal(carbs), new BigDecimal(protein), new BigDecimal(fat),
                NutritionSource.TEXT, false, Instant.parse("2026-09-25T11:00:00Z"));
    }

    /** The model of the card for a day with that meal: also {@code TheFoodBoxOfVetroTest}'s. */
    static Map<String, Object> cardFor(NutritionDay.Entry entry, int burned) {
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

    /** The bar of the effective calories and the line under it. */
    private static String progress(String html) {
        Matcher bar = Pattern.compile("(?s)<div class=\"nutrition-progress[^\"]*\"[^>]*>.*?</p>").matcher(html);
        assertThat(bar.find()).as("la barra delle effettive").isTrue();
        return bar.group();
    }

    /** One ring of the monitor, by its macro class: what the athlete reads in that tile. */
    static String row(String html, String rowClass) {
        // Dal 10/12 ogni pastiglia porta anche data-opens-history: dopo la classe possono venire altri attributi.
        Matcher li = Pattern.compile("(?s)<li class=\"macro-ring\\s[^\"]*\\b" + rowClass + "\\b[^\"]*\"[^>]*>.*?</li>")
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
