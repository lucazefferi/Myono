package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;
import app.myono.repository.AiMemoryRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Una nota nuova sullo stesso argomento di una vecchia la sostituisce.</b>
 *
 * <p>Luca, 22/10, con tre riassunti sullo stesso ginocchio di Davide (13, 15 e 20/10): <i>«una nuova osservazione sullo
 * stesso argomento di una precedente deve sostituirla»</i>. Chi decide che due note parlano della stessa cosa, e scrive
 * quella che le unisce, è il modello ({@link NoteMerger}); qui si prova quello che fa il server con la sua risposta: la
 * nota unita al posto della nuova, le vecchie chiuse (in «Non più vere», non cancellate), e niente di cambiato quando il
 * modello dice che non c'è niente da unire.
 */
class ANewNoteReplacesTheOldOnesTest {

    private final UUID athlete = UUID.randomUUID();
    private final MemoryEntry knee = note("Dolore al ginocchio destro durante la corsa.", MemorySource.CHAT_SUMMARY);
    private final MemoryEntry gym = note("Si allena in un'altra palestra senza alcune macchine.", MemorySource.SELF_REPORT);
    private AiMemoryRepository memories;
    private MemoryService memory;

    private static MemoryEntry note(String text, MemorySource source) {
        return new MemoryEntry(UUID.randomUUID(), text, source, Instant.parse("2026-10-13T08:00:00Z"), null, null, null);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        memories = mock(AiMemoryRepository.class);
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(new float[1536]);
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        memory = new MemoryService(memories, provider, mock(AiBudgetGuard.class), new IdGenerator(), 0.70,
                mock(ApplicationEventPublisher.class));
    }

    private void neighbours(MemoryEntry... near) {
        when(memories.findSimilar(eq(athlete), any(), anyDouble(), anyInt())).thenReturn(List.of())
                .thenReturn(List.of(near));
    }

    @Test
    @DisplayName("il modello unisce: si salva la nota unita, e la vecchia si chiude")
    void theMergedNoteTakesThePlace() {
        neighbours(knee, gym);
        String merged = "Gonfiore al ginocchio destro risolto; resta dolore al soleo destro durante la corsa.";

        MemoryService.Remembered result = memory.rememberIfNew(athlete,
                "Gonfiore al ginocchio risolto, resta dolore al soleo destro.", MemorySource.SELF_REPORT,
                (text, near) -> Optional.of(new MemoryService.Merge(merged, List.of(knee.id()))));

        assertThat(result).isEqualTo(MemoryService.Remembered.STORED);
        verify(memories).saveReplacing(any(), eq(athlete), eq(merged), any(), eq(MemorySource.SELF_REPORT),
                eq(List.of(knee.id())), anyString());
        verify(memories, never()).save(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("niente da unire, o una nota vicina che non e' fra quelle date: la nota nuova com'e', nessuna chiusa")
    void nothingToMerge() {
        neighbours(gym);
        memory.rememberIfNew(athlete, "Preferisce escludere il dead bug.", MemorySource.SELF_REPORT,
                (text, near) -> Optional.empty());
        verify(memories).save(any(), eq(athlete), eq("Preferisce escludere il dead bug."), any(),
                eq(MemorySource.SELF_REPORT));

        neighbours(gym);
        memory.rememberIfNew(athlete, "Vuole un tono colloquiale.", MemorySource.SELF_REPORT,
                (text, near) -> Optional.of(new MemoryService.Merge("Altro.", List.of(UUID.randomUUID()))));
        verify(memories).save(any(), eq(athlete), eq("Vuole un tono colloquiale."), any(), eq(MemorySource.SELF_REPORT));
        verify(memories, never()).saveReplacing(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("il riassunto della notte fa lo stesso, e la nota unita perde i numeri del dolore")
    void theNightlySummaryToo() {
        // Il riassunto non cerca i doppioni (non li ha mai cercati): la sola ricerca e' quella delle note vicine.
        when(memories.findSimilar(eq(athlete), any(), anyDouble(), anyInt())).thenReturn(List.of(knee));
        memory.remember(athlete, "Dolore al soleo destro (4/10).", MemorySource.CHAT_SUMMARY,
                (text, near) -> Optional.of(new MemoryService.Merge("Dolore al soleo destro (3/10) durante la corsa.",
                        List.of(knee.id()))));

        verify(memories).saveReplacing(any(), eq(athlete), eq("Dolore al soleo destro durante la corsa."), any(),
                eq(MemorySource.CHAT_SUMMARY), eq(List.of(knee.id())), anyString());
    }

    /**
     * Una nota che l'atleta aveva chiesto di ricordare si sostituisce anche lei (07/11, Luca, con la pagina della
     * memoria: <i>«tiene a memoria delle note vecchissime e superate da altre note o da messaggi miei»</i>). Fino ad
     * allora non era offerta alla riunione (revisione del 22/10), e quello che l'atleta diceva dopo sullo stesso
     * argomento le stava accanto senza chiuderla. Si chiude e non si cancella, come le altre: in «Non più vere», e si
     * riapre. E la nota che la sostituisce resta fuori dalla potatura come lei ({@code CHAT_NOTE}): al posto delle
     * parole dell'atleta non resta un testo che la potatura può cancellare.
     */
    @Test
    @DisplayName("una nota chiesta dall'atleta si offre alla riunione, si chiude, e la nota unita resta fuori dalla potatura")
    void aNoteTheAthleteAskedForIsReplacedToo() {
        MemoryEntry asked = note("Non può correre il martedì per lavoro.", MemorySource.CHAT_NOTE);
        neighbours(asked);
        java.util.List<java.util.List<MemoryEntry>> offered = new java.util.ArrayList<>();
        memory.rememberIfNew(athlete, "Da novembre il martedì è libero e può correre.", MemorySource.SELF_REPORT,
                (text, near) -> {
                    offered.add(near);
                    return Optional.of(new MemoryService.Merge("Da novembre il martedì può correre.",
                            List.of(asked.id())));
                });
        assertThat(offered).as("la nota chiesta e' fra quelle vicine date al modello").containsExactly(List.of(asked));
        verify(memories).saveReplacing(any(), eq(athlete), eq("Da novembre il martedì può correre."), any(),
                eq(MemorySource.CHAT_NOTE), eq(List.of(asked.id())), anyString());
    }

    /**
     * Il riordino di notte delle note già superate (08/11): una nota chiesta dall'atleta superata da una scritta dopo si
     * riunisce come le altre, e la nota unita resta {@link MemorySource#CHAT_NOTE}. Fino al 07/11 il riordino guardava
     * solo le note scritte dall'applicazione, e quelle chieste restavano aperte accanto a quello che l'atleta diceva dopo.
     */
    @Test
    @DisplayName("di notte: la nota chiesta e superata si riunisce, la nota unita resta chiesta, e l'atleta si segna")
    void theNightTidiesAnAskedNoteToo() {
        MemoryEntry asked = note("Non può correre il martedì per lavoro.", MemorySource.CHAT_NOTE);
        MemoryEntry newer = new MemoryEntry(UUID.randomUUID(), "Da novembre il martedì è libero e può correre.",
                MemorySource.SELF_REPORT, Instant.parse("2026-11-02T08:00:00Z"), null, null, null);
        when(memories.openNotesToTidy(eq(athlete), anyInt())).thenReturn(List.of(newer, asked));
        when(memories.nearPairs(eq(athlete), anyDouble())).thenReturn(List.<UUID[]>of(new UUID[] {newer.id(), asked.id()}));

        int written = memory.tidyOnce(athlete, (text, near) -> Optional.of(
                new MemoryService.Merge("Da novembre il martedì può correre.", List.of(asked.id()))));

        assertThat(written).isEqualTo(1);
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<AiMemoryRepository.DatedNote>> saved = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(memories).saveReplacing(eq(athlete), saved.capture(), eq(List.of(asked.id(), newer.id())),
                eq(MemoryService.SUPERSEDED));
        assertThat(saved.getValue()).singleElement().satisfies(note -> {
            assertThat(note.content()).isEqualTo("Da novembre il martedì può correre.");
            assertThat(note.source()).isEqualTo(MemorySource.CHAT_NOTE);
            assertThat(note.said()).as("la data della nota piu' recente, non quella notte").isEqualTo(newer.createdAt());
        });
        verify(memories).markTidied(athlete);
    }

    /**
     * Il riordino di notte divide per argomento, e ogni nota tiene la data di quando è stata detta (09/11). Fino ad allora
     * la nota unita era una sola e di quella notte: «ginocchio e soleo destro [...] tono colloquiale [...] focaccia ai fichi
     * d'India», del 09/11, fatta di note di ottobre, che non invecchiava mai.
     */
    @Test
    @DisplayName("di notte: una nota per argomento, ognuna con la data di quando e' stata detta")
    void theNightKeepsTheDates() {
        MemoryEntry calf = new MemoryEntry(UUID.randomUUID(), "Fastidio al soleo destro quando spinge di mesopiede.",
                MemorySource.CHAT_SUMMARY, Instant.parse("2026-10-27T08:00:00Z"), null, null, null);
        MemoryEntry newer = new MemoryEntry(UUID.randomUUID(), "Gonfiore al ginocchio destro dopo la corsa.",
                MemorySource.SELF_REPORT, Instant.parse("2026-11-05T08:00:00Z"), null, null, null);
        when(memories.openNotesToTidy(eq(athlete), anyInt())).thenReturn(List.of(newer, calf));
        when(memories.nearPairs(eq(athlete), anyDouble())).thenReturn(List.<UUID[]>of(new UUID[] {newer.id(), calf.id()}));

        memory.tidyOnce(athlete, (text, near) -> Optional.of(new MemoryService.Merge(List.of(
                new MemoryService.Piece("Gonfiore al ginocchio destro dopo la corsa.", true, List.of()),
                new MemoryService.Piece("Fastidio al soleo destro quando spinge di mesopiede.", false,
                        List.of(calf.id()))), List.of(calf.id()))));

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<AiMemoryRepository.DatedNote>> saved = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(memories).saveReplacing(eq(athlete), saved.capture(), eq(List.of(calf.id(), newer.id())),
                eq(MemoryService.SUPERSEDED));
        assertThat(saved.getValue()).extracting(AiMemoryRepository.DatedNote::said)
                .containsExactly(newer.createdAt(), calf.createdAt());
    }

    @Test
    @DisplayName("di notte: una nota che mescola due parti del corpo si divide, con la sua data e la sua fonte")
    void theNightSplitsAMixedNote() {
        MemoryEntry mixed = new MemoryEntry(UUID.randomUUID(),
                "Riferisce dolore al ginocchio destro e al soleo destro in corsa; preferisce un tono colloquiale.",
                MemorySource.CHAT_NOTE, Instant.parse("2026-10-20T08:00:00Z"), null, null, null);
        when(memories.openNotesToTidy(eq(athlete), anyInt())).thenReturn(List.of(mixed));
        when(memories.nearPairs(eq(athlete), anyDouble())).thenReturn(List.of());
        MemoryService.NoteMerging merging = new MemoryService.NoteMerging() {
            @Override
            public Optional<MemoryService.Merge> merge(String note, List<MemoryEntry> older) {
                return Optional.empty();
            }

            @Override
            public Optional<List<String>> split(String note) {
                return Optional.of(List.of("Dolore al ginocchio destro in corsa.", "Dolore al soleo destro in corsa.",
                        "Preferisce un tono colloquiale."));
            }
        };

        assertThat(memory.tidyOnce(athlete, merging)).isEqualTo(1);

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<AiMemoryRepository.DatedNote>> saved = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(memories).saveReplacing(eq(athlete), saved.capture(), eq(List.of(mixed.id())), eq(MemoryService.SPLIT));
        assertThat(saved.getValue()).hasSize(3).allSatisfy(note -> {
            assertThat(note.said()).isEqualTo(mixed.createdAt());
            assertThat(note.source()).isEqualTo(MemorySource.CHAT_NOTE);
        });
    }

    @Test
    @DisplayName("si chiede di dividere solo una nota con due parti del corpo, o una lunga con una")
    void whatIsMixed() {
        assertThat(MemoryService.mixed("Dolore al ginocchio destro e al soleo destro in corsa.")).isTrue();
        assertThat(MemoryService.mixed("Dolore al ginocchio destro in discesa.")).isFalse();
        assertThat(MemoryService.mixed("Preferisce un tono colloquiale e diretto.")).isFalse();
    }

    @Test
    @DisplayName("un no del budget a meta' del riordino: il riunito resta, e l'atleta non si segna")
    void aRefusedTidyIsTriedAgain() {
        MemoryEntry newer = new MemoryEntry(UUID.randomUUID(), "Gonfiore al ginocchio destro risolto.",
                MemorySource.CHAT_SUMMARY, Instant.parse("2026-10-20T08:00:00Z"), null, null, null);
        when(memories.openNotesToTidy(eq(athlete), anyInt())).thenReturn(List.of(newer, knee));
        when(memories.nearPairs(eq(athlete), anyDouble())).thenReturn(List.<UUID[]>of(new UUID[] {newer.id(), knee.id()}));

        assertThatThrownBy(() -> memory.tidyOnce(athlete, (text, near) -> {
            throw new NoteMerger.Refused("DAILY_CAP_REACHED");
        })).isInstanceOf(NoteMerger.Refused.class);
        verify(memories, never()).markTidied(athlete);
    }
}
