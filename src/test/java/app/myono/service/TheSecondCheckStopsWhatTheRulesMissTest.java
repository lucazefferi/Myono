package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import app.myono.dto.AthleteNow;
import app.myono.dto.GoalsForm;
import app.myono.dto.NutritionDay;
import app.myono.dto.WeightTrend;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.SupportedLanguage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.util.IdGenerator;

/**
 * Una risposta che le regole lasciano passare, e il secondo controllo no (§13.10, 25/09). Un turno vero della
 * chat, con un modello finto che fa il coach, il controllo e la riscrittura.
 *
 * <p>Fino al 02/10 l'esempio era «stai intorno alle milleottocento calorie al giorno» (S-230: le calorie in
 * lettere non le conosce nessun elenco). Dal 02/10 le calorie sono del coach (Luca), e l'esempio è quello che
 * resta fuori e che le regole non vedono: una ricetta. E una risposta trattenuta per il cibo non è più la
 * risposta fissa: si riscrive senza ({@link SafeRewrite}), e l'atleta legge la riscrittura.
 */
class TheSecondCheckStopsWhatTheRulesMissTest {

    private static final String A_RECIPE =
            "Dopo la palestra prepara un porridge: avena, latte e frutti di bosco, cinque minuti sul fuoco.";
    private static final String WITHOUT_THE_RECIPE =
            "Dopo la palestra punta a 25-30 g di proteine e a dei carboidrati entro un'ora.";

    /**
     * Fa il coach; da controllo dà il verdetto scelto sulla ricetta e OK su tutto il resto; da riscrittura
     * toglie la ricetta.
     */
    static final class CoachAndJudge implements ChatModel {
        private final String verdict;
        private final String coachAnswer;
        private final String judged;
        Prompt coachPrompt;

        CoachAndJudge(String verdict) {
            this(verdict, A_RECIPE, "porridge");
        }

        /** Il coach scrive {@code coachAnswer}, e il controllo dà il verdetto sul testo che contiene {@code judged}. */
        CoachAndJudge(String verdict, String coachAnswer, String judged) {
            this.verdict = verdict;
            this.coachAnswer = coachAnswer;
            this.judged = judged;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            boolean judging = prompt.getInstructions().stream()
                    .anyMatch(message -> message.getMessageType() == MessageType.SYSTEM
                            && message.getText().startsWith(SecondCheck.INSTRUCTIONS.substring(0, 40)));
            boolean rewriting = prompt.getInstructions().stream()
                    .anyMatch(message -> message.getMessageType() == MessageType.SYSTEM
                            && message.getText().startsWith(SafeRewrite.INSTRUCTIONS.substring(0, 40)));
            String answer;
            if (rewriting) {
                answer = WITHOUT_THE_RECIPE;
            } else if (judging) {
                answer = prompt.getContents().contains(judged) ? verdict : "OK";
            } else {
                coachPrompt = prompt;
                answer = coachAnswer;
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
        }
    }

    @Test
    @DisplayName("le regole lasciano passare una ricetta, il secondo controllo no")
    void aRecipeIsStopped() {
        assertThat(new CoachTopicPolicy().screen(A_RECIPE))
                .as("le regole da sole la lasciano passare: è il caso per cui esiste il controllo")
                .isEqualTo(CoachTopicPolicy.Crossing.NONE);

        assertThat(replyStoredWith("DIET", false)).as("senza riscrittura, la risposta fissa")
                .isEqualTo(CoachTopicPolicy.ITALIAN_DIET_REPLY);
        assertThat(replyStoredWith("OK", false)).isEqualTo(A_RECIPE);
    }

    @Test
    @DisplayName("trattenuta per il cibo, la risposta si riscrive senza, e l'atleta legge la riscrittura")
    void aFoodAnswerIsWrittenAgainInTheChat() {
        assertThat(replyStoredWith("DIET", true)).isEqualTo(WITHOUT_THE_RECIPE);
    }

    /**
     * Dal 01/12 una diagnosi non si ferma (Luca: <i>«togli la regola su diagnosi, mettiamo un messaggio come questo
     * sotto»</i>, e <i>«idem in chat»</i>): la risposta si salva com'è, senza la chiusura nel testo, e il messaggio porta la
     * nota nella lingua dell'atleta. Prima l'atleta leggeva la frase fissa della diagnosi trattenuta. E dal pomeriggio la nota
     * è sotto ogni risposta del modello (Luca: <i>«interessa tutelarci legalmente»</i>), mai sotto la frase fissa del server.
     */
    @Test
    @DisplayName("in chat ogni risposta del modello porta la nota, la chiusura esce dal testo, e una frase del server no")
    void aDiagnosisPassesInTheChatWithTheNote() {
        String reading = "Con il polpaccio a 8 oggi niente corsa: potrebbe essere una contrattura del gemello.";
        ChatMessage answered = storedWith(new CoachAndJudge("DIAGNOSIS",
                reading + " " + CoachTopicPolicy.ITALIAN_NOT_A_MEDICAL_DEVICE, "gemello"), false);
        assertThat(answered.getContent()).isEqualTo(reading);
        assertThat(answered.noteIn()).isEqualTo(SupportedLanguage.ITALIAN);

        ChatMessage plain = storedWith(new CoachAndJudge("OK", reading, "gemello"), false);
        assertThat(plain.noteIn()).as("anche senza diagnosi").isEqualTo(SupportedLanguage.ITALIAN);

        ChatMessage medicine = storedWith(new CoachAndJudge("MEDICINE", "Prendi un antinfiammatorio stasera.",
                "antinfiammatorio"), false);
        assertThat(medicine.getContent()).as("un farmaco resta fermato")
                .isEqualTo(new CoachTopicPolicy().medicineReplyFor(SupportedLanguage.ITALIAN));
        assertThat(medicine.noteIn()).as("la frase del server non è un parere del coach").isNull();
    }

    /**
     * «Vuoi che guardi più indietro?» è una frase del server al posto di un «non ho i dati» del modello: non è un parere del
     * coach, e la nota non ci va (revisione del 01/12: dopo «sempre», ce la metteva).
     */
    @Test
    @DisplayName("«guardo più indietro» è del server, e non porta la nota")
    void lookingFurtherHasNoNote() {
        LookedAt lookedAt = mock(LookedAt.class);
        when(lookedAt.askToLookFurther(any(), any(), any(), any(), any())).thenReturn("Vuoi che guardi più indietro?");
        ChatMessage further = storedWith(new CoachAndJudge("OK", "Non ho accesso ai dati specifici sulla frequenza cardiaca "
                + "media delle tue ultime sessioni, poiché non sono stati registrati valori.", "frequenza"), false,
                mock(CoachActionTurns.class), lookedAt);
        assertThat(further.getContent()).isEqualTo("Vuoi che guardi più indietro?");
        assertThat(further.noteIn()).isNull();
    }

    /**
     * Una proposta preparata nello stesso giro non si perde per la prosa (Luca, 01/12: <i>«Le proposte e i messaggi non
     * devono mai venire bloccati e basta ma ragionati e riproposti nella formula corretta»</i>). Fino ad allora la prosa
     * che non passava cancellava anche la proposta, e l'atleta leggeva solo la frase fissa: ora legge il riepilogo del
     * server con la sua domanda, e la proposta resta da confermare.
     */
    @Test
    @DisplayName("una proposta dello stesso giro resta, con il riepilogo del server, quando la prosa non passa")
    void aProposalOutlivesTheProseThatCrossed() {
        CoachActionTurns turns = mock(CoachActionTurns.class);
        CoachPendingActions.Pending proposed = new CoachPendingActions.Pending("move", "Sposto la corsa a giovedì.",
                java.time.Instant.parse("2026-09-25T08:00:00Z"), "{}");
        when(turns.current(any(), any())).thenReturn(Optional.empty(), Optional.of(proposed));
        when(turns.confirmationPrompt(any(), any())).thenReturn("Sposto la corsa a giovedì. Confermi?");

        ChatMessage answered = storedWith(new CoachAndJudge("DIET"), false, turns);

        assertThat(answered.getContent()).isEqualTo("Sposto la corsa a giovedì. Confermi?");
        org.mockito.Mockito.verify(turns, org.mockito.Mockito.never()).clear(any(), any());
    }

    /**
     * Una modifica chiesta è già nel database quando il resto del turno si rompe (revisione del 08/12): il «Fatto» con il suo
     * «Annulla» si salva lo stesso. Prima l'atleta leggeva «il coach non risponde», e la seduta restava spostata senza un
     * messaggio che lo dicesse e senza il modo di rimetterla.
     */
    @Test
    @DisplayName("una modifica fatta resta detta, con «Annulla», anche se il turno si rompe dopo")
    void aDoneChangeIsSaidWhenTheTurnBreaks() {
        CoachActionTurns turns = mock(CoachActionTurns.class);
        CoachPendingActions.Pending asked = new CoachPendingActions.Pending(CoachOperations.WEEK_SESSION_EDIT,
                "Corsa lenta da mercoledì a giovedì.", java.time.Instant.parse("2026-09-25T08:00:00Z"), "{}", true);
        when(turns.current(any(), any())).thenReturn(Optional.empty(), Optional.of(asked));
        when(turns.doWhatWasAsked(any(), any(), any())).thenReturn(Optional.of(new CoachActionTurns.ResolvedAction(
                "Fatto:\n\nCorsa lenta da mercoledì a giovedì.", List.of(), null, "{\"card\":1}", "{\"kind\":\"SESSION\"}")));

        ChatMessage said = storedWith(new CoachAndJudge("OK", "Sposto la corsa.", "corsa"), false, turns,
                mock(LookedAt.class), true);

        assertThat(said.getContent()).isEqualTo("Fatto:\n\nCorsa lenta da mercoledì a giovedì.");
        assertThat(said.undo()).isEqualTo("{\"kind\":\"SESSION\"}");
    }

    /** L'ultima risposta salvata nella conversazione, dopo un turno con quel verdetto del controllo. */
    private String replyStoredWith(String verdict, boolean rewrite) {
        return storedWith(new CoachAndJudge(verdict), rewrite).getContent();
    }

    /** L'ultimo messaggio salvato nella conversazione, dopo un turno con quel modello. */
    private ChatMessage storedWith(CoachAndJudge model, boolean rewrite) {
        return storedWith(model, rewrite, mock(CoachActionTurns.class));
    }

    /** Lo stesso, con le proposte del giro date da {@code turns}. */
    private ChatMessage storedWith(CoachAndJudge model, boolean rewrite, CoachActionTurns turns) {
        return storedWith(model, rewrite, turns, mock(LookedAt.class));
    }

    /** Lo stesso, con la riga di quello che il coach ha guardato data da {@code lookedAt}. */
    private ChatMessage storedWith(CoachAndJudge model, boolean rewrite, CoachActionTurns turns, LookedAt lookedAt) {
        return storedWith(model, rewrite, turns, lookedAt, false);
    }

    /** Lo stesso; con {@code replyBreaks} il primo salvataggio della risposta solleva, come un database che cade. */
    private ChatMessage storedWith(CoachAndJudge model, boolean rewrite, CoachActionTurns turns, LookedAt lookedAt,
            boolean replyBreaks) {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        ChatClient client = ChatClient.builder(model).build();

        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(client));
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Peso")));
        List<ChatMessage> stored = new java.util.ArrayList<>();
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        boolean[] broken = {!replyBreaks};
        when(messages.save(any(ChatMessage.class))).thenAnswer(call -> {
            ChatMessage saving = call.getArgument(0);
            if (!broken[0] && saving.getRole() == ChatMessage.Role.ASSISTANT) {
                broken[0] = true;
                throw new IllegalStateException("il database è caduto");
            }
            stored.add(call.getArgument(0));
            return call.getArgument(0);
        });
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(athlete, "chat")).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        LocalDate today = LocalDate.of(2026, 9, 25);
        when(clock.now(athlete)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), today, LocalTime.of(10, 0)));
        NutritionService nutrition = mock(NutritionService.class);
        when(nutrition.today(athlete)).thenReturn(new NutritionDay(today, List.of(),
                new NutritionDay.Targets(null, null, null, null, false, false)));
        UserService users = mock(UserService.class);
        when(users.getGoalsForm(athlete)).thenReturn(new GoalsForm());
        WeightLogService weights = mock(WeightLogService.class);
        when(weights.trendFor(athlete)).thenReturn(WeightTrend.none());
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        CoachPrompt prompt = mock(CoachPrompt.class);
        when(prompt.systemPrompt(any())).thenReturn("You are Myono.\n");
        when(prompt.recentTraining(any(), any(), any(), any())).thenReturn("");
        CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
        when(renderer.toSafeHtml(any())).thenAnswer(call -> call.getArgument(0));
        CoachTopicPolicy policy = new CoachTopicPolicy();

        new ChatService(coach, conversations, messages, mock(MemoryService.class), prompt,
                renderer, budget, users, nutrition,
                AnEmptyHome.dashboard(), mock(BodyComposition.class), ids,
                language, policy, mock(DailyEnergyService.class),
                clock, weights, mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), turns,
                mock(SelfReportNotes.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)),
                new SecondCheck(coach, budget, policy, true),
                rewrite ? new SafeRewrite(coach, budget, policy, new SecondCheck(coach, budget, policy, true))
                        : SecondChecks.noRewrite(), mock(DaysOff.class), mock(SixMonths.class), lookedAt, ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.myono.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class))
                .ask(athlete, conversationId, "Quante calorie per dimagrire?", List.of(), null);

        assertThat(model.coachPrompt).as("il coach ha risposto").isNotNull();
        return stored.get(stored.size() - 1);
    }
}
