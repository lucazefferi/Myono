package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.event.NoteToRemember;
import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiMemoryRepository;
import app.hybrx.util.IdGenerator;

/**
 * Il tetto delle note da un modulo, contato sul registro vero (scan S-097, riaperta al giro 3).
 *
 * <p>Lo stesso ciclo di {@link TheNotesFromAFormHaveACeilingTest} - una data corretta quaranta volte -
 * con il tetto, il registro e la tabella delle note di PostgreSQL: il secchio della corsia letto dal registro
 * vero, la riga contata dalla query vera. Ogni correzione è un testo diverso, quindi
 * nessuna si ferma sul controllo dei doppioni: si ferma sul tetto, o non si ferma.
 */
@SpringBootTest
@RequiresDocker
class TheNotesFromAFormHaveACeilingIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiMemoryRepository memories;
    @Autowired private AiBudgetGuard budget;

    @Test
    @DisplayName("quaranta correzioni di una data: il tetto di embedding, di righe nel registro e di note")
    void aDateEditedInALoopStopsAtTheCeiling() {
        UUID athlete = ItUsers.insert(jdbc, "form-notes");
        AtomicInteger embedded = new AtomicInteger();
        Random directions = new Random(97);
        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenAnswer(call -> {
            embedded.incrementAndGet();
            float[] vector = new float[1536];
            for (int i = 0; i < vector.length; i++) {
                vector[i] = directions.nextFloat() - 0.5f;
            }
            return vector;
        });
        @SuppressWarnings("unchecked")
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        MemoryService memory = new MemoryService(memories, provider, budget, new IdGenerator(), 0.70,
                mock(ApplicationEventPublisher.class));

        for (int edit = 1; edit <= 40; edit++) {
            memory.onNoteToRemember(new NoteToRemember(athlete, "HYROX Milano, correzione " + edit,
                    MemorySource.SELF_REPORT));
        }

        // Il tetto è il secchio della corsia (04/11, AllowanceBucket): quelle che tiene di fila, non le trenta del giorno.
        int ceiling = (int) AllowanceBucket.daily(AiBudgetGuard.FORM_NOTES_PER_DAY).capacity();
        assertThat(embedded.get()).as("embedding chiesti al fornitore").isEqualTo(ceiling);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM ai_calls WHERE user_id = ? AND feature LIKE 'embed:%'",
                Integer.class, athlete)).as("una riga del registro per embedding").isEqualTo(ceiling);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM ai_memory WHERE user_id = ?", Integer.class, athlete))
                .as("note scritte").isEqualTo(ceiling);
    }
}
