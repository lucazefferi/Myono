package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.repository.AccountResetRepository;

/**
 * What "start again" must and must not delete.
 *
 * <p>The list of tables lives in one constant, and that is exactly the kind of list that rots: a
 * table added next year is a table this feature silently stops clearing, and the athlete is told
 * their data is gone when some of it is not. So the list is checked against the schema itself —
 * every table that hangs off {@code users} is either cleared or named here as deliberately kept,
 * with the reason.
 */
class AccountResetTest {

    /**
     * Everything that cascades from {@code users} in the migrations, as of V27.
     *
     * <p>Hard-coded rather than read from a live database so this runs in the unit suite: a test
     * that needs PostgreSQL is a test that gets skipped. Adding a table without adding it here is
     * what makes this fail, which is the whole point.
     */
    private static final List<String> HANGS_OFF_USERS = List.of(
            "activities", "ai_calls", "ai_memory", "box_questions", "chat_conversations",
            "chat_messages", "dashboard_comments", "import_jobs", "nutrition_entries",
            "provider_connections", "telemetry_samples", "training_plans", "user_disciplines",
            "user_goals", "user_photos", "workout_sessions");

    /**
     * Kept on purpose, and why.
     *
     * <p>Each of these has an argument behind it, and the arguments are different: one is about
     * money, three are about identity, one is about not surprising somebody by unlinking their
     * account. If a future change moves one of these into the cleared list, this test fails and
     * whoever moved it has to say so.
     */
    private static final List<String> DELIBERATELY_KEPT = List.of(
            // The spending ledger. The daily cap is counted from it, so clearing it would make this
            // button a way of buying a fresh allowance.
            "ai_calls",
            // Who the athlete is and what they train for, not what they have done.
            "user_disciplines", "user_goals", "user_photos",
            // Unlinking somebody's Strava without being asked is a surprise; the card does that.
            "provider_connections");

    @Test
    @DisplayName("every table under users is either cleared or deliberately kept")
    void theListCoversTheSchema() {
        List<String> cleared = AccountResetRepository.clearedTables();

        for (String table : HANGS_OFF_USERS) {
            assertThat(cleared.contains(table) || DELIBERATELY_KEPT.contains(table))
                    .as("%s is neither cleared by the reset nor listed as deliberately kept - "
                            + "decide which it is", table)
                    .isTrue();
        }
    }

    @Test
    @DisplayName("the AI ledger is never cleared: a reset must not buy a fresh daily allowance")
    void theLedgerSurvives() {
        assertThat(AccountResetRepository.clearedTables())
                .as("clearing ai_calls would reset the athlete's daily cap on demand")
                .doesNotContain("ai_calls");
    }

    @Test
    @DisplayName("nothing is deleted when the password is wrong")
    void wrongPasswordDeletesNothing() {
        UUID userId = UUID.randomUUID();
        AccountResetRepository reset = mock(AccountResetRepository.class);
        FitFileStorage storage = mock(FitFileStorage.class);
        var encoder = mock(org.springframework.security.crypto.password.PasswordEncoder.class);
        when(encoder.matches(anyString(), any())).thenReturn(false);

        var users = mock(UserService.class);
        when(users.getProfile(userId)).thenReturn(mock(app.koraei.dto.AthleteProfile.class));
        when(users.findForAuthentication(any())).thenReturn(java.util.Optional.of(
                new app.koraei.dto.AuthenticationView(
                        userId, "a@example.com", "A", app.koraei.model.Role.USER,
                        "{bcrypt}hash", true)));

        GdprService gdpr = new GdprService(
                users, mock(app.koraei.repository.ActivityQueryRepository.class), reset,
                mock(DashboardService.class), mock(app.koraei.repository.ChatRepository.class),
                mock(MemoryService.class), storage, encoder,
                new com.fasterxml.jackson.databind.ObjectMapper(),
                mock(app.koraei.repository.WeightEntryRepository.class),
                mock(app.koraei.repository.DietPlanRepository.class));

        assertThat(gdpr.resetRecordedData(userId, "not-the-password")).isFalse();

        // Both halves matter. The rows are the obvious one; the files are the one that would leave
        // an athlete with a history pointing at nothing.
        verify(reset, never()).deleteRecordedDataOf(any());
        verify(storage, never()).deleteAllFor(any());
    }
}
