package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import tools.jackson.databind.ObjectMapper;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteNow;
import app.myono.dto.DashboardSummary;
import app.myono.dto.GoalsForm;
import app.myono.dto.NutritionDay;
import app.myono.dto.WeightTrend;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.SupportedLanguage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.repository.ChatTurnContextRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;

/**
 * Sotto ogni risposta del modello il server scrive cosa il coach ha guardato, e una risposta che dice di non avere
 * i dati diventa la domanda sul periodo. Un turno vero della chat, con un modello finto.
 *
 * <p>Luca, 04/10, con la risposta delle 15:06 a «FC medio?» - «Non ho accesso ai dati specifici sulla frequenza
 * cardiaca media delle tue ultime sessioni [...] ti consiglio di utilizzare un cardiofrequenzimetro», un minuto
 * dopo che la chat aveva elencato la corsa del 15/07 con 165 bpm: <i>«ci deve essere scritto sempre in che
 * periodo il bot ha guardato in modo automatico, se non ci sono dati deve chiedere a quale periodo lo user vuole
 * guardare»</i>.
 */
class TheAnswerSaysWhatItLookedAtTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 4);
    private static final String NO_ACCESS = "Non ho accesso ai dati specifici sulla frequenza cardiaca media delle "
            + "tue ultime sessioni, poiché non sono stati registrati valori. Se desideri monitorare la tua frequenza "
            + "cardiaca, ti consiglio di utilizzare un cardiofrequenzimetro durante gli allenamenti.";

    /** Risponde sempre la stessa cosa. */
    record Answers(String text) implements ChatModel {
        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
        }
    }

    private static ActivitySummary runOn(LocalDate day) {
        return new ActivitySummary(UUID.randomUUID(), day.atTime(19, 0).atZone(ROME).toInstant(), "RUNNING", null,
                1800, 5000.0, 310.0, null, null, null, null, null, null, "WATCH", null, null, null, null);
    }

    @Test
    @DisplayName("sotto una risposta del modello, la riga del server con il riassunto e le ultime sedute")
    void anAnswerSaysWhatItLookedAt() {
        ChatMessage reply = replyTo("Nelle ultime sedute il passo medio è 5:10 min/km.");

        assertThat(reply.getContent()).isEqualTo("Nelle ultime sedute il passo medio è 5:10 min/km.");
        assertThat(reply.lookedAt()).isEqualTo("Risposta generata guardando il riassunto degli ultimi 6 mesi e, "
                + "nel dettaglio, le ultime 2 sedute (dal 28/09 al 03/10).");
    }

    @Test
    @DisplayName("«non ho accesso» non arriva: il server dice cosa ha guardato e chiede se guardare più indietro")
    void noAccessBecomesTheQuestionAboutThePeriod() {
        ChatMessage reply = replyTo(NO_ACCESS);

        assertThat(reply.getContent()).isEqualTo("Ho guardato il riassunto degli ultimi 6 mesi e, nel dettaglio, "
                + "le ultime 2 sedute (dal 28/09 al 03/10), e lì non c'è quello che chiedi. Vuoi che guardi più "
                + "indietro, in tutto il tuo storico? Rispondi «sì», oppure dimmi un periodo, per esempio «a marzo» "
                + "o «da gennaio ad aprile».");
        assertThat(reply.lookedAt()).as("la risposta lo dice già: niente riga sotto").isNull();
        assertThat(new CoachTopicPolicy().isRefusal(reply.getContent()))
                .as("non è un rifiuto: resta nella storia, e il «sì» si legge con la domanda di prima")
                .isFalse();
    }

    /**
     * <b>Per un admin ({@code ADMIN_ACCOUNTS}) la risposta tiene il contesto che il modello ha avuto</b>
     * (04/10, «solo le email li vedranno il contesto»): i dati dell'atleta fra i loro segni, il messaggio di
     * sistema intero, quanti messaggi di storia; per chiunque altro non si scrive niente.
     */
    @Test
    @DisplayName("per un account dell'elenco la risposta tiene il contesto; per un altro niente")
    void theReplyKeepsItsContextForTheListed() {
        ChatTurnContextRepository rows = mock(ChatTurnContextRepository.class);
        UserAccountRepository accounts = mock(UserAccountRepository.class);
        when(accounts.findById(any())).thenAnswer(call -> Optional.of(app.myono.TestAccounts.active(new app.myono.model.UserAccount(
                call.getArgument(0), "luca@example.com", "hash", "Luca", java.time.Instant.now()))));

        replyTo("Nelle ultime sedute il passo medio è 5:10 min/km.",
                new ChatTurnContexts(rows, app.myono.TestJson.mapper(), new AdminAccounts(accounts, "luca@example.com")));

        ArgumentCaptor<ChatTurnContextRepository.Row> row = ArgumentCaptor.forClass(ChatTurnContextRepository.Row.class);
        verify(rows).save(any(), any(), row.capture());
        assertThat(row.getValue().athleteData()).contains("--- BEGIN ATHLETE DATA ---").contains("--- END ATHLETE DATA ---");
        assertThat(row.getValue().rules()).startsWith("You are Myono.");
        assertThat(row.getValue().historyMessages()).isZero();

        ChatTurnContextRepository nobody = mock(ChatTurnContextRepository.class);
        replyTo("Nelle ultime sedute il passo medio è 5:10 min/km.",
                new ChatTurnContexts(nobody, app.myono.TestJson.mapper(), new AdminAccounts(accounts, "altro@example.com")));
        verify(nobody, never()).save(any(), any(), any());
    }

    /** La risposta salvata dopo un turno in cui il modello ha scritto {@code answer}. */
    private static ChatMessage replyTo(String answer) {
        return replyTo(answer, ChatTurnContexts.off());
    }

    private static ChatMessage replyTo(String answer, ChatTurnContexts turnContexts) {
        return replyTo(answer, turnContexts, mock(CoachActionTurns.class));
    }

    /** Lo stesso turno, con le proposte che dice {@code turns}: per chi prova la risposta sopra a una proposta. */
    static ChatMessage replyTo(String answer, ChatTurnContexts turnContexts, CoachActionTurns turns) {
        UUID athlete = UUID.randomUUID();
        UUID conversationId = UUID.randomUUID();
        ChatClient client = ChatClient.builder(new Answers(answer)).build();

        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(client));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Corsa")));
        List<ChatMessage> stored = new ArrayList<>();
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.save(any(ChatMessage.class))).thenAnswer(call -> {
            stored.add(call.getArgument(0));
            return call.getArgument(0);
        });
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(athlete, "chat")).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(athlete)).thenReturn(new AthleteNow(ROME, TODAY, LocalTime.of(15, 6)));
        NutritionService nutrition = mock(NutritionService.class);
        when(nutrition.today(athlete)).thenReturn(new NutritionDay(TODAY, List.of(),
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
        DashboardSummary summary = mock(DashboardSummary.class);
        when(summary.recentActivities()).thenReturn(List.of(runOn(TODAY.minusDays(1)), runOn(TODAY.minusDays(6))));
        DashboardService dashboard = AnEmptyHome.dashboard();
        when(dashboard.summaryFor(athlete)).thenReturn(summary);
        ReloadableResourceBundleMessageSource bundle = new ReloadableResourceBundleMessageSource();
        bundle.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        bundle.setDefaultEncoding("UTF-8");
        bundle.setFallbackToSystemLocale(false);

        new ChatService(coach, conversations, messages, mock(MemoryService.class), prompt,
                renderer, budget, users, nutrition, dashboard, mock(BodyComposition.class), ids,
                language, new CoachTopicPolicy(), mock(DailyEnergyService.class),
                clock, weights, mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), turns,
                mock(SelfReportNotes.class), mock(AthleteEventService.class),
                mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), SecondChecks.off(),
                SecondChecks.noRewrite(), mock(DaysOff.class), mock(SixMonths.class), new LookedAt(bundle), turnContexts, new LabFacts(org.mockito.Mockito.mock(app.myono.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class))
                .ask(athlete, conversationId, "FC medio?", List.of(), null);

        return stored.get(stored.size() - 1);
    }
}
