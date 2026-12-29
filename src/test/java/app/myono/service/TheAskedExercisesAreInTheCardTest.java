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
 * Un tester, 04/12, con «panca, rematore, lat machine, alzate laterali e spinte con manubri sopra la testa» scritti in
 * «Esercizi che vuoi o che non vuoi»: la scheda li aveva, ma con squat, stacco rumeno e plank - una «Total body» - e Luca:
 * <i>«Se l'utente dice che vuole determinati esercizi, devono per forza esserci nella scheda. Per forza.»</i> Il coach dice
 * quali ha letto ({@code wanted}); quello che manca gli si chiede di metterlo, e se ancora manca lo mette Java; il taglio ai
 * minuti chiesti non toglie mai un esercizio chiesto. E chi progetta ragiona al livello delle schede, alto.
 */
class TheAskedExercisesAreInTheCardTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final String ROW = "One-Arm_Dumbbell_Row";
    private static final String PULLDOWN = "Wide-Grip_Lat_Pulldown";
    private static final String RAISE = "Side_Lateral_Raise";
    private static final String PRESS = "Dumbbell_Shoulder_Press";
    private static final GymBrief ASKED = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM,
            "panca, rematore, lat machine, alzate laterali e spinte con manubri sopra la testa");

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

    @Test
    @DisplayName("un esercizio chiesto che manca: il coach è richiamato per metterlo, al posto che sceglie lui")
    void aMissingAskedExerciseIsAskedFor() {
        answering(card(List.of(BENCH, ROW, PULLDOWN, RAISE, PRESS), BENCH, ROW, PULLDOWN, PRESS),
                "{\"additions\":[{\"card\":1,\"position\":5,\"id\":\"" + RAISE
                        + "\",\"sets\":3,\"reps\":15,\"rest\":60,\"note\":\"\"}]}");

        GymDraft draft = designer.design(ATHLETE, ASKED, List.of(), List.of());

        assertThat(draft.failed()).isFalse();
        assertThat(idsOf(draft)).containsExactly(BENCH, ROW, PULLDOWN, PRESS, RAISE);
    }

    @Test
    @DisplayName("e se il coach non lo mette, lo mette Java: ci sono per forza")
    void javaPutsItThereWhenTheCoachDoesNot() {
        answering(card(List.of(BENCH, ROW, PULLDOWN, RAISE, PRESS), BENCH, ROW, PULLDOWN, PRESS), "non è JSON",
                "nemmeno questo");

        GymDraft draft = designer.design(ATHLETE, ASKED, List.of(), List.of());

        assertThat(draft.failed()).isFalse();
        assertThat(idsOf(draft)).contains(BENCH, ROW, PULLDOWN, PRESS, RAISE);
    }

    @Test
    @DisplayName("gli esercizi nominati che il coach non ha letto li legge il server, e ci sono (21/12)")
    void theServerReadsWhatTheCoachLeftOut() {
        // A tester, 21/12: «leg curl, adduzioni e abduzioni», and cards «senza gambe finché non hai il via libera» for a knee
        // report, with none of the three and an empty "wanted".
        GymBrief legs = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, "leg curl, adduzioni e abduzioni");
        answering(card(List.of(), BENCH, ROW, PULLDOWN, PRESS), "non è JSON", "nemmeno questo");

        GymDraft draft = designer.design(ATHLETE, legs, List.of(), List.of());

        assertThat(draft.failed()).isFalse();
        assertThat(idsOf(draft)).contains("Lying_Leg_Curls", "hip-adduction", "hip-abduction");
    }

    @Test
    @DisplayName("una variante dell'esercizio nominato già nella scheda basta: non se ne aggiunge un'altra")
    void aVariantAlreadyThereIsEnough() {
        GymBrief curl = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, "voglio il leg curl");
        answering(card(List.of(), BENCH, ROW, PULLDOWN, PRESS, "Seated_Leg_Curl"));

        GymDraft draft = designer.design(ATHLETE, curl, List.of(), List.of());

        assertThat(idsOf(draft)).contains("Seated_Leg_Curl").doesNotContain("Lying_Leg_Curls");
    }

    @Test
    @DisplayName("il taglio ai minuti chiesti toglie quello che l'atleta non ha chiesto, mai quello che ha chiesto")
    void theMinutesNeverCutAnAskedExercise() {
        GymBrief short30 = GymBrief.fromChat(1, 30, GymPlace.FULL_GYM, "panca e alzate laterali");
        answering(card(List.of(BENCH, RAISE), BENCH, PULLDOWN, ROW, PRESS, "Plank", RAISE));

        GymDraft draft = designer.design(ATHLETE, short30, List.of(), List.of());

        assertThat(draft.failed()).isFalse();
        assertThat(idsOf(draft)).contains(BENCH, RAISE).doesNotContain("Plank");
    }

    /** «Lunedì petto e tricipiti» in «Nuovo piano» (29/12): the first cards are those days', in the order of the week. */
    @Test
    @DisplayName("le schede di un piano sanno di che giorno sono e che cosa quel giorno deve allenare; non più giorni che schede")
    void theCardsKnowTheirDay() {
        ChatClient client = answering(card(List.of(), BENCH, ROW, PULLDOWN, RAISE, PRESS));
        java.util.Map<java.time.DayOfWeek, String> days = new java.util.EnumMap<>(java.time.DayOfWeek.class);
        days.put(java.time.DayOfWeek.WEDNESDAY, "schiena \"larga\"");
        days.put(java.time.DayOfWeek.MONDAY, "petto e tricipiti");

        designer.design(ATHLETE, ASKED.withDays(days), List.of(), List.of());

        ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(client.prompt().options(any()).system(anyString()), atLeastOnce()).user(user.capture());
        assertThat(String.join("\n", user.getAllValues())).contains("- CARD 1 is Monday's, and trains - BINDING: \"petto e tricipiti\"")
                .doesNotContain("CARD 2");
    }

    @Test
    @DisplayName("il coach sa che una lista di esercizi chiesti è la scheda, e ragiona al livello delle schede")
    void theCoachIsToldAndThinksHard() {
        ChatClient client = answering(card(List.of(BENCH, ROW, PULLDOWN, RAISE, PRESS), BENCH, ROW, PULLDOWN, RAISE,
                PRESS));

        designer.design(ATHLETE, ASKED, List.of(), List.of());

        ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
        verify(client.prompt().options(any()), atLeastOnce()).system(system.capture());
        assertThat(system.getValue()).contains("\"wanted\"").contains("THAT LIST IS THE CARD")
                // Luca, 18/12: «Schede equilibrate upper lower complete, Metti deadlift, trazioni [...]» gave three upper-body
                // cards and no deadlift - «Continua a non immettere esercizi gambe». A list beside a split is what the cards
                // must contain, not all they contain.
                .contains("THE LIST IS WHAT THE CARDS MUST CONTAIN").contains("has lower cards with a squat");
        ArgumentCaptor<ChatOptions.Builder<?>> options = ArgumentCaptor.forClass(ChatOptions.Builder.class);
        verify(client.prompt(), atLeastOnce()).options(options.capture());
        // Le chiamate con null sono quelle della verifica qui sopra, che passa anche lei da options(any()).
        ChatOptions built = options.getAllValues().stream().filter(java.util.Objects::nonNull).findFirst().orElseThrow()
                .build();
        assertThat(built).isInstanceOf(OpenAiChatOptions.class);
        // Basso dal 05/12: ad alto il ragionamento riempiva il tetto e la scheda arrivava a metà (TheGymCardsFitTheirReplyTest).
        assertThat(((OpenAiChatOptions) built).getReasoningEffort()).isEqualTo(GymDesigner.CARDS_REASONING);
    }
}
