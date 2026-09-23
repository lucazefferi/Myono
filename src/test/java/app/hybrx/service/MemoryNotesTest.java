package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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

        assertThat(service.editNote(athlete, noteId, "Il ginocchio sta bene ora")).isNull();

        verify(embeddings).embed("Il ginocchio sta bene ora");
        verify(memories).updateContent(eq(noteId), eq(athlete),
                eq("Il ginocchio sta bene ora"), any());
    }

    @Test
    @DisplayName("an edit is scoped to the athlete, so a guessed id changes nothing")
    void editIsScopedToTheAthlete() {
        UUID somebodyElses = UUID.randomUUID();
        when(memories.updateContent(any(), any(), any(), any())).thenReturn(false);

        // No error: there is nothing to tell somebody about an id that is not theirs.
        assertThat(service.editNote(athlete, somebodyElses, "mine now")).isNull();
        verify(memories).updateContent(eq(somebodyElses), eq(athlete), anyString(), any());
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
