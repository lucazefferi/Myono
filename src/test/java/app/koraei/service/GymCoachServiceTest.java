package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.dto.AthleteProfile;
import app.koraei.dto.GymCoachReply;
import app.koraei.model.SupportedLanguage;
import app.koraei.model.Accent;
import app.koraei.model.Background;
import app.koraei.model.Theme;
import app.koraei.model.WorkoutExerciseLog;
import app.koraei.model.WorkoutSession;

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
                new OneShotCoach(coach, budget, metrics, new CoachReplyRenderer(), CoachLanguages.englishSpeaker()),
                new GymCoachPrompt(), users);

        when(users.getProfile(any())).thenReturn(new AthleteProfile(
                "Luca", "luca@example.com", null, null, null, null,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.PINK, Background.FULL, null, null, null, null, null, null, false));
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

    @Test
    @DisplayName("an exercise with nothing changed never reaches the model or the budget")
    void refusesWhenNothingDeviated() {
        GymCoachReply reply = service.exerciseFeedback(athlete, exerciseWithoutDeviation());

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo("gym.error.noDeviation");
        verify(budget, never()).checkAllowance(any());
        verify(coach, never()).get();
    }

    @Test
    @DisplayName("a refused allowance is reported, and no slot is taken")
    void respectsTheBudget() {
        when(budget.checkAllowance(athlete)).thenReturn(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        GymCoachReply reply = service.exerciseFeedback(athlete, exerciseWithDeviation());

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo("gym.error.dailyCap");
        verify(budget, never()).tryAcquireCallSlot();
    }

    @Test
    @DisplayName("no configured provider is reported without touching the concurrency slot")
    void reportsNoProvider() {
        when(budget.checkAllowance(athlete)).thenReturn(null);
        when(coach.withoutTools()).thenReturn(java.util.Optional.empty());

        GymCoachReply reply = service.exerciseFeedback(athlete, exerciseWithDeviation());

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo("gym.error.unavailable");
        verify(budget, never()).tryAcquireCallSlot();
    }

    @Test
    @DisplayName("a busy process is reported and the athlete's daily allowance is not spent")
    void reportsBusyProcess() {
        when(budget.checkAllowance(athlete)).thenReturn(null);
        // withoutTools, not get: a one-shot comment must never be handed the tool catalogue.
        when(coach.withoutTools())
                .thenReturn(java.util.Optional.of(mock(org.springframework.ai.chat.client.ChatClient.class)));
        when(budget.tryAcquireCallSlot()).thenReturn(false);

        GymCoachReply reply = service.exerciseFeedback(athlete, exerciseWithDeviation());

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo("gym.error.busy");
        verify(budget, never()).recordCall(any(), any());
    }
}
