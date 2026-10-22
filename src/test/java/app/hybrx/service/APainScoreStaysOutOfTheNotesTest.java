package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiMemoryRepository;
import app.hybrx.util.IdGenerator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Un numero del dolore non entra in una nota.</b>
 *
 * <p>Luca, 22/10, con le note di Davide: tre riassunti sullo stesso ginocchio, ognuno con il suo «4/10». Il numero di
 * un dolore è la fotografia di un giorno: il dolore ha la sua tabella, aggiornata ogni volta che l'atleta risponde «come
 * va?», e una nota che lo ricopia lo ripete per mesi anche quando è sceso a 2. Le frasi sono quelle delle sue note.
 */
class APainScoreStaysOutOfTheNotesTest {

    @Test
    @DisplayName("il numero fra parentesi se ne va, la frase resta")
    void inBrackets() {
        assertThat(DurableNote.withoutPainScores("Gonfiore al ginocchio destro risolto, ma restano dolore al "
                + "polpaccio/soleo destro (4/10) e rigidità del ginocchio a fine flessione o estensione (4/10)."))
                .isEqualTo("Gonfiore al ginocchio destro risolto, ma restano dolore al polpaccio/soleo destro e "
                        + "rigidità del ginocchio a fine flessione o estensione.");
    }

    @Test
    @DisplayName("«fino a 4/10», «6 su 10», «a 3/10»: via con la preposizione")
    void inTheSentence() {
        assertThat(DurableNote.withoutPainScores("Fastidio ricorrente al soleo destro durante la corsa, fino a 4/10."))
                .isEqualTo("Fastidio ricorrente al soleo destro durante la corsa.");
        assertThat(DurableNote.withoutPainScores("Riferisce dolore 6 su 10 al ginocchio destro."))
                .isEqualTo("Riferisce dolore al ginocchio destro.");
        assertThat(DurableNote.withoutPainScores("Knee pain at 3/10 when running downhill."))
                .isEqualTo("Knee pain when running downhill.");
    }

    @Test
    @DisplayName("gli altri numeri restano: chili, distanze, frazioni che non sono un dolore")
    void otherNumbersStay() {
        String note = "Vuole perdere 4 kg, corre 10 km e fa 3/4 delle sedute in palestra.";
        assertThat(DurableNote.withoutPainScores(note)).isEqualTo(note);
        assertThat(DurableNote.withoutPainScores(null)).isNull();
    }

    @Test
    @DisplayName("una nota salvata dall'applicazione arriva al database già senza il numero")
    @SuppressWarnings("unchecked")
    void theStoredNoteHasNoScore() {
        AiMemoryRepository memories = mock(AiMemoryRepository.class);
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(new float[1536]);
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        MemoryService memory = new MemoryService(memories, provider, mock(AiBudgetGuard.class), new IdGenerator(), 0.70,
                mock(ApplicationEventPublisher.class));
        UUID athlete = UUID.randomUUID();

        memory.remember(athlete, "Dolore al soleo destro durante la corsa (4/10).", MemorySource.CHAT_SUMMARY);

        verify(memories).save(any(), eq(athlete), eq("Dolore al soleo destro durante la corsa."), any(),
                eq(MemorySource.CHAT_SUMMARY));
    }
}
