package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.model.AiCall;
import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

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
            calls, new RateLimiter(), new IdGenerator(), new AiMetrics(new SimpleMeterRegistry()),
            TestClocks.utc(), mock(UserAccountRepository.class), "",
            10, 25, 16, 5, 25, 16, 5, 2000, 20, 0, 30);

    @Test
    @DisplayName("the athlete's questions are counted without the note readings")
    void theQuestionsDoNotCountTheNotes() {
        guard.checkAllowance(athlete);

        ArgumentCaptor<String> first = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> second = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> third = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> fourth = ArgumentCaptor.forClass(String.class);
        verify(calls).countCappedFor(eq(athlete), any(Instant.class), first.capture(),
                second.capture(), third.capture(), fourth.capture());
        List<String> excluded = new ArrayList<>(List.of(first.getValue(), second.getValue(),
                third.getValue(), fourth.getValue()));
        assertThat(excluded).contains(AiBudgetGuard.NOTES_PREFIX + "%");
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
        when(calls.countWithPrefixFor(eq(athlete), any(Instant.class),
                eq(AiBudgetGuard.NOTES_PREFIX + "%"))).thenReturn(30L);

        assertThat(guard.reserveNoteRead(athlete, "self-report").refused()).isTrue();
        verify(calls, never()).save(any());
    }

    @Test
    @DisplayName("below that ceiling the platform ceiling still decides")
    void thePlatformStillApplies() {
        when(calls.countCappedAcrossAllUsers(any(Instant.class), anyString())).thenReturn(2000L);

        assertThat(guard.reserveNoteRead(athlete, "self-report").refused()).isTrue();
    }
}
