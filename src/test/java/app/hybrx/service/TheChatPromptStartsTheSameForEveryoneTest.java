package app.hybrx.service;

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

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.CoachTones;
import app.hybrx.dto.GoalsForm;
import app.hybrx.dto.NutritionDay;
import app.hybrx.dto.WeightTrend;
import app.hybrx.model.ChatConversation;
import app.hybrx.model.ChatMessage;
import app.hybrx.model.CoachTone;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.repository.ChatMessageRepository;
import app.hybrx.repository.ChatRepository;
import app.hybrx.util.IdGenerator;

/**
 * Il messaggio di sistema della chat comincia con le stesse regole per ogni atleta, in ogni lingua e
 * in ogni tono: la lingua, i toni e i dati vengono dopo (contesto del coach, passo 2, 25/09).
 *
 * <p>Il fornitore fa pagare la metà la parte iniziale di una richiesta identica, carattere per
 * carattere, a una recente. La chat cominciava con la riga della lingua - due varianti - e aveva i
 * toni a metà delle regole: le regole dopo i toni, un terzo del testo fisso, erano uguali solo fra
 * atleti con gli stessi toni. Ora tutto il testo fisso sta davanti, fino al confine sulla salute.
 *
 * <p>Un turno vero, su un modello finto che tiene la richiesta, come
 * {@link TheRecentTrainingIsTheAthletesDataTest}: una prova sul sorgente vedrebbe le righe, non
 * l'ordine in cui arrivano.
 */
class TheChatPromptStartsTheSameForEveryoneTest {

    private final SecureCoachPrompt realPrompt = new SecureCoachPrompt();

    @Test
    @DisplayName("due atleti con lingua e toni diversi ricevono lo stesso inizio, fino al confine sulla salute")
    void everyAthleteSharesTheRules() {
        String italian = systemFor(SupportedLanguage.ITALIAN, new CoachTones(CoachTone.STRICT, CoachTone.EASY));
        String english = systemFor(SupportedLanguage.ENGLISH, CoachTones.balanced());

        assertThat(italian).as("le regole fisse per prime").startsWith(realPrompt.rules());
        assertThat(english).as("le regole fisse per prime").startsWith(realPrompt.rules());
        assertThat(realPrompt.rules()).as("e finiscono con il confine sulla salute")
                .endsWith(SecureCoachPrompt.HEALTH_BOUNDARY);
        assertThat(italian).as("la lingua e il tono dopo").contains("LANGUAGE: Italian")
                .contains(CoachTone.STRICT.instruction());
    }

    /** Il messaggio di sistema che la chat manda per un atleta con quella lingua e quei toni. */
    private String systemFor(SupportedLanguage speaks, CoachTones tones) {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        TheRecentTrainingIsTheAthletesDataTest.Captured model =
                new TheRecentTrainingIsTheAthletesDataTest.Captured();

        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(ChatClient.builder(model).build()));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Gara")));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.save(any(ChatMessage.class))).thenAnswer(call -> call.getArgument(0));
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
        when(users.getCoachTones(athlete)).thenReturn(tones);
        WeightLogService weights = mock(WeightLogService.class);
        when(weights.trendFor(athlete)).thenReturn(WeightTrend.none());
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(athlete)).thenReturn(speaks);
        when(language.answerInstructionFor(speaks)).thenReturn(
                "\nLANGUAGE: " + (speaks == SupportedLanguage.ITALIAN ? "Italian" : "English") + "\n");
        when(language.registerFor(speaks)).thenReturn("\nREGISTER\n");
        CoachPrompt prompt = mock(CoachPrompt.class);
        when(prompt.systemPrompt(any())).thenAnswer(call -> realPrompt.systemPrompt(call.getArgument(0)));
        when(prompt.recentTraining(any(), any(), any(), any())).thenReturn("");

        new ChatService(coach, conversations, messages, mock(MemoryService.class), prompt,
                mock(CoachReplyRenderer.class), budget, users, nutrition,
                mock(DashboardService.class), mock(BodyComposition.class), ids,
                language, new CoachTopicPolicy(), mock(DailyEnergyService.class),
                clock, weights, mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(CoachActionTurns.class),
                mock(SelfReportNotes.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), SecondChecks.off(), SecondChecks.noRewrite(), mock(LifestyleHours.class), mock(SixMonths.class), mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.hybrx.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class))
                .ask(athlete, conversationId, "Come arrivo alla gara di domenica?", List.of(), null);

        assertThat(model.seen).as("il turno è arrivato al modello").isNotNull();
        return model.seen.getInstructions().stream()
                .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                .findFirst().orElseThrow().getText();
    }
}
