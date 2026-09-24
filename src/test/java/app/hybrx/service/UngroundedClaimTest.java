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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiMemoryRepository;
import app.hybrx.util.IdGenerator;
import app.hybrx.util.RateLimiter;

/**
 * The two backstops behind the reported failure: an unsupported claim, and the same claim twice.
 *
 * <p>Both screenshots said the same thing in different words, a day apart, about an athlete who had
 * run on the Sunday and was running again that evening. The grounding gate in {@link HabitEvidence}
 * is the fix; these two are what catches the model when it embroiders anyway, and what stops a memory
 * list filling with paraphrases of one sentence.
 */
class UngroundedClaimTest {

    private static final Path JOB = Path.of("src/main/java/app/hybrx/service/NightlyJobs.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V46__forget_the_invented_habits.sql");

    private final UUID athlete = UUID.randomUUID();
    /** When the stored insight was written - and last touched, since nothing has changed it. */
    private static final Instant NOTED = Instant.now();

    private AiMemoryRepository memories;
    private MemoryService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        memories = mock(AiMemoryRepository.class);
        EmbeddingModel embeddings = mock(EmbeddingModel.class);
        when(embeddings.embed(anyString())).thenReturn(new float[] {0.1f, 0.2f});

        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(embeddings);

        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());

        AiBudgetGuard budget = new AiBudgetGuard(
                mock(app.hybrx.repository.AiCallRepository.class), new RateLimiter(), ids,
                new AiMetrics(new SimpleMeterRegistry()), TestClocks.utc(),
                mock(app.hybrx.repository.UserAccountRepository.class), "", 10, 100, 10, 100, 100, 10, 100, 0, 5, 0, 30);
        service = new MemoryService(memories, provider, budget, ids, 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));
    }

    /**
     * The words that describe a session not happening, in both languages the application speaks.
     *
     * <p>Matched on stems rather than whole words: "salta", "saltare" and "saltate" all begin the
     * same way, and a guard that has to enumerate conjugations is a guard that misses one.
     */
    @Test
    @DisplayName("a sentence about skipped sessions is recognised as one")
    void skippingIsRecognised() {
        assertThat(NightlyJobs.claimsSkipping(
                "Tende a saltare le sessioni di corsa dopo un aumento del volume.")).isTrue();
        assertThat(NightlyJobs.claimsSkipping(
                "Tende a interrompere frequentemente le sessioni di allenamento.")).isTrue();
        assertThat(NightlyJobs.claimsSkipping("Tends to skip the second strength session."))
                .isTrue();
        assertThat(NightlyJobs.claimsSkipping("Often misses the Friday run.")).isTrue();
    }

    /** And an observation about something else is left alone. */
    @Test
    @DisplayName("an observation that says nothing about skipping is not caught")
    void otherObservationsPass() {
        assertThat(NightlyJobs.claimsSkipping("Preferisce le sessioni al mattino.")).isFalse();
        assertThat(NightlyJobs.claimsSkipping("Il volume di corsa cresce da un mese.")).isFalse();
        assertThat(NightlyJobs.claimsSkipping("Running volume has been climbing steadily."))
                .isFalse();
    }

    /**
     * The guard is narrow on purpose, and the source is where that is decided.
     *
     * <p>It only refuses when the evidence contains no adherence line at all. An athlete whose record
     * does show missed sessions can still be told they miss them; one whose record shows a rising
     * volume and nothing else cannot be told anything about skipping — which is precisely the
     * sentence that appeared twice in production.
     */
    @Test
    @DisplayName("skipping is refused only when the evidence covers no adherence at all")
    void theGuardIsConditionalOnTheEvidence() throws IOException {
        assertThat(Files.readString(JOB, StandardCharsets.UTF_8))
                .contains("if (claimsSkipping(written) && !evidence.coversAdherence()) {");
    }

    /**
     * The same claim in different words is not stored twice.
     *
     * <p>A similarity search and not a string comparison, because that is the reported failure: the
     * two notes shared no wording at all. The embedding needed to store the note is the one used to
     * look for the neighbour, so the check costs nothing beyond the write it was going to do anyway.
     */
    @Test
    @DisplayName("an observation that repeats one already stored is dropped")
    void aRepeatIsNotStored() {
        when(memories.findSimilar(eq(athlete), any(), anyDouble(), anyInt()))
                .thenReturn(List.of(new MemoryEntry(
                        UUID.randomUUID(), "Tende a interrompere frequentemente le sessioni.",
                        MemorySource.INSIGHT, NOTED, NOTED, null)));

        assertThat(service.rememberIfNew(
                athlete, "Tende a saltare le sessioni di corsa.", MemorySource.INSIGHT))
                .as("and the reason is named, because a duplicate is the system working and the"
                        + " other reasons nothing gets written are not")
                .isEqualTo(MemoryService.Remembered.ALREADY_SAID);
        verify(memories, never()).save(any(), any(), any(), any(), any());
    }

    /** And a genuinely new observation still gets through. */
    @Test
    @DisplayName("an observation with no near neighbour is stored")
    void somethingNewIsStored() {
        when(memories.findSimilar(eq(athlete), any(), anyDouble(), anyInt())).thenReturn(List.of());

        assertThat(service.rememberIfNew(
                athlete, "Preferisce le sessioni al mattino.", MemorySource.INSIGHT))
                .isEqualTo(MemoryService.Remembered.STORED);
        verify(memories).save(any(), eq(athlete), eq("Preferisce le sessioni al mattino."), any(),
                eq(MemorySource.INSIGHT));
    }

    /**
     * And the observations already written are cleared.
     *
     * <p>Every one of them, unlike the narrower clear-out that preceded it. That fault was visible in
     * the text — a digit, a "questa settimana" — so it could be matched. This one is invisible: the
     * sentence reads perfectly and is simply not grounded in anything, and every insight written
     * before this change was produced the same way, from a list of kilometres. Keeping the ones that
     * happen to sound right is how the wrong ones survive.
     */
    @Test
    @DisplayName("the migration clears the machine's observations, and only those")
    void theInventedNotesAreCleared() throws IOException {
        String migration = Files.readString(MIGRATION, StandardCharsets.UTF_8);

        assertThat(migration).contains("DELETE FROM ai_memory").contains("source = 'INSIGHT'");
        assertThat(migration)
                .as("what the athlete typed is theirs, and a real conversation is a real record")
                .doesNotContain("CHAT_NOTE'")
                .doesNotContain("CHAT_SUMMARY'");
    }
}
