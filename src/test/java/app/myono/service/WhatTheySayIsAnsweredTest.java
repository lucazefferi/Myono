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
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.AthleteIntake;
import app.myono.dto.GymBrief;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanWishes;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.model.BodyArea;
import app.myono.model.GymPlace;
import app.myono.model.SupportedLanguage;
import app.myono.service.GymCardCheck.Line;
import app.myono.service.GymCardCheck.Reading;

/**
 * What an athlete writes is reasoned by the model, not matched against our list of cases (Davide, 01/01: <i>«ci possono essere altri
 * 8.000 problemi [...] bisogna creare un modello che sia abbastanza intelligente e flessibile da poterli gestire con logica»</i>).
 * Here is what Java guarantees of it: all the words arrive, the needs go to who writes each card, the finished cards are looked at
 * again against the words, and only a change that holds is taken.
 */
class WhatTheySayIsAnsweredTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String ROW = "Seated_Cable_Rows";
    private static final String LEGS = card("Barbell_Squat", "Leg_Press", "Lying_Leg_Curls", "Plank");
    private static final String UPPER = card(BENCH, ROW, "Dumbbell_Shoulder_Press", "Crunches");
    private static final String SKELETON = """
            {"cards":[{"name":"Gambe","trains":"gambe","exercises":["Barbell_Squat","Leg_Press","Lying_Leg_Curls","Plank"],"wanted":[]},
              {"name":"Parte alta","trains":"petto e schiena","exercises":["%s","%s","Dumbbell_Shoulder_Press","Crunches"],"wanted":[]}],
             "unwanted":[],"wanted":["%s"],"zones":[],"asked":{},
             "needs":[{"need":"sta seduto dodici ore","means":"apre le anche e la schiena alta","by":["%s"]}]}""".formatted(BENCH, ROW, BENCH, ROW);

    private final CoachClient coach = mock(CoachClient.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final UserService users = mock(UserService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final CoachTopicPolicy topicPolicy = mock(CoachTopicPolicy.class);
    private final SecondCheck secondCheck = mock(SecondCheck.class);
    private final app.myono.repository.PainReportRepository pains = mock(app.myono.repository.PainReportRepository.class);
    private final HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
    private final ExerciseCatalog catalog = new ExerciseCatalog(app.myono.TestJson.mapper());
    private final GymCardCheck check = new GymCardCheck(app.myono.TestJson.mapper());
    private final GymDesigner designer = new GymDesigner(coach, budget, language, users, clock, mock(AthletePortrait.class),
            topicPolicy, secondCheck, new GymCatalogue(catalog, pains, history, clock), check, app.myono.TestJson.mapper(), messages());
    private final List<String> asked = new CopyOnWriteArrayList<>();

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static String card(String... ids) {
        return "{\"cards\":[{\"name\":\"-\",\"why\":\"Ecco.\",\"exercises\":[" + Arrays.stream(ids).map(WhatTheySayIsAnsweredTest::exercise)
                .collect(Collectors.joining(",")) + "]}]}";
    }

    private static String exercise(String id) {
        return "{\"id\":\"" + id + "\",\"sets\":3,\"reps\":\"8-10\",\"rest\":120,\"note\":\"\"}";
    }

    private static String change(int card, String out, String in) {
        return "{\"card\":" + card + ",\"out\":\"" + out + "\",\"in\":" + in + "}";
    }

    @BeforeEach
    void anAthlete() {
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        when(language.instructionFor(any(SupportedLanguage.class))).thenReturn("");
        when(users.getIntake(ATHLETE)).thenReturn(AthleteIntake.empty());
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2027, 1, 1));
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(topicPolicy.passes(anyString(), anyString())).thenReturn(true);
        when(secondCheck.passes(any(), anyString(), anyString())).thenReturn(true);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
    }

    /** The model: the skeleton, its two cards, and this answer to the second look. */
    private GymDraft designed(String words, String look) {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(client.prompt().options(any()).system(anyString()).user(anyString())).thenAnswer(invocation -> {
            String user = invocation.getArgument(0);
            asked.add(user);
            String reply = user.contains("FIRST STEP") ? SKELETON : user.contains("ONLY CARD 1,") ? LEGS : user.contains("ONLY CARD 2,") ? UPPER
                    : user.contains("SENTENCE BY SENTENCE") ? look : "non lo so";
            ChatClient.ChatClientRequestSpec spec = mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
            when(spec.call().chatResponse()).thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(reply)))));
            return spec;
        });
        GymDraft draft = designer.design(ATHLETE, GymBrief.fromChat(2, 60, GymPlace.FULL_GYM, words), List.of(), List.of());
        assertThat(draft.errorKey()).isNull();
        return draft;
    }

    private static List<String> ids(GymDraft draft, int card) {
        return draft.cards().get(card).exercises().stream().map(ScannedExercise::catalogId).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Devo recuperare forza sulla gamba destra", "Faccio il muratore e la sera sono a pezzi",
            "Sto seduto dodici ore al giorno", "Ho partorito tre mesi fa", "In palestra mi vergogno a usare il bilanciere"})
    @DisplayName("qualunque cosa scrivano: le parole intere arrivano, il bisogno va a chi scrive ogni scheda, e le schede si rileggono")
    void everySentenceGoesTheSameWay(String words) {
        GymDraft draft = designed(words, "{\"needs\":[{\"need\":\"x\",\"by\":[\"single-leg-press\",\"mai-visto\"]}],\"changes\":["
                + change(1, "Leg_Press", exercise("single-leg-press")) + "]}");

        assertThat(asked).as("ogni chiamata ha le parole").allMatch(one -> one.contains(words));
        assertThat(asked.stream().filter(one -> one.contains("NOW DESIGN ONLY CARD"))).hasSize(2)
                .allMatch(one -> one.contains("- sta seduto dodici ore: apre le anche e la schiena alta"));
        assertThat(asked.get(asked.size() - 1)).contains("SENTENCE BY SENTENCE").contains("2.Leg_Press 3x8-10");
        assertThat(ids(draft, 0)).contains("single-leg-press").doesNotContain("Leg_Press");
        assertThat(draft.needed()).as("solo quelli che ci sono").containsExactly("single-leg-press");
    }

    @Test
    @DisplayName("senza risposta, o con una che non si legge, le schede restano com'erano")
    void withoutAnAnswerTheCardsStay() {
        assertThat(ids(designed("Sto seduto tutto il giorno", "non lo so"), 0)).contains("Barbell_Squat", "Leg_Press", "Lying_Leg_Curls");
    }

    private Reading cards() {
        return check.read("{\"cards\":[" + inner(LEGS) + "," + inner(UPPER) + "],\"wanted\":[\"" + BENCH + "\"]}",
                GymBrief.fromChat(2, 60, GymPlace.FULL_GYM, null));
    }

    private static String inner(String card) {
        return card.substring("{\"cards\":[".length(), card.length() - 2);
    }

    private static Line line(String id, int sets) {
        return new Line(id, sets, 8, 10, 90, "Parti dal lato debole.", null);
    }

    @Test
    @DisplayName("si può cambiare un esercizio, i suoi numeri e la sua nota, aggiungerne uno e toglierne uno")
    void everyKindOfChange() {
        GymCatalogue.Allowed allowed = allowed(EnumSet.noneOf(BodyArea.class));
        assertThat(check.changed(cards(), 0, "Leg_Press", line("single-leg-press", 3), allowed).has("single-leg-press")).isTrue();
        assertThat(check.changed(cards(), 0, "Leg_Press", line("Leg_Press", 4), allowed).sheets().get(0).lines().get(1).sets()).isEqualTo(4);
        assertThat(check.changed(cards(), 0, "", line("single-leg-calf-raise", 3), allowed).sheets().get(0).lines()).hasSize(5);
        assertThat(check.changed(cards(), 0, "Plank", null, allowed).has("Plank")).isFalse();
    }

    @Test
    @DisplayName("quello che non regge non entra: fuori catalogo, già in un'altra scheda, al posto di uno chiesto per nome, su un dolore")
    void whatDoesNotHoldStaysOut() {
        GymCatalogue.Allowed allowed = allowed(EnumSet.noneOf(BodyArea.class));
        Reading cards = cards();
        assertThat(check.changed(cards, 0, "Leg_Press", line("mai-visto", 3), allowed)).isSameAs(cards);
        assertThat(check.changed(cards, 0, "Leg_Press", line(ROW, 3), allowed)).isSameAs(cards);
        assertThat(check.changed(cards, 1, BENCH, line("Incline_Dumbbell_Press", 3), allowed)).isSameAs(cards);
        assertThat(check.changed(cards, 1, BENCH, null, allowed)).isSameAs(cards);
        assertThat(check.changed(cards, 7, "Leg_Press", line("single-leg-press", 3), allowed)).isSameAs(cards);
        GymCatalogue.Allowed sore = allowed(EnumSet.of(BodyArea.KNEE));
        String closed = allowed.byId().keySet().stream().filter(id -> !sore.byId().containsKey(id)).findFirst().orElseThrow();
        assertThat(check.changed(cards, 0, "Plank", line(closed, 3), sore)).isSameAs(cards);
    }

    private GymCatalogue.Allowed allowed(EnumSet<BodyArea> sore) {
        return GymCatalogue.allowed(catalog.all(), GymPlace.FULL_GYM, sore, false);
    }

    @Test
    @DisplayName("quando il piano si crea le parole vanno alle schede anche se chi le legge dice che non sono per la palestra")
    void thePlansWordsAlwaysArrive() {
        PlanAnswers answers = PlanAnswers.none(ATHLETE).on(List.of(DayOfWeek.MONDAY), List.of(app.myono.model.SportType.STRENGTH), null, null);
        assertThat(answers.then("faccio il muratore", PlanWishes.NONE, PlanChange.NONE, true).gymWords()).isEqualTo("faccio il muratore");
        assertThat(answers.then("togli il giovedì", PlanWishes.NONE, PlanChange.NONE).gymWords()).as("una correzione dopo").isNull();
    }

    @Test
    @DisplayName("il contratto chiede i bisogni in ogni forma della risposta, e dice che le regole non sono i limiti")
    void theContractAsksForTheNeeds() {
        assertThat(GymDesigner.CONTRACT).contains("7j. \"needs\"").contains("not the limits").contains("\"needs\":[{");
        assertThat(GymDesigner.skeletonRequest(3)).contains("\"needs\":[{");
        assertThat(GymDesigner.halvesRequest()).contains("\"needs\":[{");
    }
}
