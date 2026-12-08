package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.support.ResourceBundleMessageSource;

import app.myono.dto.ChatReply;
import app.myono.exception.NotFoundException;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.SupportedLanguage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.util.IdGenerator;

/**
 * «Sì» e «No» dei bottoni non arrivano mai al modello (taglio 7, D5, 26/09).
 *
 * <p><b>Prima.</b> I bottoni mandavano {@code message=Sì}. Con una proposta viva {@link CoachActionTurns}
 * la risolveva; senza - la pagina rimasta aperta dopo che la proposta era scaduta, la proposta confermata
 * in un'altra scheda, senza script un doppio tocco - «Sì» proseguiva come una domanda qualunque: il
 * confine, il budget, <b>il modello</b>. Col dito, sul banco con il fornitore finto: una proposta confermata
 * nella seconda scheda, poi «Sì» nella prima, e il fornitore riceveva la domanda e il secondo controllo -
 * due richieste pagate per una parola.
 *
 * <p><b>Ora.</b> I bottoni mandano {@code decision=yes|no} (un bottone porta un nome solo: critica della
 * pagina, E3), e {@link ChatService#decide} non chiama mai il modello: con la proposta viva la applica o
 * la annulla, con la parola del pacchetto nella lingua dell'atleta - la stessa che
 * {@code CoachOperations.pendingDecision} riconosce, perché è lui che la ricontrolla sotto il lucchetto
 * (critica del server, E1) - e scrive il turno; senza, risponde una frase fissa e non scrive niente.
 */
class AStaleYesNeverReachesTheModelTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversationId = UUID.randomUUID();
    private final ChatConversation conversation = new ChatConversation(conversationId, athlete, "Segna la gara");

    private final CoachClient coach = mock(CoachClient.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final ChatRepository conversations = mock(ChatRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final CoachPendingActions pending = mock(CoachPendingActions.class);
    private final CoachOperations operations = mock(CoachOperations.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final CoachTopicPolicy topicPolicy = mock(CoachTopicPolicy.class);
    private final SelfReportNotes selfReports = mock(SelfReportNotes.class);
    private final CoachActionTurns turns = new CoachActionTurns(pending, operations, language, bundle(), org.mockito.Mockito.mock(ProposalCards.class));
    private final ChatService service = service();

    @Test
    @DisplayName("«Sì» su una proposta che non c'è più: una frase fissa, nessuna chiamata, nessuna riga")
    void aStaleYesIsAnsweredByTheServer() {
        when(pending.current(any(), any(), any())).thenReturn(Optional.empty());

        ChatReply reply = service.decide(athlete, conversationId, "yes");

        assertThat(reply.messageKey()).isEqualTo("chat.action.expired");
        assertThat(reply.conversationId()).isEqualTo(conversationId);
        verifyNoInteractions(coach, budget, topicPolicy, selfReports);
        verify(messages, never()).save(any());
        verify(operations, never()).confirmPendingChange(any());
    }

    @Test
    @DisplayName("«No» su una proposta che non c'è più dice che era già chiusa, non «chiedimela di nuovo»")
    void aStaleNoSaysItWasAlreadyClosed() {
        when(pending.current(any(), any(), any())).thenReturn(Optional.empty());

        ChatReply reply = service.decide(athlete, conversationId, "no");

        assertThat(reply.messageKey()).isEqualTo("chat.action.alreadyClosed");
        verifyNoInteractions(coach, budget, topicPolicy, selfReports);
        verify(messages, never()).save(any());
        verify(operations, never()).cancelPendingChange(any());
    }

    /**
     * La corsa del «Sì» doppio senza script (verifica del server, D1, 27/09): la seconda richiesta ha letto
     * la proposta viva senza lucchetto, poi sotto il lucchetto l'ha trovata già applicata dalla prima. Prima
     * il filo guadagnava per sempre «Sì» e «Non ho potuto applicare la proposta. Chiedimi di prepararla di
     * nuovo.» - falso, e un invito a pagare la stessa proposta un'altra volta.
     */
    @Test
    @DisplayName("«Sì» che perde la corsa col primo: nessuna riga nel filo, la frase fissa, nessun invito a richiederla")
    void aYesThatLosesTheRaceWritesNothing() {
        when(pending.current(any(), any(), any()))
                .thenReturn(Optional.of(new CoachPendingActions.Pending("EVENT_CREATE", "Segnare la mezza.", Instant.now())));
        when(operations.confirmPendingChange(any()))
                .thenReturn(Map.of("status", "not_applied", "reason", "no_live_proposal"));

        ChatReply reply = service.decide(athlete, conversationId, "yes");

        assertThat(reply.isAnswered()).as("una proposta già chiusa non è una risposta nel filo").isFalse();
        assertThat(reply.messageKey()).isEqualTo("chat.action.expired");
        assertThat(reply.conversationId()).isEqualTo(conversationId);
        verify(messages, never()).save(any());
        verifyNoInteractions(coach, budget, topicPolicy, selfReports);
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            assertThat(bundle().getMessage("chat.action.expired", null, locale))
                    .as("la frase di una proposta chiusa non invita a chiederla di nuovo (%s)", locale)
                    .doesNotContainIgnoringCase("chiedi").doesNotContainIgnoringCase("ask me");
        }
    }

    @Test
    @DisplayName("«No» che perde la corsa col primo: nessuna riga, la frase del «No»")
    void aNoThatLosesTheRaceWritesNothing() {
        when(pending.current(any(), any(), any()))
                .thenReturn(Optional.of(new CoachPendingActions.Pending("EVENT_CREATE", "Segnare la mezza.", Instant.now())));
        when(operations.cancelPendingChange(any())).thenReturn(Map.of("status", "nothing_to_cancel"));

        ChatReply reply = service.decide(athlete, conversationId, "no");

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo("chat.action.alreadyClosed");
        verify(messages, never()).save(any());
        verifyNoInteractions(coach, budget, topicPolicy, selfReports);
    }

    /**
     * La scadenza la guarda {@link CoachActionTurns#decide}, con l'istante di adesso: nelle altre prove
     * {@code pending.current} è finto e nessuna vedeva con quale istante lo si chiede (verifica delle prove,
     * V24: all'istante zero una proposta di ieri era viva, e il «Sì» arrivava alla conferma).
     */
    @Test
    @DisplayName("una proposta scaduta da un'ora non arriva alla conferma: la scadenza la guarda decide, adesso")
    void anExpiredProposalIsSeenAsExpired() {
        ChatConversation old = new ChatConversation(conversationId, athlete, "Segna la gara");
        old.proposeAction("EVENT_CREATE", "{}", "Segnare la mezza.",
                Instant.now().minus(CoachPendingActions.LIFETIME).minusSeconds(3600));
        ChatRepository rows = mock(ChatRepository.class);
        when(rows.findByIdAndUserId(conversationId, athlete)).thenReturn(Optional.of(old));
        CoachActionTurns real = new CoachActionTurns(new CoachPendingActions(rows, org.mockito.Mockito.mock(app.myono.repository.ChatMessageRepository.class)), operations, language, bundle(), org.mockito.Mockito.mock(ProposalCards.class));

        assertThat(real.decide(athlete, conversationId, "yes")).isEmpty();
        verify(operations, never()).confirmPendingChange(any());
    }

    @Test
    @DisplayName("«Confermo» su una proposta viva la applica una volta, con la parola che il pacchetto dice all'atleta")
    void aLiveYesIsAppliedWithTheBundleWord() {
        when(pending.current(any(), any(), any()))
                .thenReturn(Optional.of(new CoachPendingActions.Pending("EVENT_CREATE", "Segnare la mezza.", Instant.now())));
        when(operations.confirmPendingChange(any()))
                .thenReturn(Map.of("status", "applied", "action", "event_created"));

        ChatReply reply = service.decide(athlete, conversationId, "yes");

        assertThat(reply.isAnswered()).isTrue();
        ArgumentCaptor<ToolContext> context = ArgumentCaptor.forClass(ToolContext.class);
        verify(operations, times(1)).confirmPendingChange(context.capture());
        assertThat(context.getValue().getContext())
                .containsEntry(CoachTools.USER_MESSAGE_KEY, "Confermo")
                .containsEntry(CoachTools.USER_ID_KEY, athlete)
                .containsEntry(CoachOperations.CONVERSATION_ID_KEY, conversationId);
        ArgumentCaptor<ChatMessage> stored = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, org.mockito.Mockito.atLeast(2)).save(stored.capture());
        assertThat(stored.getAllValues()).extracting(ChatMessage::getContent)
                .contains("Confermo", "Fatto: la data è segnata. Se c'è qualcosa da correggere, aprila qui sotto.");
        verifyNoInteractions(coach, budget, topicPolicy, selfReports);
    }

    @Test
    @DisplayName("la parola dei bottoni, in italiano e in inglese, è quella che la conferma riconosce")
    void theBundleWordsAreTheOnesTheConfirmationReads() {
        CoachOperations real = mock(CoachOperations.class, CALLS_REAL_METHODS);
        for (Locale locale : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            String yes = bundle().getMessage("chat.action.confirmYes", null, locale);
            String no = bundle().getMessage("chat.action.confirmNo", null, locale);
            assertThat(real.pendingDecision(yes)).as("%s: %s", locale, yes)
                    .isEqualTo(CoachOperations.PendingDecision.CONFIRM);
            assertThat(real.pendingDecision(no)).as("%s: %s", locale, no)
                    .isEqualTo(CoachOperations.PendingDecision.CANCEL);
        }
    }

    @Test
    @DisplayName("una conversazione di un'altra atleta non si decide: la stessa risposta di una che non esiste")
    void anotherAthletesConversationIsNotFound() {
        UUID stranger = UUID.randomUUID();
        when(conversations.findByIdAndUserId(stranger, athlete)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.decide(athlete, stranger, "yes")).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(coach, budget);
        verify(operations, never()).confirmPendingChange(any());
    }

    static ResourceBundleMessageSource bundle() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        return messages;
    }

    private ChatService service() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(Optional.of(conversation));
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> invocation.getArgument(0));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(invocation -> UUID.randomUUID());
        return new ChatService(coach, conversations, messages, mock(MemoryService.class), mock(CoachPrompt.class),
                mock(CoachReplyRenderer.class), budget, mock(UserService.class), mock(NutritionService.class),
                AnEmptyHome.dashboard(), mock(BodyComposition.class), ids, language, topicPolicy,
                mock(DailyEnergyService.class), mock(AthleteClock.class), mock(WeightLogService.class),
                mock(HealthSleepService.class), mock(HealthStepsService.class), mock(DailyCheckInService.class),
                turns, selfReports, mock(AthleteEventService.class), mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), SecondChecks.off(), SecondChecks.noRewrite(), mock(DaysOff.class), mock(SixMonths.class), mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.myono.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class));
    }
}
