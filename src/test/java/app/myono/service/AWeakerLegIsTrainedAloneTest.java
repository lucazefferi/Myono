package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import app.myono.dto.CatalogExercise;
import app.myono.dto.GymBrief;
import app.myono.model.BodyArea;
import app.myono.model.GymPlace;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;
import app.myono.service.GymCardCheck.Fault;
import app.myono.service.GymCardCheck.Reading;
import app.myono.service.GymCardCheck.Reason;

/**
 * Davide, 01/01: <i>«io ho scritto che devo recuperare forza su gamba destra e mi ha messo tutti esercizi non monopodalici»</i>. A
 * part with a weaker side is trained one side at a time: a card keeps one exercise for both at most, beside a one-sided one.
 */
class AWeakerLegIsTrainedAloneTest {

    private static final GymCatalogue.Allowed ALLOWED = GymCatalogue.allowed(
            new ExerciseCatalog(app.myono.TestJson.mapper()).all(), GymPlace.FULL_GYM, EnumSet.noneOf(BodyArea.class), false);
    private static final GymCardCheck CHECK = new GymCardCheck(app.myono.TestJson.mapper());
    private static final GymBrief TWO = GymBrief.fromChat(2, 60, GymPlace.FULL_GYM, null);
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String LEGS = card("Barbell_Squat", "Leg_Press", "Leg_Extensions", "Lying_Leg_Curls", "Plank");
    private static final String UPPER = card(BENCH, "Seated_Cable_Rows", "Dumbbell_Shoulder_Press");

    private static String card(String... ids) {
        return "{\"name\":\"-\",\"exercises\":[" + Arrays.stream(ids).map(id -> "{\"id\":\"" + id
                + "\",\"sets\":3,\"reps\":\"8-12\",\"rest\":90,\"note\":\"\"}").collect(Collectors.joining(",")) + "]}";
    }

    private static Reading week(String said, String... cards) {
        return CHECK.read("{\"cards\":[" + String.join(",", cards) + "]" + said + "}", TWO);
    }

    private static List<String> together(Reading reading) {
        return CHECK.faults(reading, ALLOWED).stream().filter(fault -> fault.reason() == Reason.BOTH_SIDES_TOGETHER).map(Fault::id).toList();
    }

    private static List<String> ids(Reading reading, int card) {
        return reading.sheets().get(card).lines().stream().map(GymCardCheck.Line::id).toList();
    }

    @Test
    @DisplayName("con una gamba da recuperare resta un solo esercizio a due gambe per scheda; senza, niente cambia")
    void aCardKeepsOneForBothLegs() {
        assertThat(together(week(",\"oneSide\":[\"LEGS\"]", LEGS, UPPER)))
                .containsExactly("Leg_Press", "Leg_Extensions", "Lying_Leg_Curls");
        assertThat(together(week("", LEGS, UPPER))).isEmpty();
        assertThat(together(week(",\"oneSide\":[\"LEGS\"]", card("Leg_Press", BENCH, "Plank"), UPPER)))
                .as("da solo non c'è niente per la gamba debole").containsExactly("Leg_Press");
        assertThat(together(week(",\"oneSide\":[\"LEGS\"],\"wanted\":[\"Leg_Press\"]", LEGS, UPPER)))
                .as("quello chiesto resta, ed è lui quello a due gambe").containsExactly("Barbell_Squat", "Leg_Extensions", "Lying_Leg_Curls");
    }

    @Test
    @DisplayName("quello che il coach lascia a due gambe lo cambia il server con la versione a una gamba")
    void theServerPutsTheSingleLegOnes() {
        Reading changed = CHECK.oneSided(week(",\"oneSide\":[\"LEGS\"]", LEGS, UPPER), ALLOWED);

        assertThat(ids(changed, 0)).containsExactly("Barbell_Squat", "single-leg-press", "single-leg-extension",
                "single-leg-lying-leg-curl", "Plank");
        assertThat(ids(changed, 1)).as("la parte alta non si tocca").containsExactly(BENCH, "Seated_Cable_Rows", "Dumbbell_Shoulder_Press");
        assertThat(CHECK.faults(changed, ALLOWED)).isEmpty();
        assertThat(CHECK.finish(changed, ALLOWED, TWO, SupportedLanguage.ITALIAN)).hasSize(2);
    }

    @ParameterizedTest
    @EnumSource(value = GymPlace.class)
    @DisplayName("in ogni posto le gambe si allenano una alla volta, e la scheda resta intera")
    void everyPlaceHasThem(GymPlace place) {
        GymCatalogue.Allowed there = GymCatalogue.allowed(new ExerciseCatalog(app.myono.TestJson.mapper()).all(), place,
                EnumSet.noneOf(BodyArea.class), false);
        List<String> both = there.exercises().stream().filter(one -> !one.unilateral() && one.technique() <= 2
                && one.pattern() == CatalogExercise.Pattern.SQUAT).map(CatalogExercise::id).limit(2).toList();
        Reading reading = week(",\"oneSide\":[\"LEGS\"]", card(both.get(0), both.get(1), "Plank"), card("Plank"));

        List<String> after = ids(CHECK.oneSided(reading, there), 0);

        assertThat(after).hasSize(3);
        assertThat(there.byId().get(after.get(1)).unilateral()).as(place + ": " + after).isTrue();
    }

    @Test
    @DisplayName("chi rilegge il piano non rimette a due gambe un esercizio a una")
    void theReviewerDoesNotPutBothBack() {
        var cards = CHECK.finish(week("", card("single-leg-press", "Barbell_Squat", "Plank"), UPPER), ALLOWED, TWO, SupportedLanguage.ITALIAN);

        assertThat(CHECK.swapped(cards, new PlanReviewer.Swap(0, "single-leg-press", "Leg_Press"), ALLOWED, GymCardCheck.WeekRules.NONE,
                SupportedLanguage.ITALIAN)).isNull();
        assertThat(CHECK.swapped(cards, new PlanReviewer.Swap(0, "Barbell_Squat", "Leg_Press"), ALLOWED, GymCardCheck.WeekRules.NONE,
                SupportedLanguage.ITALIAN)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"devo recuperare forza su gamba destra", "Devo recuperare forza sulla gamba destra dopo l'operazione",
            "la gamba sinistra è più debole", "ho una gamba molto più debole dell'altra", "rinforzare il quadricipite dx",
            "I need to get strength back in my right leg", "my left leg is weaker"})
    @DisplayName("una gamba più debole si legge dalle parole, anche se il modello non la dice")
    void theWordsSayIt(String words) {
        assertThat(WeakerSide.ofTheLegs(words)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ho male alla gamba destra", "non voglio sforzare la gamba destra", "voglio gambe più forti",
            "corro tre volte a settimana", "più forza sulla panca. Gamba destra operata nel 2019"})
    @DisplayName("un dolore, o le gambe in generale, non sono una gamba più debole")
    void otherWordsDoNot(String words) {
        assertThat(WeakerSide.ofTheLegs(words)).isFalse();
    }

    private static PlanNoteReader.Read heard(String words, SportType... sports) {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        ChatClient.ChatClientRequestSpec spec = mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
        when(client.prompt().options(any()).system(anyString()).user(anyString())).thenReturn(spec);
        when(spec.call().chatResponse()).thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("{\"gym\":false}")))));
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        return new PlanNoteReader(coach, budget, app.myono.TestJson.mapper()).read(UUID.randomUUID(),
                new PlanNoteReader.Now(List.of(sports), List.of(), null, Set.of(), 60, 12), words);
    }

    @Test
    @DisplayName("le parole arrivano a chi scrive le schede anche se il lettore del piano non le dà alla palestra")
    void theWordsReachWhoWritesTheCards() {
        assertThat(heard("devo recuperare forza su gamba destra", SportType.RUNNING, SportType.STRENGTH).change().gym()).isTrue();
        assertThat(heard("togli il giovedì", SportType.RUNNING, SportType.STRENGTH).change().gym()).isFalse();
        assertThat(heard("devo recuperare forza su gamba destra", SportType.RUNNING).change().gym()).as("senza palestra").isFalse();
    }

    @Test
    @DisplayName("il coach ha la regola, e il campo è in ogni forma della risposta")
    void theCoachIsToldOfIt() {
        assertThat(GymDesigner.CONTRACT).contains("7j. \"oneSide\"").contains("\"oneSide\":[]}");
        assertThat(GymDesigner.skeletonRequest(3)).contains("\"oneSide\":[]").contains("7j");
    }
}
