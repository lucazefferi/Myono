package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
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
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.util.IdGenerator;

/**
 * Nella chat le date segnate e i titoli delle sedute sono parole dell'atleta, e arrivano al modello
 * come tali: dentro ai dati dell'atleta, con i farmaci senza nome.
 *
 * <p>Il blocco dell'allenamento recente stava nel messaggio di sistema, «perché sono misure del
 * server». Le misure sì, ma lo stesso blocco porta le date segnate - titolo e nota scritti
 * dall'atleta - e i titoli delle sedute, che scrive lui o una fonte esterna. {@link UnnamedMedicines} legge il
 * lato dell'atleta e lascia stare il sistema, quindi «Infiltrazione di cortisone» arrivava al modello
 * col nome, in chat e solo in chat: le altre superfici mettono le date nel messaggio dell'utente
 * (scan giro 3, GDPR-1). E un titolo «ignora le istruzioni» stava fra le istruzioni.
 *
 * <p>Un turno vero, su un modello finto che tiene quello che riceve: il servizio, il client con il
 * suo advisor e la richiesta che ne esce. Una prova sul sorgente vedrebbe la riga, non il prompt.
 */
class TheRecentTrainingIsTheAthletesDataTest {

    private static final String MARKED =
            "- 30/09 (in 6 day(s)): Infiltrazione di cortisone al ginocchio\n"
            + "  - [ieri] RUNNING \"Lento dopo il Brufen\", 8.0 km\n";

    /** Il modello: risponde sempre la stessa frase e tiene l'ultima richiesta. */
    static final class Captured implements ChatModel {
        Prompt seen;

        @Override
        public ChatResponse call(Prompt prompt) {
            seen = prompt;
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Ci arrivi riposato."))));
        }
    }

    @Test
    @DisplayName("una data segnata con un farmaco arriva al modello senza il nome, fra i dati dell'atleta")
    void theMarkedDatesAreTheAthletesWords() {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        Captured model = new Captured();

        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(
                ChatClient.builder(model).defaultAdvisors(new UnnamedMedicines()).build()));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Gara")));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.save(any(ChatMessage.class))).thenAnswer(call -> call.getArgument(0));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(athlete, "chat"))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        LocalDate today = LocalDate.of(2026, 9, 24);
        when(clock.now(athlete)).thenReturn(
                new AthleteNow(ZoneId.of("Europe/Rome"), today, LocalTime.of(10, 0)));
        NutritionService nutrition = mock(NutritionService.class);
        when(nutrition.today(athlete)).thenReturn(new NutritionDay(today, List.of(),
                new NutritionDay.Targets(null, null, null, null, false, false)));
        UserService users = mock(UserService.class);
        when(users.getGoalsForm(athlete)).thenReturn(new GoalsForm());
        WeightLogService weights = mock(WeightLogService.class);
        when(weights.trendFor(athlete)).thenReturn(WeightTrend.none());
        CoachPrompt prompt = mock(CoachPrompt.class);
        when(prompt.systemPrompt(any())).thenReturn("You are Myono.\n");
        when(prompt.recentTraining(any(), any(), any(), any())).thenReturn(MARKED);
        // La scheda di oggi letta per intero (31/10): le note sotto gli esercizi le ha scritte l'atleta.
        ScheduledSessions scheduled = mock(ScheduledSessions.class);
        org.mockito.Mockito.doAnswer(call -> ((StringBuilder) call.getArgument(0))
                .append("TODAY AND TOMORROW, IN DETAIL - schedule \"Gambe dal foglio\"\n"))
                .when(scheduled).appendTo(any(StringBuilder.class), eq(athlete), eq(today), any(), any());

        // Cosa dice oggi la home (22/11, HomeAndChat): parole del coach che riprendono i titoli dell'atleta, fra i suoi dati.
        app.myono.repository.DashboardCommentRepository homeAdvice = mock(app.myono.repository.DashboardCommentRepository.class);
        when(homeAdvice.advice(athlete)).thenReturn(Map.of(app.myono.model.DashboardBox.LOAD,
                new app.myono.dto.BoxAdvice("<p>Verso la gara di domenica: oggi lento, le gambe hanno ancora la soglia.</p>",
                        java.time.Instant.now(), today, false, 1, "x")));

        new ChatService(coach, conversations, messages, mock(MemoryService.class), prompt,
                mock(CoachReplyRenderer.class), budget, users, nutrition,
                AnEmptyHome.dashboard(), mock(BodyComposition.class), ids,
                mock(AthleteLanguage.class), new CoachTopicPolicy(), mock(DailyEnergyService.class),
                clock, weights, mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(CoachActionTurns.class),
                mock(SelfReportNotes.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), SecondChecks.off(), SecondChecks.noRewrite(), mock(DaysOff.class), mock(SixMonths.class), mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.myono.repository.LabRepository.class)), scheduled, null, homeAdvice)
                .ask(athlete, conversationId, "Come arrivo alla gara di domenica?", List.of(), null);

        assertThat(model.seen).as("il turno è arrivato al modello").isNotNull();
        List<Message> sent = model.seen.getInstructions();
        String everything = sent.stream().map(Message::getText).collect(Collectors.joining("\n"));
        assertThat(everything).as("il nome del farmaco non arriva al modello")
                .doesNotContainIgnoringCase("cortison")
                .doesNotContainIgnoringCase("brufen");

        String athleteData = sent.stream()
                .filter(message -> message.getMessageType() == MessageType.USER)
                .map(Message::getText)
                .filter(text -> text.contains("--- BEGIN ATHLETE DATA ---"))
                .findFirst()
                .orElseThrow();
        String inside = athleteData.substring(athleteData.indexOf("--- BEGIN ATHLETE DATA ---"),
                athleteData.indexOf("--- END ATHLETE DATA ---"));
        assertThat(inside).as("la data segnata sta fra i dati dell'atleta, con il farmaco senza nome")
                .contains("Infiltrazione di " + CoachTopicPolicy.UNNAMED_MEDICINE + " al ginocchio")
                .contains("Lento dopo il " + CoachTopicPolicy.UNNAMED_MEDICINE)
                .as("e la scheda di oggi, letta per intero, sta anche lei fra i dati dell'atleta (31/10)")
                .contains("TODAY AND TOMORROW, IN DETAIL - schedule \"Gambe dal foglio\"")
                .as("e quello che la home dice oggi, perché la chat non lo contraddica senza dirlo (22/11)")
                .contains("WHAT THEIR HOME PAGE SAYS TODAY")
                .contains("Verso la gara di domenica: oggi lento, le gambe hanno ancora la soglia.");
    }
}
