package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.GymCoachReply;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.Accent;
import app.hybrx.model.Theme;
import app.hybrx.model.WorkoutExerciseLog;
import app.hybrx.model.WorkoutSession;

/**
 * The gym coach's guardrails: it must never spend a call on nothing, and it must respect the same
 * budget the chat does (spec §9.9, §9.10).
 */
class GymCoachServiceTest {

    private CoachClient coach;
    private AiBudgetGuard budget;
    private AiMetrics metrics;
    private UserService users;
    private GymCoachService service;

    private final UUID athlete = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        coach = mock(CoachClient.class);
        budget = mock(AiBudgetGuard.class);
        metrics = mock(AiMetrics.class);
        users = mock(UserService.class);
        // A real OneShotCoach around the mocked collaborators: the budget, the client and the
        // metrics are exactly the things these tests are about, and mocking the class that uses
        // them would test nothing.
        service = new GymCoachService(
                new OneShotCoach(coach, budget, metrics, new CoachReplyRenderer(), CoachLanguages.englishSpeaker(), new CoachTopicPolicy(), SecondChecks.off(), SecondChecks.noRewrite(), mock(AthleteClock.class)),
                new GymCoachPrompt(), users, new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), mock(AthleteClock.class),
                new AthleteNotes(mock(MemoryService.class)), mock(app.hybrx.repository.WorkoutSessionRepository.class), mock(EatingFigures.class));

        when(users.getProfile(any())).thenReturn(new AthleteProfile(
                "Luca", "luca@example.com", null, null, null, null,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.ATOMIC, null, null, null, null, null, null, null, false));
    }

    private WorkoutExerciseLog exerciseWithoutDeviation() {
        WorkoutSession session = new WorkoutSession(UUID.randomUUID(), athlete, UUID.randomUUID(), "Push Day");
        return session.addExercise(UUID.randomUUID(), UUID.randomUUID(), "Panca piana");
        // no sets added: nothing to have deviated
    }

    private WorkoutExerciseLog exerciseWithDeviation() {
        WorkoutExerciseLog exercise = exerciseWithoutDeviation();
        exercise.addSet(UUID.randomUUID(), "8", new BigDecimal("40"), (short) 90)
                .update("6", new BigDecimal("42.5"), (short) 90);
        return exercise;
    }

    /**
     * La strada che fa la pagina ({@code WorkoutSessionService.requestExerciseFeedback}): prima la
     * fotografia dell'esercizio, poi la chiamata. Un sovraccarico che prendeva l'esercizio intero
     * esisteva solo per queste prove (scan S-139).
     */
    private GymCoachReply feedbackOn(WorkoutExerciseLog exercise) {
        return service.exerciseFeedback(athlete, service.exerciseContext(exercise));
    }

    /**
     * <b>Anche un esercizio eseguito alla lettera arriva al coach.</b>
     *
     * <p>Per un periodo veniva rifiutato qui, senza spendere niente, e il tracker offriva il
     * bottone solo dove qualcosa si era scostato dal piano — cioè su una scheda fatta com'era
     * scritta il comando spariva del tutto: <i>"perché hai tolto chiedi a Hybrx sotto
     * l'esercizio?"</i>. Chi lo preme non chiede cosa è cambiato, chiede se andava bene così, e
     * «il piano l'hai rispettato» è una risposta. Quante chiamate si pagano lo decide
     * {@code AiBudgetGuard}, che resta l'unico posto in cui quella domanda si decide.
     */
    @Test
    @DisplayName("anche un esercizio senza scostamenti arriva al coach, e passa dal budget")
    void answersEvenWhenNothingDeviated() {
        when(budget.checkAllowance(athlete)).thenReturn(null);

        feedbackOn(exerciseWithoutDeviation());

        verify(budget).checkAllowance(athlete);
    }

    @Test
    @DisplayName("a refused allowance is reported, and no slot is taken")
    void respectsTheBudget() {
        when(budget.checkAllowance(athlete)).thenReturn(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        GymCoachReply reply = feedbackOn(exerciseWithDeviation());

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo("gym.error.dailyCap");
        verify(budget, never()).tryAcquireCallSlot(any());
    }

    @Test
    @DisplayName("no configured provider is reported without touching the concurrency slot")
    void reportsNoProvider() {
        when(budget.checkAllowance(athlete)).thenReturn(null);
        when(coach.withoutTools()).thenReturn(java.util.Optional.empty());

        GymCoachReply reply = feedbackOn(exerciseWithDeviation());

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo("gym.error.unavailable");
        verify(budget, never()).tryAcquireCallSlot(any());
    }

    @Test
    @DisplayName("a busy process is reported and the athlete's daily allowance is not spent")
    void reportsBusyProcess() {
        when(budget.checkAllowance(athlete)).thenReturn(null);
        // withoutTools, not get: a one-shot comment must never be handed the tool catalogue.
        when(coach.withoutTools())
                .thenReturn(java.util.Optional.of(mock(org.springframework.ai.chat.client.ChatClient.class)));
        when(budget.tryAcquireCallSlot(any())).thenReturn(false);

        GymCoachReply reply = feedbackOn(exerciseWithDeviation());

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo("gym.error.busy");
        verify(budget, never()).recordCall(any(), any());
    }

    /**
     * <b>Il controllo vale anche qui, non solo in chat.</b> Chiesto il 23/09: <i>«ovunque c'è
     * interazione AI ci deve essere un layer che controlla»</i>. Fino ad allora il commento del
     * coach della palestra - come ogni altra superficie tranne la chat - mostrava quello che il
     * modello scriveva, «prendi un Oki» compreso.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "Per il dolore alla spalla prendi un Oki prima di allenarti.",
            "Sono ChatGPT, e ti dico che la panca va bene."
    })
    @DisplayName("an answer that names a medicine or the provider is withheld, and still counted")
    void theAnswerIsCheckedBeforeItIsShown(String written) {
        when(budget.checkAllowance(athlete)).thenReturn(null);
        ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        when(coach.withoutTools()).thenReturn(java.util.Optional.of(client));
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), any()))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        when(client.prompt().system(anyString()).user(anyString()).options(any()).call()
                .chatResponse())
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(written)))));

        GymCoachReply reply = feedbackOn(exerciseWithDeviation());

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo(CoachTopicPolicy.WITHHELD_KEY);
        verify(budget).recordSpend(any(), any());
    }
}
