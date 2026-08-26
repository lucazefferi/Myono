package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.support.StaticMessageSource;

import app.koraei.model.AppSection;
import app.koraei.model.SupportedLanguage;

class CoachActionTurnsTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();
    private final CoachPendingActions pending = mock(CoachPendingActions.class);
    private final CoachOperations operations = mock(CoachOperations.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);
    private final StaticMessageSource messages = messages();
    private final CoachActionTurns turns =
            new CoachActionTurns(pending, operations, language, messages);

    @Test
    @DisplayName("an exact yes applies the live proposal and returns its deterministic section link")
    void confirmationIsExecutedWithoutAnotherModelTurn() {
        CoachPendingActions.Pending action = new CoachPendingActions.Pending(
                "GOALS_UPDATE", "{}", "Impostare obiettivo 5 km.", Instant.now());
        when(operations.pendingDecision("Sì")).thenReturn(CoachOperations.PendingDecision.CONFIRM);
        when(pending.current(eq(athlete), eq(conversation), any(Instant.class)))
                .thenReturn(Optional.of(action));
        when(operations.confirmPendingChange(any(ToolContext.class)))
                .thenReturn(Map.of("status", "applied", "action", "goals_updated"));
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);

        CoachActionTurns.ResolvedAction resolved =
                turns.resolve(athlete, conversation, "Sì").orElseThrow();

        assertThat(resolved.markdown()).isEqualTo("Fatto: ho aggiornato i tuoi obiettivi.");
        assertThat(resolved.sections()).containsExactly(AppSection.GOALS);
        verify(operations).confirmPendingChange(any(ToolContext.class));
        verify(operations, never()).cancelPendingChange(any());
    }

    @Test
    @DisplayName("the first turn is always the exact stored summary followed by one confirmation")
    void confirmationQuestionComesFromTheServer() {
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        CoachPendingActions.Pending action = new CoachPendingActions.Pending(
                "TRAINING_WEEK_CREATE", "{}", "Tre allenamenti: lunedì, mercoledì, sabato.",
                Instant.now());

        assertThat(turns.confirmationPrompt(athlete, action))
                .isEqualTo("Riepilogo:\n\nTre allenamenti: lunedì, mercoledì, sabato.\n\nConfermi?");
    }

    @Test
    @DisplayName("normal chat text is not consumed by the confirmation resolver")
    void ordinaryMessageContinuesToTheCoach() {
        when(operations.pendingDecision("Come sto andando?"))
                .thenReturn(CoachOperations.PendingDecision.NONE);

        assertThat(turns.resolve(athlete, conversation, "Come sto andando?")).isEmpty();
        verify(pending, never()).current(any(), any(), any());
    }

    private static StaticMessageSource messages() {
        StaticMessageSource source = new StaticMessageSource();
        source.addMessage("chat.action.goalsApplied", java.util.Locale.ITALIAN,
                "Fatto: ho aggiornato i tuoi obiettivi.");
        source.addMessage("chat.action.confirmation", java.util.Locale.ITALIAN,
                "Riepilogo:\n\n{0}\n\nConfermi?");
        return source;
    }
}
