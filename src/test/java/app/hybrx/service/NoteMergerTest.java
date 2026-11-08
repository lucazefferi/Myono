package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import app.hybrx.TestJson;
import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;

/**
 * <b>Quello che il server tiene della risposta che unisce le note</b> (22/10, {@link NoteMerger}).
 *
 * <p>Il modello decide quali note vecchie parlano della stessa cosa; il server tiene la risposta solo se è un JSON con
 * una nota e numeri fra quelli dati, un testo non legato a un giorno, e che passa il controllo. Ogni altra risposta è
 * «niente da unire»: la nota nuova si salva com'è, e nessuna nota si perde per colpa dell'unione.
 */
class NoteMergerTest {

    private final List<MemoryEntry> older = List.of(
            new MemoryEntry(UUID.randomUUID(), "Dolore al ginocchio destro durante la corsa.", MemorySource.CHAT_SUMMARY,
                    Instant.parse("2026-10-13T08:00:00Z"), null, null, null),
            new MemoryEntry(UUID.randomUUID(), "Si allena in un'altra palestra.", MemorySource.SELF_REPORT,
                    Instant.parse("2026-10-08T08:00:00Z"), null, null, null));
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final NoteMerger merger = new NoteMerger(budget, CoachLanguages.englishSpeaker(), new CoachTopicPolicy(),
            TestJson.mapper());

    @Test
    @DisplayName("una risposta giusta: la nota, e gli id delle vecchie che sostituisce")
    void aGoodAnswer() {
        assertThat(merger.read("```json\n{\"note\": \"Gonfiore al ginocchio destro risolto.\", \"replaces\": [1]}\n```",
                older)).hasValueSatisfying(merge -> {
                    assertThat(merge.note()).isEqualTo("Gonfiore al ginocchio destro risolto.");
                    assertThat(merge.replaces()).containsExactly(older.get(0).id());
                });
    }

    @Test
    @DisplayName("niente da unire, un numero che non c'e', una nota su un giorno, un testo che non e' JSON: niente")
    void anythingElseIsNothing() {
        assertThat(merger.read("{\"note\": null, \"replaces\": []}", older)).isEmpty();
        assertThat(merger.read("{\"note\": \"Altro.\", \"replaces\": [3]}", older)).isEmpty();
        assertThat(merger.read("{\"note\": \"Oggi il ginocchio fa male.\", \"replaces\": [1]}", older)).isEmpty();
        assertThat(merger.read("Ho unito le note.", older)).isEmpty();
        assertThat(merger.read(null, older)).isEmpty();
    }

    @Test
    @DisplayName("le note arrivano numerate, la nuova per prima")
    void theNotesAreNumbered() {
        assertThat(NoteMerger.numbered("Gonfiore risolto.", older))
                .startsWith("NEW NOTE:\nGonfiore risolto.\n\nOLDER NOTES:\n1. Dolore al ginocchio destro")
                .contains("2. Si allena in un'altra palestra.");
    }

    @Test
    @DisplayName("la corsa del budget piena non chiama il modello; senza note vicine non si chiede niente")
    void theBudgetDecides() {
        ChatModel model = mock(ChatModel.class);
        when(budget.reserveNoteRead(any(), anyString())).thenReturn(new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.DAILY_CAP_REACHED, null));
        UUID athlete = UUID.randomUUID();

        assertThat(merger.merge(ChatClient.builder(model).build(), athlete, "Nota.", older, NoteMerger.Lane.DAY))
                .isEmpty();
        assertThat(merger.merge(ChatClient.builder(model).build(), athlete, "Nota.", List.of(), NoteMerger.Lane.DAY))
                .isEmpty();
        verify(model, never()).call(any(org.springframework.ai.chat.prompt.Prompt.class));
    }

    /** Un no del budget di notte è «niente da unire»: la nota nuova si salva comunque, e il posto si libera. */
    @Test
    @DisplayName("un no del budget di notte, o nessun posto libero: «niente da unire», e il modello non e' chiamato")
    void aRefusalAtNightIsNothingToMerge() {
        ChatModel model = mock(ChatModel.class);
        when(budget.tryAcquireBatchSlot()).thenReturn(true);
        when(budget.reserveService(any(), anyString()))
                .thenReturn(new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.DAILY_CAP_REACHED, null));
        UUID athlete = UUID.randomUUID();

        assertThat(merger.merge(ChatClient.builder(model).build(), athlete, "Nota.", older, NoteMerger.Lane.NIGHT))
                .isEmpty();
        verify(budget).releaseBatchSlot();

        when(budget.tryAcquireBatchSlot()).thenReturn(false);
        assertThat(merger.merge(ChatClient.builder(model).build(), athlete, "Nota.", older, NoteMerger.Lane.NIGHT))
                .as("nessun posto libero").isEmpty();
        verify(model, never()).call(any(org.springframework.ai.chat.prompt.Prompt.class));
    }

    /**
     * Un no del budget al riordino delle note già superate (08/11) non è «niente da unire»: segnato, l'atleta non si
     * riguarderebbe più, e le sue note superate resterebbero aperte per sempre.
     */
    @Test
    @DisplayName("un no del budget al riordino di notte, o nessun posto libero: un rifiuto che si vede")
    void aRefusalOfTheTidyIsSeen() {
        ChatModel model = mock(ChatModel.class);
        when(budget.tryAcquireBatchSlot()).thenReturn(true);
        when(budget.reserveService(any(), anyString()))
                .thenReturn(new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.DAILY_CAP_REACHED, null));
        UUID athlete = UUID.randomUUID();

        assertThatThrownBy(() -> merger.merge(ChatClient.builder(model).build(), athlete, "Nota.", older,
                NoteMerger.Lane.TIDY)).isInstanceOf(NoteMerger.Refused.class);
        verify(budget).releaseBatchSlot();

        when(budget.tryAcquireBatchSlot()).thenReturn(false);
        assertThatThrownBy(() -> merger.merge(ChatClient.builder(model).build(), athlete, "Nota.", older,
                NoteMerger.Lane.TIDY)).as("nessun posto libero e' un no anche lui").isInstanceOf(NoteMerger.Refused.class);
        verify(model, never()).call(any(org.springframework.ai.chat.prompt.Prompt.class));
    }

    @Test
    @DisplayName("dal modello alla nota: la chiamata, la risposta letta e il controllo")
    void fromTheModel() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.chat.prompt.ChatOptions.builder().build());
        when(model.call(any(org.springframework.ai.chat.prompt.Prompt.class))).thenReturn(new ChatResponse(List.of(
                new Generation(new AssistantMessage("{\"note\": \"Gonfiore al ginocchio destro risolto; resta dolore "
                        + "al soleo destro.\", \"replaces\": [1]}")))));
        when(budget.reserveNoteRead(any(), anyString())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));

        assertThat(merger.merge(ChatClient.builder(model).build(), UUID.randomUUID(), "Gonfiore risolto.", older,
                NoteMerger.Lane.DAY)).hasValueSatisfying(merge -> assertThat(merge.replaces())
                        .containsExactly(older.get(0).id()));
    }
}
