package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.controller.NutritionCardModel;
import app.myono.dto.CalorieDial;
import app.myono.dto.DailyEnergy;
import app.myono.dto.DailyEnergy.Scope;
import app.myono.controller.CurrentAthlete;
import app.myono.service.DailyEnergyService;
import app.myono.service.DashboardCommentService;
import app.myono.service.DietPlanStore;
import app.myono.service.NutritionService;
import app.myono.service.NutritionTrendService;
import app.myono.service.UserService;

/**
 * The dial of the day's balance in the food card (28/12, Davide: «un piccolo contatorino con una lancetta tipo contachilometri
 * e che indica a sinistra deficit, a destra surplus calorico», and «deve esserci solo se i dispositivi lo rilevano»).
 */
class TheCalorieDialTest {

    /** The day of the capture that chose it: 1207 eaten, 1602 resting, 2 active. */
    private static final CalorieDial DEFICIT = new CalorieDial(1207, 1602, 2);

    @Test
    @DisplayName("there is a dial only when a device sums the day, with its resting calories")
    void onlyWhenADeviceSumsTheDay() {
        assertThat(CalorieDial.of(1207, new DailyEnergy(2, true, 1604, Scope.DAY, false))).isEqualTo(DEFICIT);
        assertThat(CalorieDial.of(1207, new DailyEnergy(389, true, 450))).as("the workouts alone, without a device").isNull();
        assertThat(CalorieDial.of(1207, new DailyEnergy(264, true, 264, Scope.DAY, false)))
                .as("a phone that knows the active calories and not the resting ones").isNull();
    }

    @Test
    @DisplayName("the needle goes left in deficit and right in surplus, and stops at the two ends")
    void theNeedleSaysTheBalance() {
        assertThat(DEFICIT.balanceKcal()).isEqualTo(-397);
        assertThat(List.of(DEFICIT.figure(), DEFICIT.side(), DEFICIT.angle(), DEFICIT.look()))
                .containsExactly("\u2212397", "deficit", -48, "is-3");

        CalorieDial surplus = new CalorieDial(2610, 1960, 40);
        assertThat(List.of(surplus.figure(), surplus.side(), surplus.angle(), surplus.look()))
                .containsExactly("+610", "surplus", 73, "is-6");

        CalorieDial even = new CalorieDial(1880, 1602, 190);
        assertThat(List.of(even.figure(), even.side(), even.look())).containsExactly("+88", "even", "is-0");

        assertThat(new CalorieDial(900, 2100, 640).angle()).as("1840 of deficit: the end of the scale").isEqualTo(-120);
        assertThat(new CalorieDial(900, 2100, 640).look()).isEqualTo("is-8");
        assertThat(new CalorieDial(5000, 1000, 0).angle()).isEqualTo(120);
        assertThat(new CalorieDial(1800, 1700, 100).figure()).isEqualTo("0");
        assertThat(new CalorieDial(1800, 1700, 100).sweep()).as("no light behind a needle that has not moved").isNull();
    }

    @Test
    @DisplayName("the ticks around even are always lit, and the others up to the needle, on its side only")
    void theTicksFollowTheNeedle() {
        Map<Integer, String> look = DEFICIT.ticks().stream()
                .collect(java.util.stream.Collectors.toMap(CalorieDial.Tick::angle, CalorieDial.Tick::look));

        assertThat(look).hasSize(41);
        assertThat(look.get(0)).isEqualTo("is-0");
        assertThat(List.of(look.get(-30), look.get(30))).doesNotContain("is-off");
        assertThat(look.get(-48)).isEqualTo("is-3");
        assertThat(List.of(look.get(-54), look.get(48), look.get(120))).containsOnly("is-off");
    }

    @Test
    @DisplayName("the card has the dial and the three figures of today, and under the bar what is left of the target")
    void theCardWithADevice() throws Exception {
        String card = card(DEFICIT);

        String dial = cut(card, "(?s)<span class=\"nutrition-dial\".*?</svg>.*?</b>.*?</span>");
        assertThat(dial).contains("aria-label=\"Fino a ora sei in deficit di 397 kcal\"").contains(">\u2212397</text>")
                .contains(">Deficit</b>").contains("rotate(-48 64 63)").contains("nutrition-dial-needle is-left");
        assertThat(cut(card, "(?s)<dl class=\"nutrition-spent\">.*?</dl>").replaceAll("\\s+", " "))
                .contains("<dt>Assunte</dt><dd>1207</dd>").contains("<dt>Basali</dt><dd>1602</dd>").contains("<dt>Attive</dt><dd>2</dd>");
        assertThat(cut(card, "(?s)<span class=\"nutrition-gap.*?</p>"))
                .as("«deficit» names the day's balance, and one word cannot name two figures").contains("Ne restano").doesNotContain("Deficit");
        assertThat(card).doesNotContain("nutrition-kcal-parts").contains("a sinistra sei in deficit");
    }

    @Test
    @DisplayName("without a device the card is the one of before")
    void theCardWithoutADevice() throws Exception {
        String card = card(null);

        assertThat(card).doesNotContain("nutrition-dial").doesNotContain("nutrition-spent").doesNotContain("a sinistra sei in deficit")
                .contains("nutrition-kcal-parts").contains("Deficit calorico");
    }

    @Test
    @DisplayName("the card's model reads the day of the device, on the home and after a meal")
    void theModelPutsTheDial() {
        UUID athlete = UUID.randomUUID();
        NutritionService nutrition = mock(NutritionService.class);
        var day = (app.myono.dto.NutritionDay) TheCalorieBarFollowsTheBigFigureTest
                .cardFor(TheCalorieBarFollowsTheBigFigureTest.meal(1207, 120, 45, 25), 0).get("nutrition");
        when(nutrition.card(athlete)).thenReturn(new NutritionService.Card(day, day.targets()));
        when(nutrition.recentDays(athlete)).thenReturn(List.of());
        DailyEnergyService energy = mock(DailyEnergyService.class);
        when(energy.today(eq(athlete), any())).thenReturn(new DailyEnergy(2, true, 1604, Scope.DAY, false));
        CurrentAthlete current = mock(CurrentAthlete.class);
        when(current.profile()).thenReturn(Optional.empty());

        ExtendedModelMap model = new ExtendedModelMap();
        new NutritionCardModel(nutrition, mock(UserService.class), energy, current, mock(DashboardCommentService.class),
                mock(DietPlanStore.class), mock(NutritionTrendService.class)).putOn(model, athlete);

        assertThat(model.get("nutritionDial")).isEqualTo(DEFICIT);
    }

    /** «Più piccolo il contatore»: beside it, on a phone of 360, the title and «di 2600 kcal» need 164 of the 260 points. */
    @Test
    @DisplayName("the dial is small enough for the title and the target to stay on their line at 360")
    void theDialIsSmall() throws Exception {
        for (String style : List.of("html[data-style=galassia]", "html[data-style=bento]")) {
            var chain = Cascade.chain(style, "body", "main", "section.nutrition-today", "div.nutrition-head",
                    "div.nutrition-head-row.nutrition-head-split.has-dial", "span.nutrition-dial");
            assertThat(Cascade.px(Cascade.app().winner(chain, "width", Cascade.Context.PHONE))).as(style).isLessThanOrEqualTo(88);
        }
    }

    private static String card(CalorieDial dial) throws Exception {
        Map<String, Object> model = TheCalorieBarFollowsTheBigFigureTest
                .cardFor(TheCalorieBarFollowsTheBigFigureTest.meal(1207, 120, 45, 25), 2);
        model.put("nutritionDial", dial);
        return TheNutritionCardWarnsWhenTargetsDisagreeTest.render(model);
    }

    private static String cut(String html, String around) {
        Matcher piece = Pattern.compile(around).matcher(html);
        assertThat(piece.find()).as(around).isTrue();
        return piece.group();
    }
}
