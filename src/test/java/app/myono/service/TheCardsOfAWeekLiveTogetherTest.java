package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.AthleteIntake;
import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Zone;
import app.myono.dto.DisciplineMix.Part;
import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanWishes;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;
import app.myono.repository.PainReportRepository;

/**
 * The three gym cards of a plan with three runs (Luca, 23/12, with the screenshots: <i>«è così difficile fare delle schede
 * decenti? Gambe ogni giorno per uno che fa anche corsa nel piano?»</i>). The model answers as it did that day - the legs in
 * every card, pulldown, row and plank in all three - and its replacements are useless: what the athlete gets is what the
 * server guarantees by itself. The service, the catalogue and the checks are the real ones.
 */
class TheCardsOfAWeekLiveTogetherTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    /** What they dictated in «Ci sono esercizi che preferisci?», 394 characters: the box kept 300. */
    private static final String SAID = "Devi preparare tre schede tutte diverse una dall'altra in multifrequenza Complete"
            + " quindi che allenino tutti distretti muscolari Per le gambe Una volta alla settimana stacchi da terra una volta"
            + " alla settimana leg curl seduto Alterna panca piana bilanciere e panca inclinata con manubri All'inizio di ogni"
            + " scheda deve esserci un esercizio per addome Bicipiti con i manubri Alzate laterali ai cavi";

    private static final String DEADLIFT = "Barbell_Deadlift";
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String INCLINE = "Incline_Dumbbell_Press";
    private static final String LEG_CURL = "Seated_Leg_Curl";
    private static final String CURL = "Dumbbell_Bicep_Curl";
    private static final String RAISE = "Cable_Seated_Lateral_Raise";
    private static final String ROW = "Seated_Cable_Rows";
    private static final String PULLDOWN = "Wide-Grip_Lat_Pulldown";

    /** The three cards of 23/12, as the model wrote them. */
    private static final Map<String, String> CARDS = Map.of(
            "NOW DESIGN ONLY CARD 1,", card(DEADLIFT, BENCH, "Leg_Press", ROW, PULLDOWN, "Leg_Extensions", "Plank"),
            "NOW DESIGN ONLY CARD 2,", card("smith-machine-hip-thrust", INCLINE, "Leg_Extensions", LEG_CURL, ROW, PULLDOWN,
                    "Plank"),
            "NOW DESIGN ONLY CARD 3,", card(BENCH, "Leg_Press", "smith-machine-hip-thrust", ROW, PULLDOWN, "hip-abduction",
                    "Plank"));

    private static final String NAMES = """
            {"cards":[{"name":"Total body A","trains":"tutto","exercises":[],"wanted":[]},
              {"name":"Total body B","trains":"tutto","exercises":[],"wanted":[]},
              {"name":"Total body C","trains":"tutto","exercises":[],"wanted":[]}]""";

    /** Their words read as the contract asks. */
    private static final String READ = NAMES + ",\"unwanted\":[],\"wanted\":[\"" + String.join("\",\"", DEADLIFT, LEG_CURL,
            BENCH, INCLINE, CURL, RAISE) + "\"],\"zones\":[],\"asked\":{},\"opens\":[\"ABS\"],\"closed\":[\"LEGS\"],"
            + "\"times\":[{\"id\":\"" + DEADLIFT + "\",\"times\":1},{\"id\":\"" + LEG_CURL + "\",\"times\":1}]}";

    /** Their words not read at all: only what the server reads by itself is left. */
    private static final String NOT_READ = NAMES + ",\"unwanted\":[],\"wanted\":[],\"zones\":[],\"asked\":{}}";

    private final CoachClient coach = mock(CoachClient.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final UserService users = mock(UserService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final CoachTopicPolicy topicPolicy = mock(CoachTopicPolicy.class);
    private final SecondCheck secondCheck = mock(SecondCheck.class);
    private final PainReportRepository pains = mock(PainReportRepository.class);
    private final HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
    private final ExerciseCatalog catalog = new ExerciseCatalog(app.myono.TestJson.mapper());
    private final GymCatalogue catalogue = org.mockito.Mockito.spy(new GymCatalogue(catalog, pains, history, clock));
    private final GymDesigner designer = new GymDesigner(coach, budget, language, users, clock,
            mock(AthletePortrait.class), topicPolicy, secondCheck, catalogue,
            new GymCardCheck(app.myono.TestJson.mapper()), app.myono.TestJson.mapper(), messages());

    /** Every request, in order: what the coach was told. */
    private final List<String> asked = new CopyOnWriteArrayList<>();

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static String card(String... ids) {
        return "{\"cards\":[{\"name\":\"-\",\"why\":\"Come da piano.\",\"exercises\":["
                + java.util.Arrays.stream(ids).map(id -> "{\"id\":\"" + id
                        + "\",\"sets\":3,\"reps\":\"8-10\",\"rest\":120,\"note\":\"\"}").collect(Collectors.joining(","))
                + "]}]}";
    }

    @BeforeEach
    void anAthleteWhoHasTrainedForYears() {
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        when(language.instructionFor(any(SupportedLanguage.class))).thenReturn("");
        when(users.getIntake(ATHLETE)).thenReturn(AthleteIntake.empty());
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 12, 23));
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(pains.openFor(ATHLETE)).thenReturn(List.of());
        when(history.openInjuries(ATHLETE)).thenReturn(List.of());
        when(topicPolicy.passes(anyString(), anyString())).thenReturn(true);
        when(secondCheck.passes(any(), anyString(), anyString())).thenReturn(true);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        org.mockito.Mockito.doReturn(app.myono.model.Experience.OVER_FIVE).when(catalogue).gymBand(ATHLETE);
    }

    /** The model of 23/12: this skeleton, its three cards, and nothing useful when it is called again. */
    private void answering(String skeleton) {
        answering(skeleton, CARDS);
    }

    private void answering(String skeleton, Map<String, String> cards) {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(client.prompt().options(any()).system(anyString()).user(anyString())).thenAnswer(invocation -> {
            String user = invocation.getArgument(0);
            asked.add(user);
            String reply = user.contains("FIRST STEP - PLAN THE WEEK") ? skeleton
                    : cards.entrySet().stream().filter(one -> user.contains(one.getKey())).map(Map.Entry::getValue)
                            .findFirst().orElse("non lo so");
            ChatClient.ChatClientRequestSpec spec = mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
            when(spec.call().chatResponse())
                    .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(reply)))));
            return spec;
        });
    }

    /** «Nuovo piano» with three gym days and these runs, and what they dictated under the proposal: the road the words take. */
    private static GymBrief asking(int runs) {
        PlanAnswers answers = PlanAnswers.none(ATHLETE).because(PlanReason.FIT).on(List.of(DayOfWeek.MONDAY), List.of(SportType.STRENGTH), null, null)
                .then(SAID, PlanWishes.NONE, new PlanChange(null, null, null, null, null, null, true, null));
        return PlanFromAnswers.requestOf(answers, List.of(), null, null, null, LocalDate.of(2026, 12, 28), null).gym().asked().forThePlan(3).withBeside(runs == 0 ? List.of() : List.of(new Part(SportType.RUNNING, runs)));
    }

    private List<List<CatalogExercise>> cardsOf(GymDraft draft) {
        assertThat(draft.errorKey()).isNull();
        return draft.cards().stream().map(GymCard::exercises).map(exercises -> exercises.stream()
                .map(ScannedExercise::catalogId).map(id -> catalog.find(id).orElseThrow()).toList()).toList();
    }

    private static boolean trains(CatalogExercise exercise, Zone... zones) {
        return java.util.Arrays.stream(zones).anyMatch(exercise.zones()::contains);
    }

    /** How many cards have it. */
    private static long cardsWith(List<List<CatalogExercise>> cards, String id) {
        return cards.stream().filter(card -> card.stream().anyMatch(one -> one.id().equals(id))).count();
    }

    @Test
    @DisplayName("23/12, the real request: abs first in every card, the legs only as they asked, nothing twice, all they named")
    void theCardsTheyAskedFor() {
        answering(READ);

        List<List<CatalogExercise>> cards = cardsOf(designer.design(ATHLETE, asking(3), List.of(), List.of()));

        assertThat(cards).hasSize(3);
        assertThat(cards).as("«all'inizio di ogni scheda deve esserci un esercizio per addome»")
                .allSatisfy(card -> assertThat(trains(card.get(0), Zone.ABS)).isTrue());
        assertThat(cards.stream().flatMap(List::stream).filter(one -> trains(one, Zone.LEGS, Zone.GLUTES))
                .map(CatalogExercise::id)).as("«per le gambe una volta stacchi, una volta leg curl», and nothing else")
                .containsExactlyInAnyOrder(DEADLIFT, LEG_CURL);
        assertThat(List.of(DEADLIFT, LEG_CURL, BENCH, INCLINE, CURL, RAISE)).as("every exercise they named")
                .allSatisfy(id -> assertThat(cardsWith(cards, id)).isPositive());
        assertThat(cards.stream().flatMap(List::stream).map(CatalogExercise::id))
                .as("«Esercizi diversi di default»: the bench they named too").doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("their words not read by the model: still the legs in two cards at most, and no exercise in two cards")
    void whatTheServerHoldsByItself() {
        answering(NOT_READ);

        List<List<CatalogExercise>> cards = cardsOf(designer.design(ATHLETE, asking(3), List.of(), List.of()));

        assertThat(cards.stream().filter(card -> card.stream().anyMatch(one -> trains(one, Zone.LEGS, Zone.GLUTES))))
                .as("three runs in the plan: the legs in two cards").hasSizeLessThanOrEqualTo(GymCardCheck.MOST_LEG_CARDS);
        assertThat(cards.stream().flatMap(List::stream).map(CatalogExercise::id)).doesNotHaveDuplicates();
        assertThat(List.of(DEADLIFT, LEG_CURL, INCLINE, CURL, RAISE)).as("read by the server in their words")
                .allSatisfy(id -> assertThat(cardsWith(cards, id)).isPositive());
    }

    @Test
    @DisplayName("the coach is told the whole request and the runs of the plan; without runs the legs can be in every card")
    void theCoachKnowsThePlan() {
        answering(NOT_READ);
        designer.design(ATHLETE, asking(3), List.of(), List.of());

        assertThat(asked.get(0)).contains("Alzate laterali ai cavi").contains("the same plan also has: running 3 times");

        List<List<CatalogExercise>> cards = cardsOf(designer.design(ATHLETE, asking(0), List.of(), List.of()));
        assertThat(cards).as("only the gym: a full body has its legs")
                .allSatisfy(card -> assertThat(card).anyMatch(one -> trains(one, Zone.LEGS, Zone.GLUTES)));
    }

    @Test
    @DisplayName("the warm-up is on the first main lift, not on the exercise for the abs that opens the card")
    void theWarmUpIsOnTheLift() {
        answering(READ);

        GymDraft draft = designer.design(ATHLETE, asking(3), List.of(), List.of());

        assertThat(draft.cards().get(0).summary()).contains("due serie leggere di Stacco da terra");
    }

    @Test
    @DisplayName("the skeleton chooses the exercises of every card, and each card is written with the ones it was given")
    void theWeekIsChosenInOnePlace() {
        String skeleton = NAMES.replaceFirst("\"exercises\":\\[]", "\"exercises\":[\"" + DEADLIFT + "\",\"" + BENCH + "\"]")
                .replace("\"name\":\"Total body B\",\"trains\":\"tutto\",\"exercises\":[]",
                        "\"name\":\"Total body B\",\"trains\":\"tutto\",\"exercises\":[\"" + INCLINE + "\"]")
                + ",\"wanted\":[]}";
        answering(skeleton);

        designer.design(ATHLETE, asking(3), List.of(), List.of());

        assertThat(asked.get(0)).contains("\"exercises\" the catalogue ids of ITS exercises");
        assertThat(asked.stream().filter(one -> one.contains("NOW DESIGN ONLY CARD 3,")).findFirst().orElseThrow())
                .as("each part sees what the others have")
                .contains("Exercises: " + DEADLIFT + ", " + BENCH).contains("Exercises: " + INCLINE)
                .contains("one that NO card of the plan has");
        assertThat(Set.copyOf(asked)).hasSizeGreaterThanOrEqualTo(4);
    }

    /**
     * Davide, 28/12, from the testers: <i>«per corsa e palestra gli mette solo in palestra pochissimo upper e quasi tutti
     * esercizi di catena cinetica posteriore»</i>. The coach is asked to change them, and here changes nothing.
     */
    @Test
    @DisplayName("28/12, two gym days and three runs: the upper body is at least half of the work, and the quadriceps are there")
    void theGymOfARunnerIsBalanced() {
        String two = "{\"cards\":[{\"name\":\"Forza corsa\",\"trains\":\"gambe\",\"exercises\":[],\"wanted\":[]},"
                + "{\"name\":\"Parte alta\",\"trains\":\"parte alta\",\"exercises\":[],\"wanted\":[]}],\"unwanted\":[],\"wanted\":[]}";
        answering(two, Map.of(
                "NOW DESIGN ONLY CARD 1,", card("Romanian_Deadlift", "smith-machine-hip-thrust", LEG_CURL, "hip-abduction",
                        "Standing_Calf_Raises", "Plank"),
                "NOW DESIGN ONLY CARD 2,", card("Machine_Bench_Press", ROW, "glute-bridge", "Dead_Bug")));
        GymBrief brief = GymBrief.forAPlan(2)
                .withBeside(List.of(new Part(SportType.RUNNING, 3)));

        List<CatalogExercise> week = cardsOf(designer.design(ATHLETE, brief, List.of(), List.of())).stream()
                .flatMap(List::stream).toList();

        assertThat(asked).as("asked to the coach first").anyMatch(one -> one.contains("fewer exercises for the upper body than"))
                .anyMatch(one -> one.contains("most of the leg work of the week is for the glutes"));
        assertThat(week.stream().filter(one -> trains(one, Zone.CHEST, Zone.BACK, Zone.SHOULDERS, Zone.ARMS))).as("upper body")
                .hasSizeGreaterThanOrEqualTo((int) week.stream().filter(one -> trains(one, Zone.LEGS, Zone.GLUTES)).count());
        assertThat(week).as("«quadricipiti zero»")
                .anyMatch(one -> one.primaryMuscles().contains(CatalogExercise.Muscle.QUADRICEPS));
    }

    /** The four cards Davide was given on 01/01, beside two runs a week. */
    private static final List<List<String>> NO_LEGS = List.of(
            List.of("Dumbbell_Shoulder_Press", RAISE, CURL, "Triceps_Pushdown"),
            List.of(ROW, BENCH, PULLDOWN, INCLINE),
            List.of("Barbell_Curl", "Hammer_Curls", "Dips_-_Triceps_Version", "Plank"),
            List.of("Bent_Over_Barbell_Row", "Pullups", "Concentration_Curls", "Face_Pull"));

    private static String planOf(List<List<String>> cards) {
        return "{\"cards\":[" + cards.stream().map(card -> "{\"name\":\"Parte alta\",\"trains\":\"-\",\"exercises\":[\""
                + String.join("\",\"", card) + "\"],\"wanted\":[]}").collect(Collectors.joining(",")) + "]}";
    }

    private static Map<String, String> writtenAs(List<List<String>> cards) {
        return java.util.stream.IntStream.range(0, cards.size()).boxed().collect(Collectors.toMap(
                one -> "NOW DESIGN ONLY CARD " + (one + 1) + ",", one -> card(cards.get(one).toArray(String[]::new))));
    }

    private static GymBrief four(String words) {
        return new GymBrief(4, false, null, 60, null, null, words, true).withBeside(List.of(new Part(SportType.RUNNING, 2)));
    }

    private static boolean isALegCard(List<CatalogExercise> card) {
        return card.stream().filter(one -> trains(one, Zone.LEGS, Zone.GLUTES)).count() >= 3;
    }

    @Test
    @DisplayName("01/01, four cards and no legs: the plan of the week is asked again, and the server makes the card when it is not enough")
    void aWeekHasTheLegs() {
        answering(planOf(NO_LEGS), writtenAs(NO_LEGS));

        GymDraft draft = designer.design(ATHLETE, four(null), List.of(), List.of());

        assertThat(asked.stream().filter(one -> one.contains("FIRST STEP"))).as("the week, asked twice").hasSize(2)
                .last().asString().contains(GymDesigner.LEGS_LEFT_OUT);
        List<List<CatalogExercise>> cards = cardsOf(draft);
        assertThat(cards).hasSize(4).filteredOn(TheCardsOfAWeekLiveTogetherTest::isALegCard).hasSize(1);
        GymCard legs = draft.cards().stream().filter(card -> "Gambe".equals(card.name())).findFirst().orElseThrow();
        assertThat(legs.summary()).contains("le corse non prendono il posto della forza");
        List<CatalogExercise> made = cards.get(draft.cards().indexOf(legs));
        assertThat(isALegCard(made)).isTrue();
        assertThat(made).as("the quadriceps, the back of the legs").extracting(CatalogExercise::pattern)
                .contains(CatalogExercise.Pattern.SQUAT, CatalogExercise.Pattern.HINGE);
        assertThat(cards.stream().flatMap(List::stream).map(CatalogExercise::id)).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("01/01, «devo recuperare forza su gamba destra»: the legs one at a time, also when the model did not read it")
    void aWeakerLegIsTrainedAlone() {
        List<List<String>> plan = List.of(List.of("Barbell_Squat", "Leg_Press", "Lying_Leg_Curls", "Plank"), List.of(BENCH, INCLINE, RAISE),
                List.of(ROW, PULLDOWN, CURL), List.of("Dumbbell_Shoulder_Press", "Dumbbell_Flyes", "Crunches"));
        answering(planOf(plan), writtenAs(plan));

        List<CatalogExercise> legs = cardsOf(designer.design(ATHLETE, four("devo recuperare forza su gamba destra"), List.of(), List.of())).get(0);

        assertThat(legs).extracting(CatalogExercise::id).contains("single-leg-press", "single-leg-lying-leg-curl");
        assertThat(legs.stream().filter(one -> trains(one, Zone.LEGS, Zone.GLUTES) && !one.unilateral())).as("one for both legs").hasSize(1);
        assertThat(asked).as("the coach is asked to change them first").anyMatch(one -> one.contains("the athlete has one side to bring back"));
    }

    @Test
    @DisplayName("Who asked for a week without legs, or trains them in a card of theirs, gets what they asked")
    void noLegsWhenTheySaySo() {
        for (GymBrief brief : List.of(four("niente gambe, ci pensa la corsa"), four("no legs please"))) {
            asked.clear();
            answering(planOf(NO_LEGS), writtenAs(NO_LEGS));
            assertThat(cardsOf(designer.design(ATHLETE, brief, List.of(), List.of()))).as(brief.words())
                    .noneMatch(TheCardsOfAWeekLiveTogetherTest::isALegCard);
            assertThat(asked.stream().filter(one -> one.contains("FIRST STEP"))).hasSize(1);
        }
        answering(planOf(NO_LEGS), writtenAs(NO_LEGS));
        assertThat(cardsOf(designer.design(ATHLETE, four(null), List.of(), List.of("legs"))))
                .noneMatch(TheCardsOfAWeekLiveTogetherTest::isALegCard);
        assertThat(cardsOf(designer.design(ATHLETE, four("non caricare troppo le gambe"), List.of(), List.of())))
                .as("few is not none").anyMatch(TheCardsOfAWeekLiveTogetherTest::isALegCard);
    }
}
