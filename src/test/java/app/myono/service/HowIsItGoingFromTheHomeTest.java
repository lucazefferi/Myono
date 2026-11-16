package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.ChatReply;
import app.myono.model.BodyArea;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.util.IdGenerator;

/**
 * «Come va?» dalla home (lotto 3, 06/10; dal 15/10 un dolore alla volta): ogni numero si segna sulla home, senza righe in
 * chat, e alla fine del giro due righe nella conversazione - tutti i numeri e il quadro del server - senza nessuna
 * chiamata al modello. Un dolore che non è più aperto non scrive niente. «Aggiungi un dolore» dalla pagina passa ancora
 * dalla chat, una riga per tocco.
 */
class HowIsItGoingFromTheHomeTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversationId = UUID.randomUUID();
    private final ChatConversation conversation = new ChatConversation(conversationId, athlete, null);

    private final CoachClient coach = mock(CoachClient.class);
    private final ChatRepository conversations = mock(ChatRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final CoachPendingActions pending = mock(CoachPendingActions.class);
    private final CoachOperations operations = mock(CoachOperations.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final CoachActionTurns turns = new CoachActionTurns(pending, operations, language,
            AStaleYesNeverReachesTheModelTest.bundle(), org.mockito.Mockito.mock(ProposalCards.class));
    private final ChatService service = service();

    private ChatService service() {
        when(language.of(athlete)).thenReturn(app.myono.model.SupportedLanguage.ITALIAN);
        when(conversations.findMostRecent(athlete)).thenReturn(Optional.of(conversation));
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> invocation.getArgument(0));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(invocation -> UUID.randomUUID());
        return new ChatService(coach, conversations, messages, mock(MemoryService.class), mock(CoachPrompt.class),
                mock(CoachReplyRenderer.class), mock(AiBudgetGuard.class), mock(UserService.class),
                mock(NutritionService.class), AnEmptyHome.dashboard(), mock(BodyComposition.class), ids, language,
                mock(CoachTopicPolicy.class), mock(DailyEnergyService.class), mock(AthleteClock.class),
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), turns, mock(SelfReportNotes.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class),
                        mock(app.myono.repository.PainReportRepository.class)),
                SecondChecks.off(), SecondChecks.noRewrite(), mock(DaysOff.class), mock(SixMonths.class),
                mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.myono.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class));
    }

    @Test
    @DisplayName("il giro dei dolori: ogni numero si segna senza righe, e alla fine una riga con tutti e il quadro")
    void theRoundIsWrittenIntoTheChatOnce() {
        when(operations.recordPainNumber(athlete, BodyArea.CALF, BodyArea.Side.RIGHT, 1))
                .thenReturn(java.util.Optional.of(new CoachOperations.PainNumber("CALF", "RIGHT", 1)));
        assertThat(service.recordPainNumber(athlete, BodyArea.CALF, BodyArea.Side.RIGHT, 1)).isPresent();
        verify(messages, never()).save(any());

        List<CoachOperations.PainNumber> round = List.of(new CoachOperations.PainNumber("CALF", "RIGHT", 1),
                new CoachOperations.PainNumber("KNEE", "RIGHT", 2));
        when(operations.painRound(athlete, conversationId, round)).thenReturn(new CoachOperations.HomeTurn(
                "Polpaccio, lato destro: 1 su 10.\nGinocchio, lato destro: 2 su 10.", "Il quadro dei dolori di oggi:"));
        ChatReply reply = service.painRound(athlete, round);

        assertThat(reply.isAnswered()).isTrue();
        ArgumentCaptor<ChatMessage> written = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, org.mockito.Mockito.times(2)).save(written.capture());
        assertThat(written.getAllValues()).extracting(ChatMessage::getContent).containsExactly(
                "Polpaccio, lato destro: 1 su 10.\nGinocchio, lato destro: 2 su 10.", "Il quadro dei dolori di oggi:");
        verifyNoInteractions(coach);
    }

    /**
     * <b>Il coach ha detto altro dopo l'ultima domanda della chat, e il tocco della home vale lo stesso</b> (14/10). La
     * domanda di «Come va?» la mette in attesa la home stessa, nella richiesta del tocco, e nella conversazione non c'è:
     * l'ultima frase del coach è sempre un'altra - la risposta sul ginocchio appena data, prima del polpaccio. Il
     * controllo del 13/10 (un bottone rimasto su una pagina vecchia ripete la proposta) la prendeva per un bottone
     * vecchio: «È passato» del polpaccio rispondeva «È ancora aperta questa proposta», non chiudeva niente, e la carta
     * in cima alla home restava lì.
     */
    @Test
    @DisplayName("il tocco della home porta la sua domanda: anche dopo un'altra risposta del coach, il numero si segna")
    void theHomeTapIsAnsweredEvenAfterAnotherReply() {
        when(operations.askNew(athlete, conversationId, BodyArea.CALF, BodyArea.Side.RIGHT))
                .thenReturn(Optional.of(new CoachOperations.AskedAgain("Polpaccio, lato destro", null)));
        CoachPendingActions.Pending asked = new CoachPendingActions.Pending("PAIN_RATE", "quanto?", Instant.now());
        when(pending.current(eq(athlete), eq(conversationId), any())).thenReturn(Optional.of(asked));
        when(pending.spokenSince(athlete, conversationId, asked)).thenReturn(true);
        when(operations.ratePain(athlete, conversationId, 3))
                .thenReturn(Map.of("status", "rated", "reply", "Segnato: polpaccio, lato destro, 3/10."));

        // Dal 15/10 la home non passa più dalla chat: la stessa strada è «Aggiungi un dolore» della pagina dei dolori.
        ChatReply reply = service.newPainFromPage(athlete, BodyArea.CALF, BodyArea.Side.RIGHT, 3);

        assertThat(reply.isAnswered()).isTrue();
        verify(operations).ratePain(athlete, conversationId, 3);
    }

    @Test
    @DisplayName("un dolore nuovo dalla pagina: «Ginocchio, lato destro: 6 su 10.» e la risposta del server, in chat")
    void aNewPainIsWrittenIntoTheChat() {
        when(operations.askNew(athlete, conversationId, BodyArea.KNEE, BodyArea.Side.RIGHT))
                .thenReturn(Optional.of(new CoachOperations.AskedAgain("Ginocchio, lato destro", null)));
        when(pending.current(eq(athlete), eq(conversationId), any()))
                .thenReturn(Optional.of(new CoachPendingActions.Pending("PAIN_RATE", "quanto?", Instant.now())));
        when(operations.ratePain(athlete, conversationId, 6))
                .thenReturn(Map.of("status", "rated", "reply", "Dolore 6/10, ginocchio, lato destro."));

        ChatReply reply = service.newPainFromPage(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT, 6);

        assertThat(reply.isAnswered()).isTrue();
        ArgumentCaptor<ChatMessage> written = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, org.mockito.Mockito.atLeast(2)).save(written.capture());
        assertThat(written.getAllValues()).extracting(ChatMessage::getContent)
                .contains("Ginocchio, lato destro: 6 su 10.", "Dolore 6/10, ginocchio, lato destro.");
        verifyNoInteractions(coach);
    }

    @Test
    @DisplayName("il check-up: la risposta del server, e quante sedute ha la proposta che aspetta in chat")
    void theCheckUpLearnsHowManySessions() {
        when(operations.askNew(athlete, conversationId, BodyArea.KNEE, BodyArea.Side.RIGHT))
                .thenReturn(Optional.of(new CoachOperations.AskedAgain("Ginocchio, lato destro", null)));
        CoachPendingActions.Pending asked = new CoachPendingActions.Pending("PAIN_RATE", "quanto?", Instant.now());
        CoachPendingActions.Pending proposal = new CoachPendingActions.Pending("WEEK_REARRANGE", "Dolore 6/10",
                Instant.now(), "{}");
        when(pending.current(eq(athlete), eq(conversationId), any())).thenReturn(Optional.of(asked),
                Optional.of(proposal));
        when(operations.ratePain(athlete, conversationId, 6))
                .thenReturn(Map.of("status", "rated", "reply", "Dolore 6/10, ginocchio, lato destro."));
        ChatMessage said = new ChatMessage(UUID.randomUUID(), conversationId, athlete, ChatMessage.Role.ASSISTANT,
                "Dolore 6/10, ginocchio.");
        when(messages.findByConversationIdAndUserIdOrderByCreatedAtDesc(eq(conversationId), eq(athlete), any()))
                .thenReturn(List.of(said));
        when(operations.sessionsProposedFor(proposal, BodyArea.KNEE, BodyArea.Side.RIGHT)).thenReturn(2);

        assertThat(service.newPainFromCheckUp(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT, 6))
                .contains(new ChatService.PainAnswer("Dolore 6/10, ginocchio.", true, 2));
    }

    @Test
    @DisplayName("un'altra proposta aperta: il numero non si segna, e la risposta la ripete")
    void anOpenProposalStopsTheNumber() {
        when(operations.askNew(athlete, conversationId, BodyArea.KNEE, BodyArea.Side.RIGHT))
                .thenReturn(Optional.of(new CoachOperations.AskedAgain("Ginocchio, lato destro",
                        "Prima c'è da chiudere la proposta ancora aperta:\n\nSpalla, lato sinistro: quanto fa male?")));

        ChatReply reply = service.newPainFromPage(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT, 6);

        assertThat(reply.isAnswered()).isTrue();
        ArgumentCaptor<ChatMessage> written = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, org.mockito.Mockito.atLeast(2)).save(written.capture());
        assertThat(written.getAllValues()).extracting(ChatMessage::getContent).contains("Ginocchio, lato destro: 6 su 10.",
                "Prima c'è da chiudere la proposta ancora aperta:\n\nSpalla, lato sinistro: quanto fa male?");
        verify(operations, never()).ratePain(any(), any(), org.mockito.ArgumentMatchers.anyInt());
        verifyNoInteractions(coach);
    }

    @Test
    @DisplayName("un dolore già passato, o non suo: niente in chat")
    void aClosedPainWritesNothing() {
        when(operations.recordPainNumber(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(java.util.Optional.empty());

        assertThat(service.recordPainNumber(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT, 6)).isEmpty();
        assertThat(service.painRound(athlete, List.of()).isAnswered()).as("un giro senza numeri").isFalse();

        verify(messages, never()).save(any());
        verify(operations, never()).ratePain(any(), any(), org.mockito.ArgumentMatchers.anyInt());
        verifyNoInteractions(coach);
    }

    @Test
    @DisplayName("«Segnalo fra gli infortuni»: la richiesta dell'atleta e il riepilogo con «Confermi?», in chat")
    void theInjuryIsProposedInTheChat() {
        when(operations.proposeInjuryFromPain(athlete, conversationId, BodyArea.KNEE, BodyArea.Side.RIGHT))
                .thenReturn(Optional.of("Riepilogo:\n\nAggiungere «Ginocchio, lato destro» ai tuoi infortuni.\n\nConfermi?"));

        ChatReply reply = service.injuryFromHome(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT);

        assertThat(reply.isAnswered()).isTrue();
        ArgumentCaptor<ChatMessage> written = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, org.mockito.Mockito.atLeast(2)).save(written.capture());
        assertThat(written.getAllValues()).extracting(ChatMessage::getContent)
                .contains("Segnalo fra gli infortuni: ginocchio, lato destro.");
        verifyNoInteractions(coach);

        when(operations.proposeInjuryFromPain(any(), any(), any(), any())).thenReturn(Optional.empty());
        assertThat(service.injuryFromHome(athlete, BodyArea.WRIST, BodyArea.Side.LEFT).isAnswered()).isFalse();
    }

    @Test
    @DisplayName("«Proponimelo in chat» sotto i DOMS: le due righe del server in chat; niente da proporre, niente")
    void theDomsAreProposedInTheChat() {
        when(operations.proposeDoms(athlete, conversationId)).thenReturn(Optional.of(new CoachOperations.HomeTurn(
                "DOMS (gambe): proponimi le sedute più leggere.", "Riepilogo:\n\nNel check-up...\n\nConfermi?")));

        assertThat(service.domsFromHome(athlete).isAnswered()).isTrue();
        ArgumentCaptor<ChatMessage> written = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, org.mockito.Mockito.atLeast(2)).save(written.capture());
        assertThat(written.getAllValues()).extracting(ChatMessage::getContent)
                .contains("DOMS (gambe): proponimi le sedute più leggere.");
        verifyNoInteractions(coach);

        when(operations.proposeDoms(any(), any())).thenReturn(Optional.empty());
        assertThat(service.domsFromHome(athlete).isAnswered()).isFalse();
    }
}
