package app.myono.service;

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

import app.myono.TestJson;
import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;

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
                    assertThat(merge.pieces()).extracting(MemoryService.Piece::note)
                            .containsExactly("Gonfiore al ginocchio destro risolto.");
                    assertThat(merge.pieces().get(0).fromTheNew()).isTrue();
                    assertThat(merge.replaces()).containsExactly(older.get(0).id());
                });
    }

    /**
     * Una nota per argomento, e ognuna dice da dove viene (09/11, Luca: «spezzettando l'enorme con più dolori e infortuni
     * assieme»): il riordino scriveva una nota sola con ginocchio, soleo, tono e focaccia, datata quella notte.
     */
    @Test
    @DisplayName("una nota per argomento, ognuna con le note da cui viene")
    void onePieceASubject() {
        String reply = "{\"notes\": [{\"note\": \"Dolore al ginocchio destro durante la corsa.\", \"from\": [0, 1]},"
                + " {\"note\": \"Si allena in un'altra palestra.\", \"from\": [2]}], \"replaces\": [1, 2]}";

        assertThat(merger.read(reply, older)).hasValueSatisfying(merge -> {
            assertThat(merge.pieces()).hasSize(2);
            assertThat(merge.pieces().get(0).fromTheNew()).isTrue();
            assertThat(merge.pieces().get(0).fromOlder()).containsExactly(older.get(0).id());
            assertThat(merge.pieces().get(1).fromTheNew()).as("solo da una vecchia").isFalse();
            assertThat(merge.pieces().get(1).fromOlder()).containsExactly(older.get(1).id());
            assertThat(merge.replaces()).containsExactly(older.get(0).id(), older.get(1).id());
        });
        assertThat(merger.read("{\"notes\": [{\"note\": \"Altro.\", \"from\": [5]}], \"replaces\": [1]}", older))
                .as("un numero che non c'e'").isEmpty();
        assertThat(merger.read("{\"notes\": [{\"note\": \"Oggi fa male.\", \"from\": [0]}], \"replaces\": [1]}",
                older)).as("legata a un giorno").isEmpty();
    }

    @Test
    @DisplayName("la divisione di una nota: almeno due pezzi, nessuno legato a un giorno; una cosa sola resta com'e'")
    void aSplit() {
        assertThat(merger.readSplit("{\"notes\": [\"Dolore al ginocchio destro in corsa.\","
                + " \"Preferisce un tono colloquiale.\"]}")).hasValue(
                        List.of("Dolore al ginocchio destro in corsa.", "Preferisce un tono colloquiale."));
        assertThat(merger.readSplit("{\"notes\": []}")).isEmpty();
        assertThat(merger.readSplit("{\"notes\": [\"Una cosa sola.\"]}")).isEmpty();
        assertThat(merger.readSplit("{\"notes\": [\"Oggi il ginocchio.\", \"Il tono.\"]}")).isEmpty();
        assertThat(merger.readSplit("Ho diviso la nota.")).isEmpty();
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

        // Dal 27/11 un no del budget non è «niente da unire»: la nota si salva com'è e la notte la riprende.
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> merger.merge(ChatClient.builder(model).build(), athlete,
                "Nota.", older, NoteMerger.Lane.DAY)).isInstanceOf(MemoryService.NoteMerging.NotNow.class);
        assertThat(merger.merge(ChatClient.builder(model).build(), athlete, "Nota.", List.of(), NoteMerger.Lane.DAY))
                .isEmpty();
        verify(model, never()).call(any(org.springframework.ai.chat.prompt.Prompt.class));
    }

    /**
     * Un no del budget di notte (dal 27/11) non è «niente da unire»: la nota nuova si salva comunque, il posto si libera, e
     * l'atleta torna fra quelli che il riordino riprende ({@link MemoryService.NoteMerging.NotNow}).
     */
    @Test
    @DisplayName("un no del budget di notte, o nessun posto libero: «non ora», e il modello non e' chiamato")
    void aRefusalAtNightIsNothingToMerge() {
        ChatModel model = mock(ChatModel.class);
        when(budget.tryAcquireBatchSlot()).thenReturn(true);
        when(budget.reserveService(any(), anyString()))
                .thenReturn(new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.DAILY_CAP_REACHED, null));
        UUID athlete = UUID.randomUUID();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> merger.merge(ChatClient.builder(model).build(), athlete,
                "Nota.", older, NoteMerger.Lane.NIGHT)).isInstanceOf(MemoryService.NoteMerging.NotNow.class);
        verify(budget).releaseBatchSlot();

        when(budget.tryAcquireBatchSlot()).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> merger.merge(ChatClient.builder(model).build(), athlete,
                "Nota.", older, NoteMerger.Lane.NIGHT)).as("nessun posto libero")
                .isInstanceOf(MemoryService.NoteMerging.NotNow.class);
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
