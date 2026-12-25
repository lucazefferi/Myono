package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.model.ChatMessage;
import app.myono.model.MemorySource;
import app.myono.repository.ChatMessageRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.data.domain.Pageable;

/**
 * Compaction, and above all the order it happens in.
 *
 * <p>Summarise, store, verify, delete. Every test here that matters is about the failure half of
 * that sentence: if the note does not get written, the messages must still be there tomorrow. The
 * opposite mistake — deleting first — is the one recorded in V5 about the telemetry rollup, where
 * the replacement is never written, the original is gone, and nobody finds out for months.
 */
class ChatCompactionServiceTest {

    private static final UUID USER = UUID.randomUUID();

    private final ChatMessageRepository messages = mock(ChatMessageRepository.class);
    private final MemoryService memory = mock(MemoryService.class);
    private final ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);

    private ChatCompactionService service;

    @BeforeEach
    void setUp() {
        service = new ChatCompactionService(messages, memory, budget, CoachLanguages.englishSpeaker(), new CoachTopicPolicy(),
                org.mockito.Mockito.mock(NoteMerger.class));
        // The summary is a billed call and now goes through the ledger; allowed unless a test
        // says otherwise.
        // Concessa, e con l'id della riga che il chiamante usa per registrare quanto e' costata.
        when(budget.reserveService(any(), anyString()))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        // Compaction now takes a batch slot before it reserves budget, so the nightly work counts
        // against the same concurrency ceiling as everything else. Granted here; a test of its own
        // covers what happens when it is refused.
        when(budget.tryAcquireBatchSlot()).thenReturn(true);
        when(memory.remember(any(), anyString(), any(), any())).thenReturn(true);
    }

    /** Answers the model gives, or the exception it throws instead. */
    private void modelReplies(String answer) {
        when(client.prompt().system(anyString()).user(anyString()).call().chatResponse()
                .getResult().getOutput().getText()).thenReturn(answer);
    }

    private void modelFails() {
        when(client.prompt().system(anyString()).user(anyString()).call().chatResponse()
                .getResult().getOutput().getText())
                .thenThrow(new IllegalStateException("provider down"));
    }

    private void athleteHas(int storedMessages) {
        // Built before the stubbing below, not inside it: creating and stubbing a mock while
        // another when(...) is still open is the classic Mockito trap, and it fails with
        // "unfinished stubbing" pointing at the wrong line.
        List<ChatMessage> oldest = List.of(message("hello"), message("hi"));

        when(messages.countByUserId(USER)).thenReturn((long) storedMessages);
        when(messages.findByUserIdOrderByCreatedAt(eq(USER), any(Pageable.class)))
                .thenReturn(oldest);
    }

    private static ChatMessage message(String content) {
        ChatMessage stored = mock(ChatMessage.class);
        when(stored.getContent()).thenReturn(content);
        return stored;
    }

    @Test
    @DisplayName("an athlete below the threshold is left alone entirely")
    void shortHistoryIsUntouched() {
        when(messages.countByUserId(USER)).thenReturn(40L);

        assertThat(service.compact(client, USER)).isZero();
        verify(messages, never()).deleteAllInBatch(any());
        verify(memory, never()).remember(any(), anyString(), any());
    }

    /** The coach alone wrote, and «Analisi e referti» was switched off since: the model refuses an empty text (25/12). */
    @Test
    @DisplayName("messages all left out by the switched-off consent go without a note, and without asking the model")
    void nothingLeftToRead() {
        athleteHas(150);
        ReportFacts papers = mock(ReportFacts.class);
        when(papers.offSince(USER)).thenReturn(java.util.Optional.of(java.time.Instant.now()));
        when(client.prompt().system(anyString()).user("")).thenThrow(new IllegalArgumentException("text cannot be empty"));
        ChatCompactionService withPapers = new ChatCompactionService(messages, memory, budget,
                CoachLanguages.englishSpeaker(), new CoachTopicPolicy(), mock(NoteMerger.class), null, papers);

        assertThat(withPapers.compact(client, USER)).isEqualTo(2);

        verify(memory, never()).remember(any(), anyString(), any(), any());
        verify(messages).deleteAllInBatch(any());
    }

    @Test
    @DisplayName("a long history becomes a note, and only then is deleted")
    void longHistoryIsCompacted() {
        athleteHas(150);
        modelReplies("Recovering from Achilles tendinopathy since March; prefers morning sessions.");

        assertThat(service.compact(client, USER)).isEqualTo(2);

        ArgumentCaptor<String> note = ArgumentCaptor.forClass(String.class);
        verify(memory).remember(eq(USER), note.capture(), eq(MemorySource.CHAT_SUMMARY), any());
        assertThat(note.getValue()).contains("Achilles");
        verify(messages).deleteAllInBatch(any());
    }

    /**
     * The one that matters. A provider outage must not cost the athlete their conversation: with
     * nothing written, nothing may be deleted, and tomorrow's run tries the same messages again.
     */
    @Test
    @DisplayName("nothing is deleted when the model cannot be reached")
    void modelFailureDeletesNothing() {
        athleteHas(150);
        modelFails();

        assertThat(service.compact(client, USER)).isZero();
        verify(messages, never()).deleteAllInBatch(any());
    }

    @Test
    @DisplayName("nothing is deleted when the note is rejected by memory")
    void rejectedNoteDeletesNothing() {
        athleteHas(150);
        modelReplies("A perfectly good summary");
        when(memory.remember(any(), anyString(), any(), any())).thenReturn(false);

        assertThat(service.compact(client, USER)).isZero();
        verify(messages, never()).deleteAllInBatch(any());
    }

    @Test
    @DisplayName("an empty answer counts as a failure, not as an empty note")
    void blankAnswerDeletesNothing() {
        athleteHas(150);
        modelReplies("   ");

        assertThat(service.compact(client, USER)).isZero();
        verify(messages, never()).deleteAllInBatch(any());
    }

    /**
     * Small talk is a real outcome, and different from a failure: there is genuinely nothing worth
     * keeping, so the messages go without a note rather than being kept for ever.
     */
    @Test
    @DisplayName("a transcript with nothing durable is deleted without storing a note")
    void nothingDurableStillCompacts() {
        athleteHas(150);
        modelReplies("NOTHING");

        assertThat(service.compact(client, USER)).isEqualTo(2);
        verify(memory, never()).remember(any(), anyString(), any());
        verify(messages).deleteAllInBatch(any());
    }

    /**
     * MemoryService rejects anything over its length limit. An over-long answer left unchecked
     * would mean the messages are never deleted and the model is asked again every night — a
     * quiet, recurring bill for nothing.
     */
    @Test
    @DisplayName("an over-long answer is truncated rather than rejected for ever")
    void longAnswerIsTruncated() {
        athleteHas(150);
        modelReplies("x".repeat(900));

        assertThat(service.compact(client, USER)).isEqualTo(2);

        ArgumentCaptor<String> note = ArgumentCaptor.forClass(String.class);
        verify(memory).remember(eq(USER), note.capture(), eq(MemorySource.CHAT_SUMMARY), any());
        assertThat(note.getValue().length()).isLessThanOrEqualTo(480);
    }

    /**
     * No batch slot, no call — and nothing lost.
     *
     * <p>Compaction now takes one of the shared concurrency slots, through the small batch quota, so
     * the nightly work counts against the same ceiling as everybody else. When it cannot get one the
     * right answer is to do nothing at all: the messages stay where they are and the next run picks
     * them up. What must not happen is spending the athlete's budget, or deleting a transcript, for
     * a summary that was never written.
     */
    @Test
    @DisplayName("without a batch slot nothing is called, spent or deleted")
    void noBatchSlotMeansNoWork() {
        when(budget.tryAcquireBatchSlot()).thenReturn(false);
        athleteHas(40);

        assertThat(service.compact(client, USER)).isZero();

        verify(budget, never()).reserveService(any(), anyString());
        verify(messages, never()).deleteAllInBatch(any());
        verify(memory, never()).remember(any(), anyString(), any());
    }

    /**
     * Scan S-089: the backlog of a heavy chat user used to go to the model in one prompt - 5,000
     * messages were ten million characters, past any context window, so the summary failed and
     * nothing was ever deleted again. One night takes a slice the model can read.
     */
    @Test
    @DisplayName("a backlog of thousands is compacted a slice at a time")
    void aLongBacklogGoesASliceAtATime() {
        List<ChatMessage> backlog = new java.util.ArrayList<>();
        for (int i = 0; i < 400; i++) {
            backlog.add(message("x".repeat(2_000)));
        }
        ArgumentCaptor<Pageable> asked = ArgumentCaptor.forClass(Pageable.class);
        when(messages.countByUserId(USER)).thenReturn(5_000L);
        when(messages.findByUserIdOrderByCreatedAt(eq(USER), asked.capture())).thenAnswer(call -> {
            Pageable page = call.getArgument(1);
            return backlog.subList(0, Math.min(page.getPageSize(), backlog.size()));
        });
        modelReplies("Prefers morning sessions.");

        int replaced = service.compact(client, USER);

        assertThat(asked.getValue().getPageSize()).isLessThanOrEqualTo(ChatCompactionService.MOST_PER_RUN);
        assertThat(replaced).isPositive();
        assertThat(replaced * 2_000).isLessThanOrEqualTo(ChatCompactionService.MOST_CHARACTERS_PER_RUN);
    }

    /**
     * Scan S-107: il riassunto diventava una nota senza passare dal controllo, e la cronologia che
     * riassume comprende risposte di prima che ogni risposta fosse controllata - la dieta del 23/09
     * fra queste. La nota trattenuta non si salva; i messaggi se ne vanno lo stesso, o la stessa
     * chiamata si pagherebbe, trattenuta di nuovo, ogni notte.
     */
    @Test
    @DisplayName("a summary the check withholds is not stored, and the messages still go")
    void aWithheldSummaryIsNotKept() {
        athleteHas(150);
        modelReplies("Segue il piano da 2000 kcal scritto dal coach: colazione yogurt greco, pranzo"
                + " riso e pollo, cena salmone; per il ginocchio prende l'Oki prima di correre.");

        int replaced = service.compact(client, USER);

        verify(memory, never()).remember(any(), anyString(), any());
        verify(messages).deleteAllInBatch(any());
        assertThat(replaced).isEqualTo(2);
    }

    /** The note is read on the notes page and by every coach: the boundary is in its prompt. */
    @Test
    @DisplayName("the summary is written under the health boundary")
    void theSummaryKeepsTheHealthBoundary() {
        athleteHas(150);
        modelReplies("Ginocchio destro: fastidio sotto carico, gestito riducendo gli squat.");

        service.compact(client, USER);

        verify(client.prompt()).system(org.mockito.ArgumentMatchers.<String>argThat(
                prompt -> prompt.endsWith(SecureCoachPrompt.HEALTH_BOUNDARY)));
    }

    /**
     * Le gare e gli obiettivi stanno nelle loro pagine, e il riassunto non li ricopia (02/11).
     *
     * <p>Il prompt chiedeva di tenere «goals and races with their dates»: un «sotto i 48 alla 10 km» passava dalla chat
     * alle note senza data, e il giorno dopo la gara il coach lo leggeva come un obiettivo ancora davanti. Luca: <i>«non
     * ha senso che ne parli oggi come se fosse un obiettivo futuro»</i>.
     */
    @Test
    @DisplayName("the summary does not keep races or goals: they live in a place of their own")
    void theSummaryLeavesRacesAndGoalsWhereTheyLive() {
        athleteHas(150);
        modelReplies("Lavora su turni, la mattina presto non può allenarsi.");

        service.compact(client, USER);

        // Con argThat e non con un captor: anche lo stub di modelReplies chiama system(""), e il captor lo conterebbe.
        verify(client.prompt()).system(org.mockito.ArgumentMatchers.<String>argThat(prompt -> prompt.contains(
                "Leave out too what the app keeps in a place of its own")));
        verify(client.prompt(), never()).system(org.mockito.ArgumentMatchers.<String>argThat(
                prompt -> prompt.toLowerCase(java.util.Locale.ROOT).contains("races with their dates")));
    }
}
