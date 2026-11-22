package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.model.AiCall;
import app.myono.repository.AiCallRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * Scan S-053: reading a message for a note is not one of the athlete's questions.
 *
 * <p>Every chat message long enough to hold a fact is read a second time by a completion that looks
 * for one. Reserved among the twenty-five, it made each message cost two: a bench of 25 messages got
 * 12 answers and wrote 25 rows. It stays counted, in a lane of its own with its own ceiling - the
 * shape the photographs and the dashboard advice already have.
 */
class ReadingANoteIsNotAQuestionTest {

    private final AiCallRepository calls = mock(AiCallRepository.class);
    private final UUID athlete = UUID.randomUUID();
    // 10 a minute, 25 questions, 16 advice, 5 photos (both plans), 2000 platform, 20 at once,
    // no token cap, 30 note readings.
    private final AiBudgetGuard guard = new AiBudgetGuard(
            calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(), TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(25, 16, 5, 0), TestCaps.monthly(calls),
                10, 2000, 20, 0, 30);

    /**
     * The questions are the rows that name no lane - no colon in the tag - and a lane is a prefix
     * ending in one: that is what keeps a note reading out of them. It was four exclusions passed
     * to the query, one of them the notes; the query is now one condition, run on PostgreSQL by
     * {@code TheAthletesQuestionsAreTheRowsWithoutALaneIT}, and what remains here is the lane.
     */
    @Test
    @DisplayName("the athlete's questions are counted without the note readings")
    void theQuestionsDoNotCountTheNotes() {
        assertThat(AiBudgetGuard.NOTES_PREFIX).endsWith(":");
    }

    @Test
    @DisplayName("a note reading is written in its own lane, whatever the caller calls it")
    void theRowCarriesTheLane() {
        assertThat(guard.reserveNoteRead(athlete, "self-report").refused()).isFalse();

        ArgumentCaptor<AiCall> row = ArgumentCaptor.forClass(AiCall.class);
        verify(calls).save(row.capture());
        assertThat(row.getValue().getFeature()).startsWith(AiBudgetGuard.NOTES_PREFIX);
    }

    @Test
    @DisplayName("the note lane has its own ceiling, and past it nothing is written")
    void theLaneHasACeiling() {
        TestLedger.on(calls).called(athlete, AiBudgetGuard.NOTES_PREFIX + "self-report", 30);

        assertThat(guard.reserveNoteRead(athlete, "self-report").refused()).isTrue();
        verify(calls, never()).save(any());
    }

    @Test
    @DisplayName("below that ceiling the platform ceiling still decides")
    void thePlatformStillApplies() {
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString(), anyString())).thenReturn(2000L);

        assertThat(guard.reserveNoteRead(athlete, "self-report").refused()).isTrue();
    }
}
