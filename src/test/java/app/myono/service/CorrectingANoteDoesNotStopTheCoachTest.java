package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import app.myono.model.AiCall;
import app.myono.repository.AiCallMoment;
import app.myono.repository.AiCallRepository;
import app.myono.repository.AiMemoryRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;

/**
 * One athlete correcting a note over and over must not switch the coach off for everybody.
 *
 * <p>Found by the security audit of 25/12: a correction was a row without a lane, so it weighed on the platform's
 * calls like an answer of the coach while costing nothing on the athlete's own spend. A thousand of them, about a
 * hundred minutes, and every athlete was refused.
 */
class CorrectingANoteDoesNotStopTheCoachTest {

    private static final long PLATFORM_CALLS = 20;

    private final UUID athlete = UUID.randomUUID();
    private final UUID somebodyElse = UUID.randomUUID();
    private final UUID noteId = UUID.randomUUID();
    private final List<AiCall> ledger = new ArrayList<>();
    private final AiMemoryRepository memories = mock(AiMemoryRepository.class);
    private final EmbeddingModel model = mock(EmbeddingModel.class);

    private AiCallRepository calls;

    @BeforeEach
    void aLedgerThatCountsLikeTheDatabase() {
        calls = mock(AiCallRepository.class);
        when(calls.save(any(AiCall.class))).thenAnswer(call -> {
            ledger.add(call.getArgument(0));
            return call.getArgument(0);
        });
        when(calls.momentsFor(any(UUID.class), any(Instant.class))).thenAnswer(call -> ledger.stream()
                .filter(row -> call.getArgument(0).equals(ReflectionTestUtils.getField(row, "userId")))
                .map(row -> new AiCallMoment(Instant.now().minusSeconds(1), row.getFeature(), 0L, null, null, null))
                .toList());
        when(calls.countCappedAcrossAllUsers(any(), any(), any())).thenAnswer(call -> ledger.stream()
                .filter(row -> !row.getFeature().startsWith(AiBudgetGuard.UNCAPPED_PREFIX)
                        && !row.getFeature().startsWith(AiBudgetGuard.CHECK_PREFIX))
                .count());
        when(memories.contentOf(noteId, athlete)).thenReturn(Optional.of("Il ginocchio fa male"));
        when(model.embedForResponse(anyList()))
                .thenReturn(new EmbeddingResponse(List.of(new Embedding(new float[] {0.1f, 0.2f}, 0))));
    }

    private AiBudgetGuard guard(int callsPerMinute) {
        return new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(),
                TestPlans.of(mock(UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(100, 16, 5, 0), TestCaps.monthly(calls), callsPerMinute, PLATFORM_CALLS, 20, 0, 30);
    }

    private MemoryService notes(AiBudgetGuard budget) {
        @SuppressWarnings("unchecked")
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        return new MemoryService(memories, provider, budget, new IdGenerator(), 0.70,
                mock(ApplicationEventPublisher.class));
    }

    @Test
    @DisplayName("quaranta correzioni di fila: si fermano al loro tetto, e il coach risponde a tutti")
    void theLoopStopsAtItsOwnCeiling() {
        AiBudgetGuard budget = guard(1000);
        MemoryService notes = notes(budget);

        List<String> answers = new ArrayList<>();
        for (int edit = 1; edit <= 40; edit++) {
            answers.add(notes.editNote(athlete, noteId, "Il ginocchio sta meglio, " + edit));
        }

        int inARow = (int) AllowanceBucket.daily(AiBudgetGuard.EDITED_NOTES_PER_DAY).capacity();
        assertThat(answers.subList(0, inARow)).containsOnlyNulls();
        assertThat(answers.subList(inARow, 40)).containsOnly("memory.error.tooManyEdits");
        verify(model, times(inARow)).embedForResponse(anyList());
        assertThat(ledger).hasSize(inARow).allMatch(row -> row.getFeature().equals(AiBudgetGuard.EDITED_NOTE));
        assertThat(budget.checkAllowance(somebodyElse)).as("il coach per gli altri").isNull();
        assertThat(budget.checkAllowance(athlete)).as("e per chi ha corretto le note").isNull();
    }

    @Test
    @DisplayName("il coach spento per tutti non impedisce di correggere una nota")
    void aFullPlatformDoesNotStopACorrection() {
        for (int i = 0; i < PLATFORM_CALLS; i++) {
            ledger.add(new AiCall(UUID.randomUUID(), somebodyElse, "chat"));
        }
        AiBudgetGuard budget = guard(1000);

        assertThat(budget.checkAllowance(athlete)).isEqualTo(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);
        assertThat(notes(budget).editNote(athlete, noteId, "Il ginocchio sta bene")).isNull();
    }

    @Test
    @DisplayName("il limite al minuto vale ancora per le correzioni")
    void thePaceOfAMinuteStays() {
        MemoryService notes = notes(guard(2));

        assertThat(notes.editNote(athlete, noteId, "uno")).isNull();
        assertThat(notes.editNote(athlete, noteId, "due")).isNull();
        assertThat(notes.editNote(athlete, noteId, "tre")).isEqualTo("memory.error.tooFast");
        assertThat(ledger).hasSize(2);
    }
}
