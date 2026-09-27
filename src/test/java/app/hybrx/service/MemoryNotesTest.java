package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiMemoryRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.embedding.EmbeddingModel;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.beans.factory.ObjectProvider;

/**
 * Notes the athlete writes and corrects themselves.
 *
 * <p>Three things are worth pinning down. A note is stored as the athlete's own, so it sits outside
 * the pruning that keeps machine-written insights bounded — nothing a person deliberately typed is
 * ever deleted to make room. Editing recomputes the vector along with the text, because the vector
 * is what the coach searches by and a corrected note that still surfaces for the old question is
 * worse than no edit at all. And the write is bounded: it is athlete-initiated, so a loop has to
 * meet a limiter and a ceiling.
 */
class MemoryNotesTest {

    private final UUID athlete = UUID.randomUUID();

    private AiMemoryRepository memories;
    private AiBudgetGuard budget;
    private EmbeddingModel embeddings;
    private ObjectProvider<EmbeddingModel> provider;
    private MemoryService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        memories = mock(AiMemoryRepository.class);
        embeddings = mock(EmbeddingModel.class);
        when(embeddings.embed(anyString())).thenReturn(new float[] {0.1f, 0.2f});

        provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(embeddings);

        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());

        // A real guard rather than a mock, so the tests below measure the allowance that actually
        // runs in production: ten a minute, and the shared daily cap.
        budget = new AiBudgetGuard(mock(app.hybrx.repository.AiCallRepository.class),
                new RateLimiter(), ids, new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), mock(app.hybrx.repository.UserAccountRepository.class), "", 10, 100, 10, 100, 100, 10, 100, 0, 5, 0, 30);
        service = new MemoryService(memories, provider, budget, ids, 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));
    }

    /**
     * A note the chat's tool keeps for the athlete is under the same ceiling as one they type, and is
     * not kept twice (scan, giro 5): the tool, called as the rounds allow, stored thirty in one turn,
     * the same six sentences five times, past the two hundred the notes page stops at.
     */
    @Test
    @DisplayName("the chat's note tool has the ceiling and the duplicate check")
    void theChatToolKeepsNotesLikeTheAthlete() {
        when(memories.countBySourceFor(athlete, MemorySource.CHAT_NOTE)).thenReturn(200);
        assertThat(service.keepChatNote(athlete, "ginocchio destro dolorante")).isFalse();
        verify(memories, never()).save(any(), any(), any(), any(), any());

        when(memories.countBySourceFor(athlete, MemorySource.CHAT_NOTE)).thenReturn(3);
        when(memories.findSimilar(any(), any(), anyDouble(), anyInt()))
                .thenReturn(java.util.List.of(new app.hybrx.dto.MemoryEntry(UUID.randomUUID(),
                        "ginocchio destro dolorante", MemorySource.CHAT_NOTE,
                        java.time.Instant.now(), java.time.Instant.now(), null)));
        assertThat(service.keepChatNote(athlete, "ginocchio destro dolorante"))
                .as("already said: nothing is lost, and nothing is written again").isTrue();
        verify(memories, never()).save(any(), any(), any(), any(), any());
    }

    /**
     * The sentence about their goals is one note, the latest (scan, giro 5).
     *
     * <p>Each «Analizza» with a different sentence added one more, outside every count; and one that
     * a coach's observation already resembled was not kept at all, then lost when the observation was
     * pruned. Now it replaces the one before, and is never judged a duplicate of somebody else's note.
     */
    @Test
    @DisplayName("the goals sentence replaces the previous one and is never a duplicate")
    void theGoalsAreOneNote() throws Exception {
        assertThat(service.rememberGoals(athlete, "  Maratona di Roma a marzo  "))
                .isEqualTo(MemoryService.Remembered.STORED);

        verify(memories).replaceTheOne(any(), eq(athlete), eq("Maratona di Roma a marzo"), any(),
                eq(MemorySource.PROFILE));
        verify(memories, never()).findSimilar(any(), any(), anyDouble(), anyInt());
        // The embedding is a call to the provider: no pooled connection waits on it (giro 6). The
        // delete and the insert are one transaction in the repository, after the call.
        assertThat(MemoryService.class.getMethod("rememberGoals", UUID.class, String.class)
                .isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class))
                .isFalse();
        assertThat(AiMemoryRepository.class.getMethod("replaceTheOne", UUID.class, UUID.class,
                String.class, float[].class, MemorySource.class)
                .isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class))
                .isTrue();
    }

    /**
     * A note the athlete asked to keep is not a duplicate of an observation the application wrote:
     * that one is pruned past three hundred, and the athlete's sentence went with it (giro 6).
     */
    @Test
    @DisplayName("the athlete's note is kept even when a coach's observation says the same")
    void aChatNoteIsNotLostBehindAnObservation() {
        when(memories.countBySourceFor(athlete, MemorySource.CHAT_NOTE)).thenReturn(3);
        when(memories.findSimilar(any(), any(), anyDouble(), anyInt()))
                .thenReturn(java.util.List.of(new app.hybrx.dto.MemoryEntry(UUID.randomUUID(),
                        "tende a sentire il ginocchio destro", MemorySource.INSIGHT,
                        java.time.Instant.now(), java.time.Instant.now(), null)));

        assertThat(service.keepChatNote(athlete, "ginocchio destro dolorante")).isTrue();
        verify(memories).save(any(), eq(athlete), eq("ginocchio destro dolorante"), any(),
                eq(MemorySource.CHAT_NOTE));
    }

    /**
     * Nor of the sentence about the goals: that one is replaced at the next «Analizza», and the note
     * the athlete asked to keep went with it (giro 7).
     */
    @Test
    @DisplayName("the athlete's note is kept even when the goals sentence says the same")
    void aChatNoteIsNotLostBehindTheGoals() {
        when(memories.countBySourceFor(athlete, MemorySource.CHAT_NOTE)).thenReturn(3);
        when(memories.findSimilar(any(), any(), anyDouble(), anyInt()))
                .thenReturn(java.util.List.of(new app.hybrx.dto.MemoryEntry(UUID.randomUUID(),
                        "Maratona di Roma a marzo", MemorySource.PROFILE,
                        java.time.Instant.now(), java.time.Instant.now(), null)));

        assertThat(service.keepChatNote(athlete, "il mio obiettivo è la maratona di Roma a marzo")).isTrue();
        verify(memories).save(any(), eq(athlete), eq("il mio obiettivo è la maratona di Roma a marzo"), any(),
                eq(MemorySource.CHAT_NOTE));
    }

    /**
     * And no note at all is a duplicate of the goals sentence: what the athlete said in the check-up
     * is written by the application, and it went with the goals at the next «Analizza» too (giro 8).
     */
    @Test
    @DisplayName("what the athlete said elsewhere is kept even when the goals sentence says the same")
    void aSelfReportIsNotLostBehindTheGoals() {
        when(memories.findSimilar(any(), any(), anyDouble(), anyInt()))
                .thenReturn(java.util.List.of(new app.hybrx.dto.MemoryEntry(UUID.randomUUID(),
                        "Maratona di Roma a marzo, ginocchio destro operato nel 2023", MemorySource.PROFILE,
                        java.time.Instant.now(), java.time.Instant.now(), null)));

        assertThat(service.rememberIfNew(athlete, "il ginocchio destro operato nel 2023 fa di nuovo male",
                MemorySource.SELF_REPORT)).isEqualTo(MemoryService.Remembered.STORED);
    }

    @Test
    @DisplayName("a note the athlete writes is stored as theirs, not as an observation")
    void storesTheNoteAsTheAthletesOwn() {
        assertThat(service.addNote(athlete, "  Il ginocchio destro fa male sulle scale  ")).isNull();

        ArgumentCaptor<String> content = ArgumentCaptor.forClass(String.class);
        verify(memories).save(any(), eq(athlete), content.capture(), any(),
                eq(MemorySource.CHAT_NOTE));
        // Trimmed, because trailing whitespace from a phone keyboard is not part of the note.
        assertThat(content.getValue()).isEqualTo("Il ginocchio destro fa male sulle scale");
    }

    @Test
    @DisplayName("an empty note is refused before anything is embedded")
    void refusesAnEmptyNote() {
        assertThat(service.addNote(athlete, "   ")).isEqualTo("memory.error.empty");
        assertThat(service.addNote(athlete, null)).isEqualTo("memory.error.empty");

        verify(memories, never()).save(any(), any(), any(), any(), any());
        verify(embeddings, never()).embed(anyString());
    }

    /** Rejected rather than truncated: half a sentence can mean something else entirely. */
    @Test
    @DisplayName("an over-long note is refused, not cut in half")
    void refusesAnOverLongNote() {
        String tooLong = "x".repeat(MemoryService.MAX_CONTENT_LENGTH + 1);

        assertThat(service.addNote(athlete, tooLong)).isEqualTo("memory.error.tooLong");
        verify(memories, never()).save(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("at the ceiling, a note is refused rather than something being deleted")
    void refusesPastTheCeiling() {
        when(memories.countBySourceFor(athlete, MemorySource.CHAT_NOTE)).thenReturn(200);

        assertThat(service.addNote(athlete, "one more")).isEqualTo("memory.error.tooMany");
        verify(memories, never()).save(any(), any(), any(), any(), any());
    }

    /**
     * A loop is what the limiter is for; a person writing notes never reaches it. The limiter is
     * the shared one - a note is an interaction with the model like any other, and counting it
     * anywhere else would be a second number nobody watches.
     */
    @Test
    @DisplayName("a burst of writes meets the same allowance as a burst of questions")
    void throttlesABurst() {
        String lastAnswer = null;
        for (int i = 0; i < 30; i++) {
            lastAnswer = service.addNote(athlete, "note " + i);
        }

        assertThat(lastAnswer).isEqualTo("memory.error.tooFast");
    }

    /**
     * <b>Scan S-116.</b> A note was a check and then a separate write of the ledger row, outside the
     * lock every other caller takes: ten saves in parallel at 24 of 25 all passed, and the ledger had
     * 34 rows. The count here waits a moment, so that without the lock all ten would read 24 before
     * anybody wrote.
     */
    @Test
    @DisplayName("ten notes at once at 24 of 25: one passes, under the athlete's lock")
    void tenNotesAtOnceWriteOneRow() throws Exception {
        java.util.concurrent.atomic.AtomicLong rows = new java.util.concurrent.atomic.AtomicLong(24);
        app.hybrx.repository.AiCallRepository calls = mock(app.hybrx.repository.AiCallRepository.class);
        when(calls.countCappedFor(any(), any())).thenAnswer(call -> {
            Thread.sleep(50);
            return rows.get();
        });
        when(calls.save(any())).thenAnswer(call -> {
            rows.incrementAndGet();
            return call.getArgument(0);
        });
        IdGenerator ids = new IdGenerator();
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), ids,
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(),
                mock(app.hybrx.repository.UserAccountRepository.class), "", 100, 25, 10, 100, 25, 10, 100, 0, 20, 0, 30);
        MemoryService notes = new MemoryService(memories, provider, guard, ids, 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(10);
        try {
            java.util.List<java.util.concurrent.Future<String>> answers = new java.util.ArrayList<>();
            for (int i = 0; i < 10; i++) {
                String text = "nota " + i;
                answers.add(pool.submit(() -> notes.addNote(athlete, text)));
            }
            long saved = 0;
            for (java.util.concurrent.Future<String> answer : answers) {
                saved += answer.get() == null ? 1 : 0;
            }

            assertThat(rows.get()).as("righe nel registro").isEqualTo(25);
            assertThat(saved).as("note salvate").isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    /** And the write lands in the ledger the daily cap counts, not beside it. */
    @Test
    @DisplayName("a note is recorded as an interaction, not as an uncapped extra")
    void countsAgainstTheDailyAllowance() {
        app.hybrx.repository.AiCallRepository calls =
                mock(app.hybrx.repository.AiCallRepository.class);
        AiBudgetGuard counted = new AiBudgetGuard(calls, new RateLimiter(), mock(IdGenerator.class),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), mock(app.hybrx.repository.UserAccountRepository.class), "", 10, 100, 10, 100, 100, 10, 100, 0, 5, 0, 30);
        MemoryService counting = new MemoryService(memories, provider, counted,
                mock(IdGenerator.class), 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));

        assertThat(counting.addNote(athlete, "una nota")).isNull();

        ArgumentCaptor<app.hybrx.model.AiCall> written =
                ArgumentCaptor.forClass(app.hybrx.model.AiCall.class);
        verify(calls).save(written.capture());
        assertThat(written.getValue().getFeature())
                .as("the feature tag must not carry the uncapped prefix")
                .doesNotStartWith(AiBudgetGuard.UNCAPPED_PREFIX);
    }

    /**
     * The important one about editing. The vector is what the coach searches by, so text and vector
     * have to move together — otherwise a corrected note keeps surfacing for the question the
     * original answered and never for the one the correction is about.
     */
    @Test
    @DisplayName("editing rewrites the vector along with the text")
    void editRecomputesTheEmbedding() {
        UUID noteId = UUID.randomUUID();
        when(memories.contentOf(noteId, athlete)).thenReturn(java.util.Optional.of("Il ginocchio fa male"));

        assertThat(service.editNote(athlete, noteId, "Il ginocchio sta bene ora")).isNull();

        verify(embeddings).embed("Il ginocchio sta bene ora");
        verify(memories).updateContent(eq(noteId), eq(athlete),
                eq("Il ginocchio sta bene ora"), any());
    }

    /**
     * An id that is not the athlete's is read as theirs and found missing, before anything is paid: it
     * used to reserve one of the twenty-five and pay an embedding, then change nothing (verifica del
     * server del taglio 7, D2, 27/09).
     */
    @Test
    @DisplayName("an edit is scoped to the athlete: a guessed id changes nothing and pays nothing")
    void editIsScopedToTheAthlete() {
        UUID somebodyElses = UUID.randomUUID();
        app.hybrx.repository.AiCallRepository calls = mock(app.hybrx.repository.AiCallRepository.class);

        // No error: there is nothing to tell somebody about an id that is not theirs.
        assertThat(ledgered(calls).editNote(athlete, somebodyElses, "mine now")).isEqualTo(MemoryService.NO_SUCH_NOTE);
        verify(memories).contentOf(somebodyElses, athlete);
        verify(memories, never()).updateContent(any(), any(), any(), any());
        verify(embeddings, never()).embed(anyString());
        verify(calls, never()).save(any());
    }

    /**
     * «Salva» on a sheet opened to read the note: the same words, and nothing to pay for. The redesign
     * opens the sheet from the whole row, and this paid an embedding and one of the twenty-five (verifica
     * del server del taglio 7, D2, 27/09).
     */
    @Test
    @DisplayName("the same words saved again: «Salvata», and no embedding, no row in the ledger")
    void theSameWordsCostNothing() {
        UUID noteId = UUID.randomUUID();
        when(memories.contentOf(noteId, athlete)).thenReturn(java.util.Optional.of("Il ginocchio fa male "));
        app.hybrx.repository.AiCallRepository calls = mock(app.hybrx.repository.AiCallRepository.class);

        assertThat(ledgered(calls).editNote(athlete, noteId, "  Il ginocchio fa male")).isNull();
        verify(memories, never()).updateContent(any(), any(), any(), any());
        verify(embeddings, never()).embed(anyString());
        verify(calls, never()).save(any());
    }

    /** The service with a ledger the test can read. */
    private MemoryService ledgered(app.hybrx.repository.AiCallRepository calls) {
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), mock(IdGenerator.class),
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(), mock(app.hybrx.repository.UserAccountRepository.class), "", 10, 100, 10, 100, 100, 10, 100, 0, 5, 0, 30);
        return new MemoryService(memories, provider, guard, mock(IdGenerator.class), 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));
    }

    @Test
    @DisplayName("an empty edit is refused, so a note cannot be blanked by accident")
    void refusesAnEmptyEdit() {
        assertThat(service.editNote(athlete, UUID.randomUUID(), "")).isEqualTo("memory.error.empty");
        verify(memories, never()).updateContent(any(), any(), any(), any());
    }

    /** With no embedding model the vector column has nothing to put in it. Say so. */
    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("with no provider the note is refused rather than silently lost")
    void refusesWhenThereIsNoModel() {
        ObjectProvider<EmbeddingModel> none = mock(ObjectProvider.class);
        when(none.getIfAvailable()).thenReturn(null);
        MemoryService offline = new MemoryService(memories, none, budget,
                mock(IdGenerator.class), 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));

        assertThat(offline.addNote(athlete, "something")).isEqualTo("memory.error.unavailable");
        verify(memories, never()).save(any(), any(), any(), any(), any());
    }
}
