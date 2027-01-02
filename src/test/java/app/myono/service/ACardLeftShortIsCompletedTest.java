package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.AthleteIntake;
import app.myono.dto.GymBrief;
import app.myono.dto.GymDraft;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.model.GymPlace;
import app.myono.model.SupportedLanguage;
import app.myono.repository.PainReportRepository;

/**
 * A card left short is completed (18/12).
 */
class ACardLeftShortIsCompletedTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String ROW = "One-Arm_Dumbbell_Row";
    private static final String PULLDOWN = "Wide-Grip_Lat_Pulldown";
    private static final String RAISE = "Side_Lateral_Raise";
    private static final String PRESS = "Dumbbell_Shoulder_Press";
    private static final GymBrief PLAIN = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, null);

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

    private static ResourceBundleMessageSource messages() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    @BeforeEach
    void anAthleteWithNothingThatHurts() {
        // La strada della chiamata sola, con le risposte del modello in fila: le due metà di una scheda sola hanno la loro prova
        // (ACardIsWrittenInTwoHalvesTest), e da lì in poi i controlli sono questi.
        designer.setSingleInParts(false);
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        when(language.instructionFor(any(SupportedLanguage.class))).thenReturn("");
        when(users.getIntake(ATHLETE)).thenReturn(AthleteIntake.empty());
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 12, 4));
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(pains.openFor(ATHLETE)).thenReturn(List.of());
        when(history.openInjuries(ATHLETE)).thenReturn(List.of());
        when(topicPolicy.passes(anyString(), anyString())).thenReturn(true);
        when(secondCheck.passes(any(), anyString(), anyString())).thenReturn(true);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
    }

    private ChatClient answering(String... replies) {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        var call = when(client.prompt().options(any()).system(anyString()).user(anyString()).call().chatResponse());
        for (String reply : replies) {
            call = call.thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(reply)))));
        }
        return client;
    }

    /** Una scheda con questi esercizi, e gli esercizi che il coach ha letto come voluti. */
    private static String card(List<String> wanted, String... ids) {
        StringBuilder exercises = new StringBuilder();
        for (String id : ids) {
            exercises.append(exercises.isEmpty() ? "" : ",")
                    .append("{\"id\":\"").append(id).append("\",\"sets\":3,\"reps\":10,\"rest\":90,\"note\":\"\"}");
        }
        return "{\"cards\":[{\"name\":\"Parte alta\",\"why\":\"Quello che hai chiesto.\",\"exercises\":[" + exercises
                + "]}],\"unwanted\":[],\"wanted\":[" + String.join(",", wanted.stream().map(id -> "\"" + id + "\"").toList())
                + "]}";
    }

    private static List<String> idsOf(GymDraft draft) {
        return draft.cards().get(0).exercises().stream().map(ScannedExercise::catalogId).toList();
    }

    /**
     * Luca, 18/12, on the plan's cards: <i>«una scheda sola è buona, le altre troppo corte, perché?»</i> - «Gambe» with three
     * exercises, two of them for the abs. What could not be used (out of the catalogue the athlete has, for their pain or
     * their place) left the card after two rounds of repairs, and nothing took its place.
     */
    @Test
    @DisplayName("una scheda rimasta corta dopo le correzioni si completa con esercizi che si possono usare")
    void aShortCardIsCompleted() {
        ChatClient client = answering(card(List.of(), BENCH, "Not_A_Catalogue_Id_1", "Not_A_Catalogue_Id_2", ROW,
                        "Not_A_Catalogue_Id_3", "Not_A_Catalogue_Id_4", PULLDOWN),
                "non è JSON", "nemmeno questo",
                "{\"additions\":[{\"card\":1,\"position\":4,\"id\":\"" + RAISE
                        + "\",\"sets\":3,\"reps\":12,\"rest\":60,\"note\":\"\"},{\"card\":1,\"position\":5,\"id\":\"" + PRESS
                        + "\",\"sets\":3,\"reps\":10,\"rest\":90,\"note\":\"\"},{\"card\":1,\"position\":6,\"id\":\"" + BENCH
                        + "\",\"sets\":3,\"reps\":10,\"rest\":90,\"note\":\"\"}]}");

        GymDraft draft = designer.design(ATHLETE, PLAIN, List.of(), List.of());

        assertThat(draft.failed()).isFalse();
        assertThat(idsOf(draft)).as("the three that stood, and two more; one already in the card is not added twice")
                .containsExactlyInAnyOrder(BENCH, ROW, PULLDOWN, RAISE, PRESS);
        ArgumentCaptor<String> users = ArgumentCaptor.forClass(String.class);
        verify(client.prompt().options(any()).system(anyString()), atLeastOnce()).user(users.capture());
        assertThat(users.getAllValues().get(users.getAllValues().size() - 1)).contains("TOO SHORT");
    }

    /**
     * Luca, 18/12: <i>«"leggo il tuo profilo" "verifico i tuoi infortuni" "leggo le tue indicazioni" ecc»</i>. The designer
     * says each thing as it does it, and only the things it does: the pain only with a pain, the words only with words.
     */
    @Test
    @DisplayName("il designer dice quello che fa davvero, e solo quello")
    void theDesignerSaysWhatItDoes() {
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new PainReportRepository.PainReport(app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.LEFT, 7, LocalDate.of(2026, 12, 1), null)));
        answering(card(List.of(), BENCH, ROW, PULLDOWN, RAISE, PRESS));
        GymProgress progress = new GymProgress(System::nanoTime, false);

        GymDraft draft = GymProgress.during(progress,
                () -> designer.design(ATHLETE, GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, "solo parte alta"), List.of(),
                        List.of()));

        assertThat(draft.failed()).isFalse();
        assertThat(progress.saidSoFar()).extracting(GymProgress.Said::key).containsExactly("plan.wait.say.profile",
                "plan.wait.say.minding", "plan.wait.say.words", "plan.wait.say.check", "plan.wait.say.needs");
        assertThat(progress.saidSoFar().get(1).areas()).containsExactly("knee");

        when(pains.openFor(ATHLETE)).thenReturn(List.of());
        answering(card(List.of(), BENCH, ROW, PULLDOWN, RAISE, PRESS));
        GymProgress quiet = new GymProgress(System::nanoTime, false);
        GymProgress.during(quiet, () -> designer.design(ATHLETE, PLAIN, List.of(), List.of()));
        assertThat(quiet.saidSoFar()).extracting(GymProgress.Said::key).containsExactly("plan.wait.say.profile",
                "plan.wait.say.check");
    }
}
