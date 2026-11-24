package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ChatReply;
import app.myono.dto.PlanLimit;
import app.myono.dto.UploadedImage;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.PlanInForce;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.util.IdGenerator;

/**
 * Al limite del piano la chat dice che cosa si è fermato e il giorno in cui torna (lotto 5 di DA-FARE §97; DECISIONI
 * 2026-11-21 (8), regola 8).
 *
 * <p><b>Prima</b> (lotto 4) la risposta era la frase provvisoria del motivo, uguale per tutto quello che torna con la
 * settimana: «Per questa settimana hai usato l'AI del tuo piano: torna con la settimana nuova», anche a chi aveva finito le
 * cinque domande del Gratuito, e senza il giorno. Il motivo del rifiuto non sa che cosa si è fermato: lo sa
 * {@link MonthlySpend.Standing}, e la chat lo chiede a rifiuto avvenuto. Qui, sul servizio vero, con un mese del piano dal 10
 * novembre al 10 dicembre e oggi venerdì 20: la settimana si rinnova martedì 24.
 */
class TheChatSaysWhatStoppedAndWhenTest {

    /** Il mese del piano: dal 10 novembre al 10 dicembre, le settimane dal 10, 17, 24 e 31. */
    static final LocalDate ORIGIN = LocalDate.of(2026, 11, 10);
    /** Venerdì 20 novembre: nella seconda settimana, che finisce lunedì 23 e si rinnova martedì 24. */
    static final LocalDate TODAY = LocalDate.of(2026, 11, 20);

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversationId = UUID.randomUUID();
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final ChatRepository conversations = mock(ChatRepository.class);
    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);

    /** Dove sta l'atleta nel mese del suo piano, con quello che si è fermato. */
    static MonthlySpend.Standing standing(MonthlySpend.Stop spend, MonthlySpend.Stop questions, MonthlySpend.Stop photos,
            boolean nearly) {
        return new MonthlySpend.Standing(RenewalMonth.containing(ORIGIN, TODAY), TODAY, spend, questions, photos, nearly,
                0, 0, 0);
    }

    /** I contatori di quel piano, con il mese dove sta l'atleta. */
    static AiBudgetGuard.Allowance allowance(PlanInForce plan, MonthlySpend.Standing standing) {
        return new AiBudgetGuard.Allowance(0, 5, 0, 16, false, standing, plan, true);
    }

    @Test
    @DisplayName("le domande della settimana del Gratuito: il limite dice le domande, e il giorno in cui la settimana si rinnova")
    void theWeeksQuestionsSayTheirDay() {
        when(budget.chatAllowance(athlete)).thenReturn(AiBudgetGuard.Refusal.PLAN_WEEK_REACHED);
        when(budget.allowance(athlete)).thenReturn(allowance(PlanInForce.FREE,
                standing(null, MonthlySpend.Stop.QUESTIONS_WEEK_REACHED, null, true)));

        ChatReply reply = service().ask(athlete, conversationId, "Posso spostare il lungo a stasera?", List.of(), null);

        assertThat(reply.messageKey()).as("il motivo, per chi non sa il giorno").isEqualTo("ai.plan.weekReached");
        assertThat(reply.questionKept()).as("rifiutata prima di salvarla: torna nella casella").isFalse();
        PlanLimit limit = reply.planLimit();
        assertThat(limit).as("che cosa si è fermato, e quando torna").isNotNull();
        assertThat(limit.messageKey()).isEqualTo("ai.plan.limit.QUESTIONS_WEEK_REACHED");
        assertThat(limit.backOn()).as("martedì 24, il primo giorno della settimana dopo").isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(limit.dayPattern()).isEqualTo("EEEE d");
        assertThat(limit.offersPlans()).as("il Gratuito ha un piano sopra").isTrue();
    }

    @Test
    @DisplayName("la spesa del giorno torna domani, quella del mese con il rinnovo; il Pro non riceve «Vedi i piani»")
    void theSpendSaysItsDay() {
        when(budget.chatAllowance(athlete)).thenReturn(AiBudgetGuard.Refusal.PLAN_DAY_REACHED);
        when(budget.allowance(athlete)).thenReturn(allowance(PlanInForce.PRO,
                standing(MonthlySpend.Stop.SPEND_DAY_REACHED, null, null, false)));
        PlanLimit day = service().ask(athlete, conversationId, "Come va?", List.of(), null).planLimit();
        assertThat(day.messageKey()).isEqualTo("ai.plan.limit.SPEND_DAY_REACHED");
        assertThat(day.backOn()).isEqualTo(TODAY.plusDays(1));
        assertThat(day.saysTheDay()).as("«torna domani»: il giorno non si scrive").isFalse();

        when(budget.chatAllowance(athlete)).thenReturn(AiBudgetGuard.Refusal.PLAN_MONTH_REACHED);
        when(budget.allowance(athlete)).thenReturn(allowance(PlanInForce.PRO,
                standing(MonthlySpend.Stop.SPEND_MONTH_REACHED, null, null, false)));
        PlanLimit month = service().ask(athlete, conversationId, "Come va?", List.of(), null).planLimit();
        assertThat(month.messageKey()).isEqualTo("ai.plan.limit.SPEND_MONTH_REACHED");
        assertThat(month.backOn()).as("il rinnovo").isEqualTo(LocalDate.of(2026, 12, 10));
        assertThat(month.dayPattern()).isEqualTo("d MMMM");
        assertThat(month.offersPlans()).as("il Pro, che non ha un piano sopra (dal 24/11), vede solo quando torna").isFalse();
    }

    @Test
    @DisplayName("una foto al limite dice le foto della settimana, non le domande")
    void aPhotoSaysThePhotos() {
        when(budget.photoAllowance(athlete)).thenReturn(AiBudgetGuard.Refusal.PHOTOS_WEEK_REACHED);
        when(budget.allowance(athlete)).thenReturn(allowance(PlanInForce.FREE,
                standing(null, null, MonthlySpend.Stop.PHOTOS_WEEK_REACHED, false)));

        PlanLimit limit = service().ask(athlete, conversationId, "guarda", List.of(
                new UploadedImage("image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1})), null).planLimit();

        assertThat(limit).isNotNull();
        assertThat(limit.messageKey()).isEqualTo("ai.plan.limit.PHOTOS_WEEK_REACHED");
        assertThat(limit.backOn()).as("il primo giorno della settimana dopo").isEqualTo(LocalDate.of(2026, 11, 24));
    }

    @Test
    @DisplayName("un altro rifiuto non chiede niente: il secchio di un'ora resta la sua frase")
    void anotherRefusalIsLeftAlone() {
        when(budget.chatAllowance(athlete)).thenReturn(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        ChatReply reply = service().ask(athlete, conversationId, "Come va?", List.of(), null);

        assertThat(reply.messageKey()).isEqualTo("chat.error.dailyCap");
        assertThat(reply.planLimit()).isNull();
        org.mockito.Mockito.verify(budget, org.mockito.Mockito.never()).allowance(athlete);
    }

    private ChatService service() {
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(invocation -> UUID.randomUUID());
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(Optional.of(
                new ChatConversation(conversationId, athlete, "Alimentazione")));
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CoachReplyRenderer renderer = mock(CoachReplyRenderer.class);
        when(renderer.toSafeHtml(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        return new ChatService(mock(CoachClient.class), conversations, messages, mock(MemoryService.class),
                mock(CoachPrompt.class), renderer, budget, mock(UserService.class),
                mock(NutritionService.class), AnEmptyHome.dashboard(),
                mock(BodyComposition.class), ids, mock(AthleteLanguage.class),
                new CoachTopicPolicy(), mock(DailyEnergyService.class), mock(AthleteClock.class),
                mock(WeightLogService.class), mock(HealthSleepService.class),
                mock(HealthStepsService.class), mock(DailyCheckInService.class),
                mock(CoachActionTurns.class), mock(SelfReportNotes.class),
                mock(AthleteEventService.class), mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(app.myono.repository.PainReportRepository.class)),
                SecondChecks.off(), SecondChecks.noRewrite(), mock(DaysOff.class), mock(SixMonths.class),
                mock(LookedAt.class), ChatTurnContexts.off(),
                new LabFacts(mock(app.myono.repository.LabRepository.class)), mock(ScheduledSessions.class));
    }
}
