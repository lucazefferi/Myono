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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.AthleteIntake;
import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.model.GymPlace;
import app.myono.model.SupportedLanguage;
import app.myono.repository.PainReportRepository;

/**
 * Una scheda sola si scrive in due metà insieme (05/12, dopo i 63 secondi di una scheda in una chiamata; Luca: «devi essere
 * assolutamente certo al massimo che non crei problemi»). Il servizio vero, con il catalogo e i controlli veri; il modello è
 * finto e risponde secondo quello che gli si chiede. Le due metà si aspettano: se partissero una dopo l'altra, nessuna
 * troverebbe l'altra in corsa. E ogni strada che non regge torna alla chiamata sola, la v1.25.51.
 */
class ACardIsWrittenInTwoHalvesTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final GymBrief ONE = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, "voglio la panca");
    private static final List<String> WEEK = List.of("Monday: free", "Wednesday: free");

    private static final String HALVES = """
            {"cards":[{"name":"Spinta e trazione","day":"WEDNESDAY","trains":"busto intero",
               "halves":[{"trains":"i fondamentali di spinta e trazione","exercises":3,
                          "wanted":["Barbell_Bench_Press_-_Medium_Grip"]},
                         {"trains":"spalle, braccia e core","exercises":3,"wanted":[]}]}],
             "unwanted":[],"wanted":["Barbell_Bench_Press_-_Medium_Grip"],"zones":[],"asked":{"sets":[]}}
            """;

    private static final String NO_HALVES = """
            {"cards":[{"name":"Spinta","day":"WEDNESDAY","trains":"busto"}],"unwanted":[],"wanted":[],"zones":[]}
            """;

    private static final String FIRST = card("Il perché della scheda intera.", "Barbell_Bench_Press_-_Medium_Grip",
            "Seated_Cable_Rows", "Wide-Grip_Lat_Pulldown");
    private static final String SECOND = card("", "Dumbbell_Shoulder_Press", "Triceps_Pushdown", "Plank");
    private static final String WHOLE = card("La chiamata sola.", "Barbell_Bench_Press_-_Medium_Grip", "Seated_Cable_Rows",
            "Wide-Grip_Lat_Pulldown", "Dumbbell_Shoulder_Press", "Triceps_Pushdown", "Plank");

    private final CoachClient coach = mock(CoachClient.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final UserService users = mock(UserService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final CoachTopicPolicy topicPolicy = mock(CoachTopicPolicy.class);
    private final SecondCheck secondCheck = mock(SecondCheck.class);
    private final PainReportRepository pains = mock(PainReportRepository.class);
    private final HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
    private final GymDesigner designer = new GymDesigner(coach, budget, language, users, clock,
            mock(AthletePortrait.class), topicPolicy, secondCheck,
            new GymCatalogue(new ExerciseCatalog(app.myono.TestJson.mapper()), pains, history, clock),
            new GymCardCheck(app.myono.TestJson.mapper()), app.myono.TestJson.mapper(), messages());

    /** Quello che il modello ha ricevuto, chiamata per chiamata, e le richieste delle metà. */
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final Map<String, String> halves = new ConcurrentHashMap<>();

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static String card(String why, String... ids) {
        StringBuilder exercises = new StringBuilder();
        for (String id : ids) {
            exercises.append(exercises.isEmpty() ? "" : ",")
                    .append("{\"id\":\"").append(id).append("\",\"sets\":3,\"reps\":10,\"rest\":120,\"note\":\"\"}");
        }
        // Un nome e un giorno diversi da quelli dello scheletro: vince lo scheletro.
        return "{\"cards\":[{\"name\":\"Altro nome\",\"day\":\"SUNDAY\",\"why\":\"" + why + "\",\"exercises\":["
                + exercises + "]}]}";
    }

    @BeforeEach
    void anAthleteWithNothingThatHurts() {
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        when(language.instructionFor(any(SupportedLanguage.class))).thenReturn("");
        when(users.getIntake(ATHLETE)).thenReturn(AthleteIntake.empty());
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 12, 5));
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(pains.openFor(ATHLETE)).thenReturn(List.of());
        when(history.openInjuries(ATHLETE)).thenReturn(List.of());
        when(topicPolicy.passes(anyString(), anyString())).thenReturn(true);
        when(secondCheck.passes(any(), anyString(), anyString())).thenReturn(true);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
    }

    /**
     * Il modello finto: lo scheletro (con o senza le metà) alla richiesta del primo passo, la metà giusta a ogni metà, la
     * scheda intera alla chiamata sola. Ogni metà aspetta l'altra; {@code together} diventa falso se aspetta invano.
     */
    private ChatClient answering(String skeleton, CountDownLatch both, AtomicBoolean together) {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(client.prompt().options(any()).system(anyString()).user(anyString())).thenAnswer(invocation -> {
            String user = invocation.getArgument(0);
            ChatClient.ChatClientRequestSpec spec = mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
            when(spec.call().chatResponse()).thenAnswer(call -> {
                String reply;
                if (user.contains("FIRST STEP - PLAN THE CARD")) {
                    calls.add("skeleton");
                    reply = skeleton;
                } else if (user.contains("NOW WRITE ONLY THE FIRST HALF") || user.contains("NOW WRITE ONLY THE SECOND HALF")) {
                    boolean first = user.contains("FIRST HALF");
                    calls.add(first ? "first" : "second");
                    halves.put(first ? "first" : "second", user);
                    both.countDown();
                    if (!both.await(5, TimeUnit.SECONDS)) {
                        together.set(false);
                    }
                    reply = first ? FIRST : SECOND;
                } else if (user.contains("SENTENCE BY SENTENCE")) {
                    calls.add("look");
                    reply = "{\"needs\":[],\"changes\":[]}";
                } else {
                    calls.add("whole");
                    reply = WHOLE;
                }
                return new ChatResponse(List.of(new Generation(new AssistantMessage(reply))));
            });
            return spec;
        });
        return client;
    }

    /** Il livello di ragionamento di ogni chiamata, nell'ordine: lo scheletro è la prima, prima che partano le altre. */
    private static List<String> effortsOf(ChatClient client) {
        org.mockito.ArgumentCaptor<org.springframework.ai.chat.prompt.ChatOptions.Builder<?>> options =
                org.mockito.ArgumentCaptor.forClass(org.springframework.ai.chat.prompt.ChatOptions.Builder.class);
        org.mockito.Mockito.verify(client.prompt(), org.mockito.Mockito.atLeastOnce()).options(options.capture());
        // Le chiamate con null sono quelle della verifica, che passa anche lei da options(any()).
        return options.getAllValues().stream().filter(java.util.Objects::nonNull)
                .map(builder -> ((org.springframework.ai.openai.OpenAiChatOptions) builder.build()).getReasoningEffort())
                .toList();
    }

    private static List<String> idsOf(GymDraft draft) {
        return draft.cards().get(0).exercises().stream().map(ScannedExercise::catalogId).toList();
    }

    @Test
    @DisplayName("una scheda: lo scheletro decide nome, giorno e metà, le due metà partono insieme e tornano nell'ordine")
    void theHalvesAreWrittenTogether() {
        CountDownLatch both = new CountDownLatch(2);
        AtomicBoolean together = new AtomicBoolean(true);
        answering(HALVES, both, together);

        GymDraft draft = designer.design(ATHLETE, ONE, WEEK, List.of());

        assertThat(together).as("le due metà in corsa insieme").isTrue();
        assertThat(draft.errorKey()).isNull();
        assertThat(calls).as("lo scheletro, poi le due metà, e nessuna chiamata sola")
                .startsWith("skeleton").contains("first", "second").doesNotContain("whole").endsWith("look").hasSize(4);
        GymCard card = draft.cards().get(0);
        assertThat(card.name()).isEqualTo("Spinta e trazione");
        assertThat(card.day()).isEqualTo(DayOfWeek.WEDNESDAY);
        assertThat(card.summary()).startsWith("Il perché della scheda intera.");
        assertThat(idsOf(draft)).as("la prima metà e poi la seconda").containsExactly(
                "Barbell_Bench_Press_-_Medium_Grip", "Seated_Cable_Rows", "Wide-Grip_Lat_Pulldown",
                "Dumbbell_Shoulder_Press", "Triceps_Pushdown", "Plank");
        // Ogni metà vede il piano intero; l'esercizio chiesto va alla metà a cui lo scheletro l'ha dato, e il perché lo
        // scrive solo la prima.
        assertThat(halves.get("first")).contains("Second half, 3 exercises: spalle, braccia e core")
                .contains("go in this half: Barbell_Bench_Press_-_Medium_Grip").contains("WHOLE card");
        assertThat(halves.get("second")).contains("First half, 3 exercises").doesNotContain("go in this half")
                .contains("Leave \"why\" empty");
    }

    @Test
    @DisplayName("lo scheletro ragiona a basso, le due metà che scrivono gli esercizi al livello delle schede")
    void theSkeletonThinksLess() {
        ChatClient client = answering(HALVES, new CountDownLatch(2), new AtomicBoolean(true));

        designer.design(ATHLETE, GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, null), WEEK, List.of());

        // 06/12: lo scheletro era 25,7 dei 39 secondi di una proposta, con quasi quattro volte il ragionamento di una metà.
        assertThat(effortsOf(client)).containsExactly(GymDesigner.SKELETON_REASONING, GymDesigner.CARDS_REASONING,
                GymDesigner.CARDS_REASONING);
        assertThat(GymDesigner.SKELETON_REASONING).isEqualTo("low");
    }

    @Test
    @DisplayName("con parole da capire lo scheletro ragiona come chi scrive le schede: è lì che si decide che cosa vogliono dire")
    void wordsAreReasonedOn() {
        ChatClient client = answering(HALVES, new CountDownLatch(2), new AtomicBoolean(true));

        designer.design(ATHLETE, ONE, WEEK, List.of());

        assertThat(effortsOf(client)).hasSize(4).containsOnly(GymDesigner.CARDS_REASONING);
    }

    @Test
    @DisplayName("con la variabile a medium lo scheletro torna a ragionare come prima")
    void theSkeletonCanGoBack() {
        designer.setSkeletonReasoning("medium");
        ChatClient client = answering(HALVES, new CountDownLatch(2), new AtomicBoolean(true));

        designer.design(ATHLETE, ONE, WEEK, List.of());

        assertThat(effortsOf(client)).containsExactly("medium", "medium", "medium", "medium");
    }

    @Test
    @DisplayName("uno scheletro senza le metà non fa fallire niente: si torna alla chiamata sola")
    void anUnreadableSkeletonFallsBackToOneCall() {
        answering(NO_HALVES, new CountDownLatch(0), new AtomicBoolean(true));

        GymDraft draft = designer.design(ATHLETE, ONE, WEEK, List.of());

        assertThat(draft.errorKey()).isNull();
        assertThat(calls).containsExactly("skeleton", "whole", "look");
        assertThat(idsOf(draft)).hasSize(6);
    }

    @Test
    @DisplayName("con l'interruttore spento è la chiamata sola della v1.25.51, senza scheletro")
    void switchedOffItIsOneCall() {
        designer.setSingleInParts(false);
        answering(HALVES, new CountDownLatch(0), new AtomicBoolean(true));

        GymDraft draft = designer.design(ATHLETE, ONE, WEEK, List.of());

        assertThat(draft.errorKey()).isNull();
        assertThat(calls).containsExactly("whole", "look");
    }

    @Test
    @DisplayName("una scheda rifatta su quella di prima resta una chiamata sola")
    void aRevisionIsOneCall() {
        answering(HALVES, new CountDownLatch(0), new AtomicBoolean(true));
        GymDraft first = GymDraft.of(List.of(new GymCard("Spinta", DayOfWeek.MONDAY, "Perché.",
                List.of(new ScannedExercise("Panca piana", List.of(), null, "Barbell_Bench_Press_-_Medium_Grip")))));

        GymDraft draft = designer.revise(ATHLETE, ONE, first.cards(), "più spalle", WEEK);

        assertThat(draft.errorKey()).isNull();
        assertThat(calls).containsExactly("whole", "look");
    }

    @Test
    @DisplayName("le metà si leggono solo se sono due, con almeno un esercizio l'una e da 4 a 9 insieme")
    void theHalvesHaveTheirBounds() {
        assertThat(designer.halvesOf(HALVES)).isNotNull();
        assertThat(designer.halvesOf(NO_HALVES)).isNull();
        assertThat(designer.halvesOf(HALVES.replace("\"exercises\":3,\n", "\"exercises\":0,\n")
                .replace("\"exercises\":3,\"wanted\":[]", "\"exercises\":0,\"wanted\":[]"))).isNull();
        assertThat(designer.halvesOf(HALVES.replace("\"exercises\":3,\"wanted\":[]", "\"exercises\":7,\"wanted\":[]")))
                .as("dieci esercizi sono troppi").isNull();
        assertThat(designer.halvesOf(HALVES.replace("\"exercises\":3,\"wanted\":[]", "\"exercises\":1,\"wanted\":[]")))
                .as("quattro bastano").isNotNull();
    }
}
