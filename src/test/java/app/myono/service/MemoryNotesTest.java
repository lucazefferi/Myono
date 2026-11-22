package app.myono.service;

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

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;
import app.myono.repository.AiMemoryRepository;
import app.myono.security.AdminAccounts;
import app.myono.util.IdGenerator;
import app.myono.util.RateLimiter;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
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
        when(embeddings.embedForResponse(org.mockito.ArgumentMatchers.anyList())).thenReturn(embedded(7));

        provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(embeddings);

        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());

        // A real guard rather than a mock, so the tests below measure the allowance that actually
        // runs in production: ten a minute, and the shared daily cap.
        budget = new AiBudgetGuard(mock(app.myono.repository.AiCallRepository.class),
                new RateLimiter(), ids, TestClocks.utc(), TestPlans.of(mock(app.myono.repository.UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(100, 10, 100, 0), TestCaps.monthly(mock(app.myono.repository.AiCallRepository.class)),
                10, 0, 5, 0, 30);
        service = new MemoryService(memories, provider, budget, ids, 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));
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
     * And no note at all is a duplicate of the goals sentence: what the athlete said in the check-up
     * is written by the application, and it went with the goals at the next «Analizza» too (giro 8).
     */
    @Test
    @DisplayName("what the athlete said elsewhere is kept even when the goals sentence says the same")
    void aSelfReportIsNotLostBehindTheGoals() {
        when(memories.findSimilar(any(), any(), anyDouble(), anyInt()))
                .thenReturn(java.util.List.of(new app.myono.dto.MemoryEntry(UUID.randomUUID(),
                        "Maratona di Roma a marzo, ginocchio destro operato nel 2023", MemorySource.PROFILE,
                        java.time.Instant.now(), java.time.Instant.now(), null)));

        assertThat(service.rememberIfNew(athlete, "il ginocchio destro operato nel 2023 fa di nuovo male",
                MemorySource.SELF_REPORT)).isEqualTo(MemoryService.Remembered.STORED);
    }

    /** Rejected rather than truncated: half a sentence can mean something else entirely. */
    /** And the write lands in the ledger the daily cap counts, not beside it. */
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

        verify(embeddings).embedForResponse(List.of("Il ginocchio sta bene ora"));
        verify(memories).updateContent(eq(noteId), eq(athlete),
                eq("Il ginocchio sta bene ora"), any());
    }

    /** Un embedding con i token che il fornitore dice, come li scrive OpenAI. */
    private static org.springframework.ai.embedding.EmbeddingResponse embedded(int promptTokens) {
        return new org.springframework.ai.embedding.EmbeddingResponse(
                List.of(new org.springframework.ai.embedding.Embedding(new float[] {0.1f, 0.2f}, 0)),
                new org.springframework.ai.embedding.EmbeddingResponseMetadata("text-embedding-3-small",
                        new org.springframework.ai.chat.metadata.DefaultUsage(promptTokens, 0)));
    }

    /**
     * La riga {@code note} di una nota corretta scrive i token del suo embedding (revisione del 22/11): prima restava
     * senza, pesava la stima di una domanda mentre era in volo, e poi niente sui tetti.
     */
    @Test
    @DisplayName("una nota corretta scrive sulla sua riga i token dell'embedding")
    void anEditedNoteWritesItsTokens() {
        app.myono.repository.AiCallRepository calls = mock(app.myono.repository.AiCallRepository.class);
        UUID noteId = UUID.randomUUID();
        when(memories.contentOf(noteId, athlete)).thenReturn(java.util.Optional.of("Il ginocchio fa male"));

        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), new IdGenerator(), TestClocks.utc(),
                TestPlans.of(mock(app.myono.repository.UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(100, 10, 100, 0), TestCaps.monthly(calls), 10, 0, 5, 0, 30);
        MemoryService edits = new MemoryService(memories, provider, guard, new IdGenerator(), 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));

        assertThat(edits.editNote(athlete, noteId, "Il ginocchio sta bene ora")).isNull();

        verify(calls).save(any(app.myono.model.AiCall.class));
        verify(calls).recordSpend(org.mockito.ArgumentMatchers.notNull(), eq(7), eq(0),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull());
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
        app.myono.repository.AiCallRepository calls = mock(app.myono.repository.AiCallRepository.class);

        // No error: there is nothing to tell somebody about an id that is not theirs.
        assertThat(ledgered(calls).editNote(athlete, somebodyElses, "mine now")).isEqualTo(MemoryService.NO_SUCH_NOTE);
        verify(memories).contentOf(somebodyElses, athlete);
        verify(memories, never()).updateContent(any(), any(), any(), any());
        verify(embeddings, never()).embed(anyString());
        verify(embeddings, never()).embedForResponse(org.mockito.ArgumentMatchers.anyList());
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
        app.myono.repository.AiCallRepository calls = mock(app.myono.repository.AiCallRepository.class);

        assertThat(ledgered(calls).editNote(athlete, noteId, "  Il ginocchio fa male")).isNull();
        verify(memories, never()).updateContent(any(), any(), any(), any());
        verify(embeddings, never()).embed(anyString());
        verify(embeddings, never()).embedForResponse(org.mockito.ArgumentMatchers.anyList());
        verify(calls, never()).save(any());
    }

    /** The service with a ledger the test can read. */
    private MemoryService ledgered(app.myono.repository.AiCallRepository calls) {
        AiBudgetGuard guard = new AiBudgetGuard(calls, new RateLimiter(), mock(IdGenerator.class),
                TestClocks.utc(), TestPlans.of(mock(app.myono.repository.UserAccountRepository.class), AdminAccounts.none()),
                TestCaps.same(100, 10, 100, 0), TestCaps.monthly(calls),
                10, 0, 5, 0, 30);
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

    /**
     * Le tre righe «recenti» che ogni ricerca del coach porta con se' sono le aperte: una messa da parte
     * con «Non e' cosi'», o chiusa, tornava al modello da searchTrainingMemory (analisi del 03/10).
     */
    @Test
    @DisplayName("la ricerca del coach porta le recenti aperte, mai una messa da parte o chiusa")
    void recallCarriesOnlyOpenRecent() {
        MemoryEntry open = new MemoryEntry(UUID.randomUUID(), "Corre al mattino", MemorySource.INSIGHT,
                Instant.now(), Instant.now(), null, null);
        when(memories.findOpen(eq(athlete), anyInt())).thenReturn(List.of(open));

        assertThat(service.recall(athlete, "mattino")).containsExactly(open);
        verify(memories, never()).findAll(any(), anyInt());
    }
}
