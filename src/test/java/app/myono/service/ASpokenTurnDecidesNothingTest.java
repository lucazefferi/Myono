package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import org.springframework.ai.model.tool.ToolCallingManager;

import app.myono.dto.AthleteNow;
import app.myono.dto.ChatReply;
import app.myono.dto.CoachTones;
import app.myono.dto.GoalsForm;
import app.myono.dto.NutritionDay;
import app.myono.dto.WeightTrend;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.SupportedLanguage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.repository.LabRepository;
import app.myono.repository.PainReportRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Un turno detto a voce non decide niente, diventa un'osservazione come uno scritto, e ha la risposta di chi
 * ascolta</b> (25/11, la chat vocale in prova: {@link VoiceChat}).
 *
 * <p><b>Il rischio da cui nasce.</b> In chat un «sì» scritto applica la proposta aperta, un numero da 0 a 10 scrive un
 * dolore, «passato» lo chiude ({@link CoachActionTurns#resolve}), prima del modello e senza un bottone. In una chat
 * vocale il microfono si riapre da solo subito dopo «Confermi?»: la voce del coach tornata indietro, qualcuno nella
 * stanza o una parola capita male cambierebbero la settimana dell'atleta. La revisione di sicurezza del 25/11 l'ha
 * trovato sulla bozza, che diceva «a voce non si conferma» senza che il codice lo facesse.
 *
 * <p>Un turno vero fino al modello finto, come {@link TheChatPromptStartsTheSameForEveryoneTest}: il prompt e le opzioni
 * si guardano come arrivano, non come sono scritti.
 */
class ASpokenTurnDecidesNothingTest {

    final UUID athlete = UUID.randomUUID();
    final UUID conversationId = UUID.randomUUID();
    final CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
    private final SecureCoachPrompt realPrompt = new SecureCoachPrompt();
    private final CoachActionTurns actionTurns = mock(CoachActionTurns.class);
    private final SelfReportNotes selfReports = mock(SelfReportNotes.class);
    final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    final TheRecentTrainingIsTheAthletesDataTest.Captured model =
            new TheRecentTrainingIsTheAthletesDataTest.Captured();

    @Test
    @DisplayName("con una proposta aperta una risposta detta a voce non la applica e non la chiude: una frase, niente scritto, niente modello")
    void aSpokenAnswerOverAProposalStopsThere() {
        when(actionTurns.current(athlete, conversationId)).thenReturn(Optional.of(mock(CoachPendingActions.Pending.class)));

        for (String heard : List.of("sì", "7", "passato", "toglile")) {
            ChatReply reply = service().ask(athlete, conversationId, heard, List.of(), null, true, null, true);

            assertThat(reply.messageKey()).as(heard).isEqualTo(ChatService.SPOKEN_OVER_A_PROPOSAL);
            assertThat(reply.questionKept()).as("niente scritto nel filo").isFalse();
        }
        verify(actionTurns, never()).resolve(any(), any(), anyString());
        verify(actionTurns, never()).letGoOfTheIgnored(any(), any());
        verify(messages, never()).save(any(ChatMessage.class));
        assertThat(model.seen).as("il modello non è stato chiamato").isNull();
    }

    /**
     * Fino al 21/12 ogni turno a voce con una proposta aperta si fermava, e una proposta ignorata il giorno prima bloccava la
     * chat vocale. Luca: <i>«Non devono bloccare azioni successive. non ho la minima idea di quando sia quella proposta»</i>.
     */
    @Test
    @DisplayName("con una proposta aperta una frase detta a voce che non le risponde la lascia, come scritta, e ha la sua risposta")
    void aSpokenSentenceOverAProposalLetsItGo() {
        when(actionTurns.current(athlete, conversationId)).thenReturn(Optional.of(mock(CoachPendingActions.Pending.class)));

        ChatReply reply = service().ask(athlete, conversationId, "domani riesco ad allenarmi solo la sera", List.of(), null,
                true, null, true);

        assertThat(reply.isAnswered()).isTrue();
        assertThat(model.seen).as("il turno arriva al modello").isNotNull();
        verify(actionTurns).letGoOfTheIgnored(athlete, conversationId);
        verify(actionTurns, never()).resolve(any(), any(), anyString());
    }

    @Test
    @DisplayName("senza una proposta aperta un «sì» detto a voce è una domanda qualunque: va al modello, e nessuno lo legge come decisione")
    void aSpokenYesWithNothingOpenIsAQuestion() {
        ChatReply reply = service().ask(athlete, conversationId, "sì grazie", List.of(), null, true, null, true);

        assertThat(reply.isAnswered()).isTrue();
        assertThat(model.seen).as("il turno arriva al modello").isNotNull();
        verify(actionTurns, never()).resolve(any(), any(), anyString());
    }

    @Test
    @DisplayName("la stessa parola scritta resta una decisione: la regola è del turno a voce, non della chat")
    void theSameWordTypedIsStillADecision() {
        service().ask(athlete, conversationId, "sì", List.of(), null, true, null, false);

        verify(actionTurns).resolve(athlete, conversationId, "sì");
        verify(actionTurns).letGoOfTheIgnored(athlete, conversationId);
    }

    /**
     * Per qualche ora, il 25/11, le parole dette non si leggevano per le note: il microfono poteva riprendere la voce del
     * coach. Luca: <i>«significa che se parlo non ricavo note di osservazione? [...] sì riaccendi le osservazioni»</i>. Quello
     * che tiene fuori la voce del coach sta nella pagina (il microfono chiuso mentre parla, l'eco scartata), e chi dice una
     * cosa al coach si aspetta che la ricordi come se l'avesse scritta.
     */
    @Test
    @DisplayName("le parole dette a voce si leggono per le osservazioni, come quelle scritte")
    void whatIsSaidAloudIsRememberedLikeWhatIsWritten() {
        service().ask(athlete, conversationId, "Da due settimane mi fa male il ginocchio destro.", List.of(), null, true,
                null, true);

        verify(selfReports).readAndRemember(eq(athlete), eq("Da due settimane mi fa male il ginocchio destro."), eq("chat"));
    }

    @Test
    @DisplayName("ma non da una risposta detta sopra una proposta aperta: lì il turno a voce si ferma prima, e niente si legge")
    void nothingIsRememberedFromATurnThatStopped() {
        when(actionTurns.current(athlete, conversationId)).thenReturn(Optional.of(mock(CoachPendingActions.Pending.class)));

        service().ask(athlete, conversationId, "passato", List.of(), null, true, null, true);

        verify(selfReports, never()).readAndRemember(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("la risposta a voce: le stesse regole all'inizio, poi come si parla a chi ascolta, e un tetto più corto che ragiona ancora")
    void theSpokenAnswerIsWrittenToBeHeard() {
        service().ask(athlete, conversationId, "Come arrivo alla gara di domenica?", List.of(), null, true, null, true);
        String spoken = systemSeen();
        Integer spokenCap = model.seen.getOptions().getMaxTokens();

        assertThat(spoken).as("le regole fisse per prime, com'erano").startsWith(realPrompt.rules());
        assertThat(spoken).contains(CoachPrompt.SPOKEN);
        assertThat(spoken.indexOf(CoachPrompt.SPOKEN)).as("dopo le regole, il tono e la lingua")
                .isGreaterThan(spoken.indexOf("REGISTER"));
        assertThat(spokenCap).isEqualTo(ChatService.MAX_SPOKEN_REPLY_TOKENS);
        assertThat(ChatService.MAX_SPOKEN_REPLY_TOKENS).as("sopra la soglia da cui una chiamata ragiona: quanto ragiona lo "
                + "dice app.ai.reasoning.voice, non un tetto sceso sotto 400").isGreaterThanOrEqualTo(400)
                .isLessThan(ChatService.MAX_REPLY_TOKENS);

        service().ask(athlete, conversationId, "Come arrivo alla gara di domenica?", List.of(), null, true, null, false);
        assertThat(systemSeen()).as("una domanda scritta non riceve il blocco della voce").doesNotContain(CoachPrompt.SPOKEN);
        assertThat(model.seen.getOptions().getMaxTokens()).isEqualTo(ChatService.MAX_REPLY_TOKENS);
    }

    @Test
    @DisplayName("il blocco della voce non contraddice la chat: dice cosa sostituisce, e che una proposta si conferma con i bottoni")
    void theSpokenBlockSaysWhatItReplaces() {
        assertThat(CoachPrompt.SPOKEN).contains("replaces the shape and the length asked above")
                .contains("Everything else stands").contains("never by voice");
    }

    private String systemSeen() {
        return model.seen.getInstructions().stream()
                .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                .findFirst().orElseThrow().getText();
    }

    /** La chat vera fino al modello, con il fornitore finto che tiene la richiesta; la usa anche {@link AMealSaidInChatIsOfferedTest}. */
    ChatService service() {
        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(ChatClient.builder(model).build()));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Gara")));
        when(messages.save(any(ChatMessage.class))).thenAnswer(call -> call.getArgument(0));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(athlete, AiBudgetGuard.CHAT_FEATURE))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        LocalDate today = LocalDate.of(2026, 11, 25);
        when(clock.now(athlete)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), today, LocalTime.of(10, 0)));
        NutritionService nutrition = mock(NutritionService.class);
        when(nutrition.today(athlete)).thenReturn(new NutritionDay(today, List.of(),
                new NutritionDay.Targets(null, null, null, null, false, false)));
        UserService users = mock(UserService.class);
        when(users.getGoalsForm(athlete)).thenReturn(new GoalsForm());
        when(users.getCoachTones(athlete)).thenReturn(CoachTones.balanced());
        WeightLogService weights = mock(WeightLogService.class);
        when(weights.trendFor(athlete)).thenReturn(WeightTrend.none());
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(language.answerInstructionFor(SupportedLanguage.ITALIAN)).thenReturn("\nLANGUAGE: Italian\n");
        when(language.registerFor(SupportedLanguage.ITALIAN)).thenReturn("\nREGISTER\n");
        CoachPrompt prompt = mock(CoachPrompt.class);
        when(prompt.systemPrompt(any())).thenAnswer(call -> realPrompt.systemPrompt(call.getArgument(0)));
        when(prompt.recentTraining(any(), any(), any(), any())).thenReturn("");

        return new ChatService(coach, conversations, messages, mock(MemoryService.class), prompt,
                renderer, budget, users, nutrition,
                AnEmptyHome.dashboard(), mock(BodyComposition.class), ids,
                language, new CoachTopicPolicy(), mock(DailyEnergyService.class),
                clock, weights, mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), actionTurns,
                selfReports, mock(AthleteEventService.class), mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(PainReportRepository.class)),
                SecondChecks.off(), SecondChecks.noRewrite(), mock(DaysOff.class), mock(SixMonths.class),
                mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(mock(LabRepository.class)),
                mock(ScheduledSessions.class));
    }
}
