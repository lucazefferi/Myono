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
 * Più schede si progettano insieme (05/12, Luca: «deve essere più veloce, massimo 20 secondi d'attesa»). Una chiamata
 * sola per la settimana chiedeva 44-83 secondi a medio: ora una chiamata breve decide lo scheletro, e le schede partono
 * tutte insieme. Il servizio vero, con il catalogo e i controlli veri; il modello è finto, e ogni parte aspetta le altre:
 * se le chiamate partissero una dopo l'altra, nessuna troverebbe le altre in corsa.
 */
class TheGymCardsAreDesignedTogetherTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final GymBrief THREE = GymBrief.fromChat(3, 60, GymPlace.FULL_GYM, "voglio lo stacco");
    private static final List<String> WEEK = List.of("Monday: free", "Wednesday: free", "Friday: free");

    private static final String SKELETON = """
            {"cards":[
              {"name":"Spinta","day":"MONDAY","trains":"petto, spalle, tricipiti","wanted":[]},
              {"name":"Trazione","day":"WEDNESDAY","trains":"schiena e bicipiti, con lo stacco","wanted":["Barbell_Deadlift"]},
              {"name":"Gambe","day":"FRIDAY","trains":"gambe e core","wanted":[]}],
             "unwanted":[],"wanted":["Barbell_Deadlift"],"zones":[],"asked":{"sets":[]}}
            """;

    private static final Map<String, String> PARTS = Map.of(
            "NOW DESIGN ONLY CARD 1,", card("Barbell_Bench_Press_-_Medium_Grip", "Dumbbell_Shoulder_Press",
                    "Triceps_Pushdown"),
            "NOW DESIGN ONLY CARD 2,", card("Barbell_Deadlift", "Seated_Cable_Rows",
                    "Wide-Grip_Lat_Pulldown"),
            "NOW DESIGN ONLY CARD 3,", card("Barbell_Squat", "Plank",
                    "Leg_Press"));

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

    /** Le richieste delle parti, per vedere cosa ha ricevuto ognuna. */
    private final Map<String, String> asked = new ConcurrentHashMap<>();
    /** What the fake model answers to the first step before the good skeleton, and what it was asked each time. */
    private final java.util.Deque<String> badSkeletons = new java.util.concurrent.ConcurrentLinkedDeque<>();
    private final List<String> skeletonAsks = new java.util.concurrent.CopyOnWriteArrayList<>();

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private static String card(String... ids) {
        StringBuilder exercises = new StringBuilder();
        for (String id : ids) {
            exercises.append(exercises.isEmpty() ? "" : ",")
                    .append("{\"id\":\"").append(id).append("\",\"sets\":3,\"reps\":10,\"rest\":120,\"note\":\"\"}");
        }
        // Un nome e un giorno diversi da quelli dello scheletro: vince lo scheletro.
        return "{\"cards\":[{\"name\":\"Altro nome\",\"day\":\"SUNDAY\",\"why\":\"Come da piano.\",\"exercises\":["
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
     * Il modello finto: lo scheletro alla richiesta del primo passo, la scheda giusta a ogni parte. Ogni parte aspetta che
     * le altre siano in corsa; {@code together} diventa falso se una aspetta invano.
     */
    private ChatClient answering(CountDownLatch parts, AtomicBoolean together) {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(client.prompt().options(any()).system(anyString()).user(anyString())).thenAnswer(invocation -> {
            String user = invocation.getArgument(0);
            ChatClient.ChatClientRequestSpec spec = mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
            when(spec.call().chatResponse()).thenAnswer(call -> {
                String reply;
                if (user.contains("FIRST STEP - PLAN THE WEEK")) {
                    skeletonAsks.add(user);
                    String bad = badSkeletons.poll();
                    reply = bad == null ? SKELETON : bad;
                } else {
                    String key = PARTS.keySet().stream().filter(user::contains).findFirst().orElseThrow();
                    asked.put(key, user);
                    parts.countDown();
                    if (!parts.await(5, TimeUnit.SECONDS)) {
                        together.set(false);
                    }
                    reply = PARTS.get(key);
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

    @Test
    @DisplayName("tre schede: lo scheletro decide nomi e giorni, le tre schede partono insieme e arrivano nell'ordine")
    void theCardsAreDesignedTogether() {
        CountDownLatch parts = new CountDownLatch(3);
        AtomicBoolean together = new AtomicBoolean(true);
        answering(parts, together);

        GymDraft draft = designer.design(ATHLETE, THREE, WEEK, List.of());

        assertThat(together).as("le tre parti in corsa insieme").isTrue();
        assertThat(draft.errorKey()).isNull();
        assertThat(draft.cards()).extracting(GymCard::name).containsExactly("Spinta", "Trazione", "Gambe");
        assertThat(draft.cards()).extracting(GymCard::day)
                .containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        assertThat(draft.cards().get(1).exercises()).extracting(ScannedExercise::catalogId)
                .contains("Barbell_Deadlift");
        // Ogni parte vede tutto lo scheletro, e l'esercizio chiesto va solo alla scheda a cui lo scheletro l'ha dato.
        assertThat(asked.get("NOW DESIGN ONLY CARD 1,")).contains("Card 3 \"Gambe\"").doesNotContain("go in this card");
        assertThat(asked.get("NOW DESIGN ONLY CARD 2,")).contains("go in this card: Barbell_Deadlift");
    }

    /** A tester, 23/12: seven sessions, full body, and twice «Myono non è riuscito a scrivere una scheda utilizzabile». */
    @Test
    @DisplayName("a skeleton without the cards asked for is asked once more, saying how many it had; twice is the refusal")
    void aShortSkeletonIsAskedAgain() {
        String one = "{\"cards\":[{\"name\":\"Total body\",\"day\":\"MONDAY\",\"trains\":\"tutto\",\"wanted\":[]}]}";
        badSkeletons.add(one);
        answering(new CountDownLatch(3), new AtomicBoolean(true));

        GymDraft draft = designer.design(ATHLETE, THREE, WEEK, List.of());

        assertThat(draft.errorKey()).isNull();
        assertThat(draft.cards()).extracting(GymCard::name).containsExactly("Spinta", "Trazione", "Gambe");
        assertThat(skeletonAsks).hasSize(2);
        assertThat(skeletonAsks.get(0)).doesNotContain("YOUR FIRST ANSWER");
        assertThat(skeletonAsks.get(1)).contains("YOUR FIRST ANSWER HAD 1 CARD(S). 3 are needed")
                .contains("3 different full-body cards");

        skeletonAsks.clear();
        badSkeletons.add(one);
        badSkeletons.add("non è JSON");
        assertThat(designer.design(ATHLETE, THREE, WEEK, List.of()).errorKey()).isEqualTo("plan.write.error.notUsable");
        assertThat(skeletonAsks).as("one more ask, not a loop").hasSize(2);
    }

    @Test
    @DisplayName("the skeleton of a week chooses the exercises (23/12): it reasons like the calls that write the cards")
    void theSkeletonReasonsLikeTheCards() {
        ChatClient client = answering(new CountDownLatch(3), new AtomicBoolean(true));

        designer.design(ATHLETE, THREE, WEEK, List.of());

        // One skeleton, three cards, and the look at what the athlete wrote (01/01): «voglio lo stacco».
        assertThat(effortsOf(client)).containsExactly(GymDesigner.CARDS_REASONING, GymDesigner.CARDS_REASONING,
                GymDesigner.CARDS_REASONING, GymDesigner.CARDS_REASONING, GymDesigner.CARDS_REASONING);
    }

    @Test
    @DisplayName("le schede si dividono in al più quattro gruppi di schede vicine")
    void theGroups() {
        assertThat(GymDesigner.groupsOf(2)).containsExactly(List.of(0), List.of(1));
        assertThat(GymDesigner.groupsOf(4)).hasSize(4);
        assertThat(GymDesigner.groupsOf(7))
                .containsExactly(List.of(0, 1), List.of(2, 3), List.of(4, 5), List.of(6));
    }
}
