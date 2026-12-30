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
 * <b>The food box counts what was eaten over what can be eaten today</b> (30/12). Until then the big figure was «calorie effettive»,
 * eaten less every active calorie, while the target already contained the movement of an ordinary day: it counted twice, and a day with
 * nothing eaten yet read a figure under zero. Now the active calories raise the target, and only past what it already holds
 * ({@link CalorieBalance}); past the target the bar stays full and the figure turns orange (Luca, 01/12).
 *
 * <p>Two controllers draw the card, and a piece put on one of them disappears at the first swap ({@code NutritionCardModel}): the last
 * test goes through the real controller of the meals.
 */
class TheCalorieBarFollowsTheBigFigureTest {

    private static final NutritionDay.Targets TARGETS =
            new NutritionDay.Targets(2300, 300, 150, 70, false, false);

    @Test
    @DisplayName("the movement the target already holds adds nothing; what goes past it does")
    void onlyTheExtraRaisesTheDay() {
        assertThat(new CalorieBalance(0, 400, 500).gapTo(2600)).as("nothing eaten yet: the whole target is left, not more")
                .isEqualTo(new CalorieBalance.TargetGap(2600, false));
        CalorieBalance moved = new CalorieBalance(910, 389, 300);
        assertThat(moved.extraKcal()).isEqualTo(89);
        assertThat(moved.allowedKcal(2300)).isEqualTo(2389);
        assertThat(moved.gapTo(2300)).isEqualTo(new CalorieBalance.TargetGap(1479, false));
        assertThat(moved.bar(2300).percent()).isEqualTo(38);
    }

    @Test
    @DisplayName("past what can be eaten the gap turns, and exactly on it nothing is left")
    void theGapTurns() {
        assertThat(new CalorieBalance(2900, 133, 0).gapTo(2600)).isEqualTo(new CalorieBalance.TargetGap(167, true));
        assertThat(new CalorieBalance(2600, 0, 0).gapTo(2600)).isEqualTo(new CalorieBalance.TargetGap(0, false));
        assertThat(new CalorieBalance(900, 0, 0).gapTo(null)).isNull();
    }

    @Test
    @DisplayName("the target holds the movement of the profile's activity, beyond an ordinary day's resting")
    void theMovementInTheTarget() {
        app.myono.dto.AthleteProfile active = profile();
        double resting = app.myono.service.RestingMetabolism.kcalPerDay(active);
        assertThat(app.myono.service.RestingMetabolism.movementInTheTarget(active)).isEqualTo((int) Math.round(resting * .35));
        assertThat(app.myono.service.RestingMetabolism.movementInTheTarget(null)).as("no profile, nothing inside").isZero();
    }

    /**
     * Oltre l'obiettivo la barra resta nel colore della tavolozza, e diventa arancione solo il numero grande
     * (Luca, 01/12: «la barra delle calorie deve rimanere color palette e diventa arancio solo il numero delle calorie effettive
     * quando sforano»).
     */
    @Test
    @DisplayName("oltre l'obiettivo è arancione il numero grande, non la barra")
    void overTheTargetTheFigureTurns() throws Exception {
        String over = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(2900, 120, 45, 25), 100));
        assertThat(over).containsPattern("class=\"nutrition-kcal-value is-over\"");
        assertThat(progress(over)).contains("class=\"macro-fill fill-100\"").contains("Oltre di");
        String under = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(910, 120, 45, 25), 389));
        assertThat(under).doesNotContain("nutrition-kcal-value is-over");
    }

    @Test
    @DisplayName("metà, esatto, oltre")
    void halfExactAndOver() {
        assertThat(new CalorieBalance(1150, 0, 0).bar(2300)).usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(50, false, 0));
        assertThat(new CalorieBalance(2300, 0, 0).bar(2300))
                .as("esatto è centrato, non oltre").usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(100, false, 0));
        assertThat(new CalorieBalance(2700, 100, 0).bar(2300))
                .as("2700 su 2400: piena, e oltre").usingRecursiveComparison().ignoringFields("percent").isEqualTo(new NutritionDay.Bar(100, true, 0));
    }

    @Test
    @DisplayName("senza obiettivo - un profilo senza peso - non c'è nessuna barra")
    void noTargetNoBar() {
        assertThat(new CalorieBalance(910, 389, 0).bar(null)).isNull();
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
    @DisplayName("la barra sta sopra i tre anelli, con quanto resta sotto, e senza obiettivo non c'è")
    void theRowSitsAboveTheMacros() throws Exception {
        String html = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(910, 120, 45, 25), 389));

        // 910 eaten over the 2689 of today: 2300 and the 389 burned.
        assertThat(html.indexOf("nutrition-progress")).isPositive().isLessThan(html.indexOf("macro-rings"));
        assertThat(progress(html)).contains("fill-30").contains("34% dell&#39;obiettivo").contains("Ne restano")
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
        assertThat(progress(html)).contains("fill-30").contains("1779 kcal");
    }

    /** Under the bar: resting and active when a device sums the day (Davide, 28/12), the workouts' alone otherwise, nothing without. */
    @Test
    @DisplayName("sotto la barra quello che si è bruciato: la giornata dal dispositivo, o il solo allenamento")
    void whatWasBurned() throws Exception {
        Map<String, Object> day = cardFor(meal(910, 120, 45, 25), 412);
        day.put("nutritionBurned", new DailyEnergy(412, true, 1912, DailyEnergy.Scope.DAY, false));
        Map<String, Object> workout = cardFor(meal(910, 120, 45, 25), 389);
        workout.put("nutritionBurned", new DailyEnergy(389, true, 450));
        Map<String, Object> still = cardFor(meal(910, 120, 45, 25), 0);
        still.put("nutritionBurned", new DailyEnergy(0, false));

        String fromThePhone = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(day);
        assertThat(fromThePhone).containsPattern("Bruciate</dt>\\s*<dd>1912<").containsPattern("Basali</dt>\\s*<dd>1500<")
                .containsPattern("Attive</dt>\\s*<dd>412<").doesNotContain("Bruciate in allenamento");
        assertThat(TheNutritionCardWarnsWhenTargetsDisagreeTest.render(workout))
                .containsPattern("Bruciate in allenamento</dt>\\s*<dd>389<").doesNotContain("Basali");
        assertThat(TheNutritionCardWarnsWhenTargetsDisagreeTest.render(still)).doesNotContain("nutrition-spent");
    }

    /** One title, one big figure, one target: «calorie effettive» and its two small rows left with the double count. */
    @Test
    @DisplayName("il numero grande sono le calorie mangiate, con l'obiettivo di oggi scritto una volta")
    void theBigFigureIsWhatWasEaten() throws Exception {
        String html = TheNutritionCardWarnsWhenTargetsDisagreeTest.render(cardFor(meal(910, 120, 45, 25), 389));
        String main = TemplatePages.element(html, "class=\"nutrition-hero-main\"");
        assertThat(main).contains("Calorie assunte").containsPattern("nutrition-kcal-value[^>]*>910<")
                .containsOnlyOnce("2689 kcal").doesNotContain("effettive");
    }

    private static app.myono.dto.AthleteProfile profile() {
        return new app.myono.dto.AthleteProfile("Tester", "tester@example.com", LocalDate.of(1990, 1, 1), new BigDecimal("80"),
                new BigDecimal("180"), null, null, null, null, null, app.myono.model.Lifestyle.ACTIVE, null, null, null, null, null,
                app.myono.model.LookStyle.BENTO, false);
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
        model.put("nutritionBalance", new CalorieBalance(entry.kcal(), burned, 0));
        model.put("when", new AvailableInTheAppTest.Clock(ZoneId.of("Europe/Rome")));
        return model;
    }

    /** The bar of the calories and the line under it. */
    private static String progress(String html) {
        Matcher bar = Pattern.compile("(?s)<div class=\"nutrition-progress[^\"]*\"[^>]*>.*?</p>").matcher(html);
        assertThat(bar.find()).as("la barra delle calorie").isTrue();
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
