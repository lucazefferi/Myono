package app.hybrx.service;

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

import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiMemoryRepository;
import app.hybrx.util.IdGenerator;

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

    @Test
    @DisplayName("un no del budget a meta' della riunione: il riunito resta, e l'atleta non si segna")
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
    /**
     * Una nota che l'atleta ha chiesto di ricordare non si riunisce mai (revisione del 22/10): sono parole sue, la
     * potatura non le tocca, e al loro posto resterebbe un testo del modello che la potatura può cancellare.
     */
    @Test
    @DisplayName("una nota chiesta dall'atleta non viene offerta per la riunione, e non si chiude")
    void aNoteTheAthleteAskedForIsNeverMerged() {
        MemoryEntry asked = note("Non può correre il martedì per lavoro.", MemorySource.CHAT_NOTE);
        neighbours(asked);
        java.util.List<java.util.List<MemoryEntry>> offered = new java.util.ArrayList<>();
        memory.rememberIfNew(athlete, "Il martedì lavora fino a tardi.", MemorySource.SELF_REPORT, (text, near) -> {
            offered.add(near);
            return Optional.of(new MemoryService.Merge("Il martedì non corre: lavora.", List.of(asked.id())));
        });
        assertThat(offered).as("niente da offrire: il modello non e' nemmeno chiamato").isEmpty();
        verify(memories, never()).saveReplacing(any(), any(), any(), any(), any(), any(), any());
    }
}


