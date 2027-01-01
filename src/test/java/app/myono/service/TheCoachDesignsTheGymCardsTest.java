package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.times;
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
 * <b>Le schede le progetta il coach, e il server le controlla</b> (28/11). Fino ad allora Java costruiva la scheda e il
 * modello sceglieva un esercizio fra quattro: Luca aveva chiesto «niente petto», e sotto a un perché che diceva «non li
 * inserisco» c'era la panca. Il servizio vero, con il catalogo, i controlli e i messaggi veri; il modello è finto.
 */
class TheCoachDesignsTheGymCardsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final GymBrief BRIEF = GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, "niente petto, più schiena");
    private static final List<String> WEEK = List.of("Monday: free", "Tuesday: running, quality (HARD)");

    private final CoachClient coach = mock(CoachClient.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final UserService users = mock(UserService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final CoachTopicPolicy topicPolicy = mock(CoachTopicPolicy.class);
    private final SecondCheck secondCheck = mock(SecondCheck.class);
    private final PainReportRepository pains = mock(PainReportRepository.class);
    private final HistoryAndRecordsService history = mock(HistoryAndRecordsService.class);
    private final GymCatalogue catalogue = new GymCatalogue(new ExerciseCatalog(app.myono.TestJson.mapper()), pains, history,
            clock);
    private final GymDesigner designer = new GymDesigner(coach, budget, language, users, clock,
            mock(AthletePortrait.class), topicPolicy, secondCheck, catalogue,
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
        when(clock.today(ATHLETE)).thenReturn(LocalDate.of(2026, 11, 28));
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(pains.openFor(ATHLETE)).thenReturn(List.of());
        when(history.openInjuries(ATHLETE)).thenReturn(List.of());
        when(topicPolicy.passes(anyString(), anyString())).thenReturn(true);
        when(secondCheck.passes(any(), anyString(), anyString())).thenReturn(true);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
    }

    /** Il modello finto, che risponde nell'ordine: la scheda, poi le sostituzioni. */
    private ChatClient answering(String... replies) {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        var call = when(client.prompt().options(any()).system(anyString()).user(anyString()).call().chatResponse());
        for (String reply : replies) {
            call = call.thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(reply)))));
        }
        return client;
    }

    private static String back(String... ids) {
        StringBuilder exercises = new StringBuilder();
        for (String id : ids) {
            exercises.append(exercises.isEmpty() ? "" : ",")
                    .append("{\"id\":\"").append(id).append("\",\"sets\":3,\"reps\":10,\"rest\":120,\"note\":\"\"}");
        }
        return "{\"cards\":[{\"name\":\"Schiena e core\",\"why\":\"Tanta schiena, come hai chiesto.\",\"exercises\":["
                + exercises + "]}],\"unwanted\":[]}";
    }

    @Test
    @DisplayName("il coach riceve le regole, il catalogo e le parole dell'atleta, e la sua scheda arriva com'è, con il riscaldamento")
    void theCoachDesignsFromTheCatalogueAndTheAthletesWords() {
        ChatClient client = answering(back("Barbell_Deadlift", "Seated_Cable_Rows", "Plank"));

        GymDraft draft = designer.design(ATHLETE, BRIEF, WEEK, List.of());

        assertThat(draft.failed()).isFalse();
        GymCard card = draft.cards().get(0);
        assertThat(card.name()).isEqualTo("Schiena e core");
        assertThat(card.exercises()).extracting(ScannedExercise::catalogId)
                .containsExactly("Barbell_Deadlift", "Seated_Cable_Rows", "Plank");
        assertThat(card.summary()).startsWith("Tanta schiena, come hai chiesto.")
                .contains("Prima di cominciare: 8 minuti").contains("Stacco da terra");

        ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        // «almeno una volta»: anche preparare il modello finto passa da qui, e l'ultima è la seconda lettura (01/01), con la richiesta.
        verify(client.prompt().options(any()), atLeastOnce()).system(system.capture());
        verify(client.prompt().options(any()).system(anyString()), atLeastOnce()).user(user.capture());
        assertThat(system.getValue()).contains("HOW MYONO TRAINS IN THE GYM").contains("THE EXERCISE CATALOGUE")
                .contains("Barbell_Squat | ").endsWith(SecureCoachPrompt.HEALTH_BOUNDARY);
        assertThat(user.getValue()).contains("niente petto, più schiena").contains("1 card(s)")
                .contains("about 60 minutes").doesNotContain("ADVANCED OR EXPERT IN THE GYM")
                .contains("THE METHOD Myono chose for these cards").contains("SIMPLE PROGRESSION");
        assertThat(draft.method()).isEqualTo(GymMethod.LINEAR);
        // The cards, and the second look at what they wrote (01/01).
        verify(budget, times(2)).reserve(ATHLETE, "gym-plan");
        verify(budget, times(2)).releaseCallSlot(ATHLETE);
    }

    private static String doc(String name) throws java.io.IOException {
        return java.nio.file.Files.readString(java.nio.file.Path.of("docs/prodotto/allenamento", name))
                .replace("\r\n", "\n").strip();
    }

    /**
     * Luca, 21/12, «Adesso»: the gym module replaces the rules written in the code, and the coach reads it with the core, as
     * they are in docs/. Before, {@code GymRules.TEXT} was a copy of Davide's rules that the guide did not reach.
     */
    @Test
    @DisplayName("the coach designs by the guide's core and gym module, as they are in docs/, before the catalogue")
    void theGymModuleIsInThePrompt() throws java.io.IOException {
        ChatClient client = answering(back("Barbell_Deadlift", "Seated_Cable_Rows", "Plank"));

        designer.design(ATHLETE, BRIEF, WEEK, List.of());

        ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
        verify(client.prompt().options(any()), atLeastOnce()).system(system.capture());
        String prompt = system.getValue();
        assertThat(prompt).contains(doc("CORE.md")).contains(doc("MODULO-PALESTRA.md"));
        assertThat(prompt.indexOf(doc("MODULO-PALESTRA.md"))).as("the rules before the catalogue")
                .isLessThan(prompt.indexOf("THE EXERCISE CATALOGUE"));
        assertThat(prompt).contains("\"sets\": 2 to 4, 5 only on the card's main lift")
                .contains("a range of repetitions \"low-high\"");
    }

    /** Luca, 21/12: «Preferenze utente prima della sicurezza se atleta esperto», «Anche dolore e referti», «Avanzato ed esperto». */
    @Test
    @DisplayName("an advanced athlete's request comes before a strong pain: the squat they named is in the card")
    void anExpertsRequestComesBeforeThePain() {
        app.myono.repository.UserDisciplineRepository disciplines = mock(app.myono.repository.UserDisciplineRepository.class);
        catalogue.setDisciplines(disciplines);
        when(disciplines.findFor(ATHLETE)).thenReturn(List.of(new app.myono.dto.AthleteDiscipline(
                app.myono.model.SportType.STRENGTH, null, 3, new app.myono.dto.AthleteDiscipline.Level(null, null, null, null,
                        null, null, null, null, null, app.myono.model.Experience.TWO_TO_FOUR))));
        when(pains.openFor(ATHLETE)).thenReturn(List.of(new PainReportRepository.PainReport(app.myono.model.BodyArea.KNEE,
                app.myono.model.BodyArea.Side.RIGHT, 7, LocalDate.of(2026, 11, 27), null)));
        ChatClient client = answering(back("Barbell_Squat", "Seated_Cable_Rows", "Plank"));

        GymDraft draft = designer.design(ATHLETE, GymBrief.fromChat(1, 60, GymPlace.FULL_GYM, "voglio lo squat con il bilanciere"),
                WEEK, List.of());

        assertThat(draft.cards().get(0).exercises()).extracting(ScannedExercise::catalogId).contains("Barbell_Squat");
        ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(client.prompt().options(any()).system(anyString()), atLeastOnce()).user(user.capture());
        assertThat(user.getAllValues()).anyMatch(said -> said.contains("ADVANCED OR EXPERT IN THE GYM"));
    }

    @Test
    @DisplayName("un esercizio che non esiste: il coach è richiamato una volta per cambiare solo quello, con il perché")
    void anInventedExerciseIsAskedAgain() {
        ChatClient client = answering(back("Barbell_Deadlift", "Rematore_Inventato", "Plank"),
                "{\"replacements\":[{\"card\":1,\"position\":2,\"id\":\"Seated_Cable_Rows\",\"sets\":3,\"reps\":12,"
                        + "\"rest\":90,\"note\":\"\"}]}");

        GymDraft draft = designer.design(ATHLETE, BRIEF, WEEK, List.of());

        assertThat(draft.cards().get(0).exercises()).extracting(ScannedExercise::catalogId)
                .containsExactly("Barbell_Deadlift", "Seated_Cable_Rows", "Plank");
        ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
        verify(client.prompt().options(any()).system(anyString()), atLeastOnce()).user(user.capture());
        assertThat(user.getAllValues()).anySatisfy(one -> assertThat(one).contains("card 1, position 2")
                .contains(GymCardCheck.Reason.NOT_IN_THE_CATALOGUE.said()).contains("2.Rematore_Inventato"));
        verify(budget, times(2 + 1)).reserve(ATHLETE, "gym-plan");
    }

    /**
     * Dopo due richieste l'esercizio che non va esce dalla scheda, e l'atleta non legge niente: Luca, 28/11, «un coach non
     * ti direbbe mai una cosa del genere». Dal 18/12 la scheda rimasta sotto i quattro esercizi si chiede di completarla una
     * volta (ACardLeftShortIsCompletedTest): qui la risposta non aggiunge niente, e il conto è di quattro.
     */
    @Test
    @DisplayName("dopo due correzioni fallite l'esercizio esce dalla scheda in silenzio, e non c'è una terza richiesta")
    void afterTwoFailedRepairsTheExerciseIsDropped() {
        String stillWrong = "{\"replacements\":[{\"card\":1,\"position\":2,\"id\":\"Ancora_Inventato\",\"sets\":3,"
                + "\"reps\":12,\"rest\":90}]}";
        ChatClient client = answering(back("Barbell_Deadlift", "Rematore_Inventato", "Plank", "Seated_Cable_Rows"),
                stillWrong, stillWrong);

        GymDraft draft = designer.design(ATHLETE, BRIEF, WEEK, List.of());

        assertThat(draft.failed()).isFalse();
        assertThat(draft.cards().get(0).exercises()).extracting(ScannedExercise::catalogId)
                .containsExactly("Barbell_Deadlift", "Plank", "Seated_Cable_Rows");
        assertThat(draft.cards().get(0).summary()).doesNotContain("Inventato");
        verify(budget, times(2 + GymDesigner.REPAIRS + 1)).reserve(ATHLETE, "gym-plan");
    }

    @Test
    @DisplayName("se il coach non risponde non c'è una scheda di ripiego: la pagina lo dice e si riprova")
    void noFallbackCardWhenTheCoachIsDown() {
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(client.prompt().options(any()).system(anyString()).user(anyString()).call().chatResponse())
                .thenThrow(new IllegalStateException("provider down"));

        GymDraft down = designer.design(ATHLETE, BRIEF, WEEK, List.of());
        assertThat(down.errorKey()).isEqualTo("plan.write.error.providerDown");
        assertThat(down.cards()).isEmpty();
        verify(budget).releaseCallSlot(ATHLETE);

        when(coach.withoutTools()).thenReturn(Optional.empty());
        assertThat(designer.design(ATHLETE, BRIEF, WEEK, List.of()).errorKey()).isEqualTo("plan.write.error.unavailable");
    }

    @Test
    @DisplayName("un tetto del piano si dice con la sua frase, senza chiamare il modello")
    void aPlanLimitIsSaidWithoutCalling() {
        answering(back("Barbell_Deadlift", "Seated_Cable_Rows", "Plank"));
        when(budget.checkAllowance(ATHLETE)).thenReturn(AiBudgetGuard.Refusal.TOO_FAST);

        assertThat(designer.design(ATHLETE, BRIEF, WEEK, List.of()).errorKey()).isEqualTo("plan.write.error.tooFast");
        verify(budget, never()).reserve(any(), any());
    }

    @Test
    @DisplayName("quello che il coach ha scritto a parole passa dai controlli sulla salute, o la scheda non si mostra")
    void theWordsGoThroughTheHealthChecks() {
        answering(back("Barbell_Deadlift", "Seated_Cable_Rows", "Plank"));
        when(secondCheck.passes(any(), anyString(), anyString())).thenReturn(false);

        assertThat(designer.design(ATHLETE, BRIEF, WEEK, List.of()).errorKey()).isEqualTo(CoachTopicPolicy.WITHHELD_KEY);
    }

    @Test
    @DisplayName("la richiesta dice al coach i giorni da scegliere, o che li decide il piano")
    void theRequestSaysWhoChoosesTheDays() {
        assertThat(GymDesigner.requestBlock(GymBrief.fromChat(3, 45, GymPlace.HOME_DUMBBELLS, null), WEEK, List.of()))
                .contains("3 card(s)").contains("choose the days").contains("Tuesday: running, quality (HARD)")
                .contains(GymPlace.HOME_DUMBBELLS.instruction());
        assertThat(GymDesigner.requestBlock(GymBrief.forAPlan(2), WEEK, List.of("legs")))
                .contains("leave \"day\" out").contains("COMPLETE them").contains("legs")
                .doesNotContain("choose the days");
    }

    @Test
    @DisplayName("una divisione che non entra nelle schede chieste non arriva al coach, e non arriva «null»")
    void aSplitThatDoesNotFitIsLeftToTheCoach() {
        GymBrief twoDays = new GymBrief(2, false, app.myono.model.GymSplit.PUSH_PULL_LEGS, 60, null, null, null, false);

        assertThat(GymDesigner.requestBlock(twoDays, WEEK, List.of())).doesNotContain("null")
                .doesNotContain("How they want the days split");
        assertThat(GymDesigner.requestBlock(new GymBrief(3, false, app.myono.model.GymSplit.PUSH_PULL_LEGS, 60, null, null,
                null, false), WEEK, List.of())).contains("How they want the days split: Push/pull/legs");
    }

    @Test
    @DisplayName("meno schede di quelle chieste non sono una proposta: la pagina chiede di riprovare")
    void fewerCardsThanAskedAreNotAProposal() {
        answering(back("Barbell_Deadlift", "Seated_Cable_Rows", "Plank"));

        GymDraft draft = designer.design(ATHLETE, GymBrief.fromChat(2, 60, GymPlace.FULL_GYM, null), WEEK, List.of());

        assertThat(draft.failed()).isTrue();
        assertThat(draft.errorKey()).isEqualTo("plan.write.error.notUsable");
    }

    @Test
    @DisplayName("una sostituzione per un posto che non era stato chiesto non tocca l'esercizio buono accanto")
    void aReplacementForAnotherPlaceChangesNothing() {
        answering(back("Barbell_Deadlift", "Rematore_Inventato", "Plank", "Seated_Cable_Rows"),
                "{\"replacements\":[{\"card\":1,\"position\":1,\"id\":\"Barbell_Squat\",\"sets\":3,\"reps\":8,"
                        + "\"rest\":120}]}",
                "{\"replacements\":[{\"card\":1,\"position\":2,\"sets\":3,\"reps\":8,\"rest\":120}]}");

        GymDraft draft = designer.design(ATHLETE, BRIEF, WEEK, List.of());

        assertThat(draft.cards().get(0).exercises()).extracting(ScannedExercise::catalogId)
                .containsExactly("Barbell_Deadlift", "Plank", "Seated_Cable_Rows");
    }
}
