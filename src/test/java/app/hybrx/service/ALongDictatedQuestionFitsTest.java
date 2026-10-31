package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ChatReply;
import app.hybrx.dto.TextLimits;
import app.hybrx.model.ChatConversation;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Una domanda dettata lunga arriva al coach.</b>
 *
 * <p>23/10, con la cattura di una domanda dettata sulla bandelletta, il ginocchio e la panca inclinata: <i>«il messaggio
 * che io posso inviare in chat al coach ha un limite massimo [...] allungarlo, raddoppiarlo»</i>. Il limite era 2.000
 * caratteri, la casella e il server lo stesso numero (TextLimits): una domanda di tre minuti di voce lo passava, e il
 * server la rifiutava come troppo lunga. Il dettato non passa dal {@code maxlength} della casella, che frena solo la
 * tastiera, quindi l'unico confine vero è quello del server, e qui si chiede a lui.
 */
class ALongDictatedQuestionFitsTest {

    private final UUID athlete = UUID.randomUUID();

    private ChatService service() {
        ChatRepository conversations = mock(ChatRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(invocation -> UUID.randomUUID());
        when(conversations.save(any(ChatConversation.class))).thenAnswer(invocation -> invocation.getArgument(0));
        return new ChatService(mock(CoachClient.class), conversations, mock(ChatMessageRepository.class),
                mock(MemoryService.class), mock(CoachPrompt.class), mock(CoachReplyRenderer.class),
                mock(AiBudgetGuard.class), mock(UserService.class), mock(NutritionService.class),
                mock(DashboardService.class), mock(BodyComposition.class), ids, mock(AthleteLanguage.class),
                new CoachTopicPolicy(), mock(DailyEnergyService.class), mock(AthleteClock.class),
                mock(WeightLogService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(CoachActionTurns.class), mock(SelfReportNotes.class),
                mock(AthleteEventService.class), mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class),
                        mock(app.hybrx.repository.PainReportRepository.class)),
                SecondChecks.off(), SecondChecks.noRewrite(), mock(LifestyleHours.class), mock(SixMonths.class),
                mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.hybrx.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class));
    }

    /** Una frase vera di dolori e di palestra, ripetuta fino alla lunghezza chiesta. */
    private static String dictated(int length) {
        String said = "Ultimamente ho un po' di tensione sulla bandelletta ileotibiale destra, gonfiore all'esterno del "
                + "ginocchio e tensione sul gluteo destro; sono riuscito a ricominciare la panca inclinata. ";
        StringBuilder text = new StringBuilder();
        while (text.length() < length) {
            text.append(said);
        }
        return text.substring(0, length).strip();
    }

    private ChatReply ask(String question) {
        try {
            return service().ask(athlete, null, question, List.of(), null, true, null);
        } catch (RuntimeException e) {
            // Oltre il controllo della lunghezza il servizio va avanti con dei finti, e puo' fermarsi su uno di loro:
            // quello che conta qui e' che non si sia fermato sul «troppo lunga».
            return ChatReply.unavailable("past the length check");
        }
    }

    @Test
    @DisplayName("una domanda di 3.900 caratteri passa, una oltre il nuovo limite no")
    void aLongQuestionGoesThrough() {
        assertThat(ask(dictated(3_900)).messageKey()).as("3.900 caratteri: era il doppio del limite di prima")
                .isNotEqualTo("chat.error.tooLong");
        assertThat(ask(dictated(TextLimits.CHAT_QUESTION + 50)).messageKey()).isEqualTo("chat.error.tooLong");
        assertThat(ChatService.MAX_QUESTION_LENGTH).as("il server e la casella hanno lo stesso numero")
                .isEqualTo(TextLimits.CHAT_QUESTION);
    }
}
