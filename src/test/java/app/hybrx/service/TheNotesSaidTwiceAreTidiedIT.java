package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiMemoryRepository;
import app.hybrx.util.IdGenerator;

/**
 * <b>Le note già superate, riunite una volta sola, sul database vero</b> (V219, 08/11; la prima volta V170, 22/10): le
 * coppie vicine le trova pgvector, comprese le note che l'atleta aveva chiesto di ricordare, la nota unita prende il posto
 * di tutte, le riunite si chiudono e non si cancellano, il numero del dolore esce da una nota che resta, e l'atleta è
 * segnato ({@code users.notes_tidied_at}) e non torna nell'elenco. Un account nato dopo la V219 nasce segnato.
 */
@SpringBootTest
@RequiresDocker
class TheNotesSaidTwiceAreTidiedIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiMemoryRepository memories;

    /** Un vettore lungo 1536 che punta quasi tutto su una direzione, e un poco su un'altra. */
    private static float[] towards(int axis, int other, float little) {
        float[] vector = new float[1536];
        vector[axis] = 1f;
        vector[other] = little;
        return vector;
    }

    @Test
    @DisplayName("il ginocchio detto due volte diventa una nota, anche quella chiesta; la palestra resta, il 4/10 se ne va")
    @SuppressWarnings("unchecked")
    void theKneeBecomesOneNote() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "notes-twice");
        UUID born = app.hybrx.ItUsers.insert(jdbc, "notes-born-tidy");
        // Un account di prima della V219: le sue note non sono ancora state riordinate.
        jdbc.update("UPDATE users SET notes_tidied_at = NULL WHERE id = ?", athlete);
        UUID kneeOld = UUID.randomUUID();
        UUID kneeNew = UUID.randomUUID();
        UUID gym = UUID.randomUUID();
        UUID calf = UUID.randomUUID();
        memories.save(kneeOld, athlete, "Dolore al ginocchio destro durante la corsa.", towards(0, 1, 0.1f),
                MemorySource.CHAT_NOTE);
        jdbc.update("UPDATE ai_memory SET created_at = now() - interval '9 days' WHERE id = ?", kneeOld);
        memories.save(kneeNew, athlete, "Gonfiore al ginocchio destro risolto.", towards(0, 1, 0.2f),
                MemorySource.CHAT_SUMMARY);
        jdbc.update("UPDATE ai_memory SET created_at = now() - interval '2 days' WHERE id = ?", kneeNew);
        memories.save(gym, athlete, "Si allena in un'altra palestra.", towards(2, 3, 0f), MemorySource.SELF_REPORT);
        jdbc.update("UPDATE ai_memory SET created_at = now() - interval '5 days' WHERE id = ?", gym);
        memories.save(calf, athlete, "Fastidio al polpaccio sinistro fino a 4/10.", towards(5, 6, 0f),
                MemorySource.SELF_REPORT);
        jdbc.update("UPDATE ai_memory SET created_at = now() - interval '6 days' WHERE id = ?", calf);

        EmbeddingModel model = mock(EmbeddingModel.class);
        when(model.embed(anyString())).thenReturn(towards(0, 1, 0.15f));
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        MemoryService memory = new MemoryService(memories, provider, mock(AiBudgetGuard.class), new IdGenerator(), 0.70,
                mock(ApplicationEventPublisher.class));
        memories.save(UUID.randomUUID(), born, "Corre al mattino presto.", towards(7, 8, 0f), MemorySource.SELF_REPORT);
        assertThat(memory.athletesWithNotesToTidy(100)).contains(athlete)
                .as("un account nato dopo la V219 nasce segnato").doesNotContain(born);

        int written = memory.tidyOnce(athlete, (note, older) -> older.stream()
                .filter(entry -> entry.content().contains("ginocchio"))
                .map(MemoryEntry::id)
                .findFirst()
                .map(id -> new MemoryService.Merge("Gonfiore al ginocchio destro risolto; restava dolore in corsa.",
                        List.of(id))));

        assertThat(written).isEqualTo(1);
        for (UUID closed : List.of(kneeOld, kneeNew)) {
            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT resolved_at IS NOT NULL AS closed, resolved_because FROM ai_memory WHERE id = ?", closed);
            assertThat(row).containsEntry("closed", true).containsEntry("resolved_because", MemoryService.SUPERSEDED);
        }
        assertThat(jdbc.queryForObject("SELECT source FROM ai_memory WHERE user_id = ? AND resolved_at IS NULL "
                + "AND content LIKE 'Gonfiore%'", String.class, athlete))
                .as("al posto di una nota chiesta, la nota unita resta chiesta").isEqualTo(MemorySource.CHAT_NOTE.name());
        assertThat(jdbc.queryForList("SELECT content FROM ai_memory WHERE user_id = ? AND resolved_at IS NULL "
                + "ORDER BY content", String.class, athlete))
                .containsExactly("Fastidio al polpaccio sinistro.", "Gonfiore al ginocchio destro risolto; restava "
                        + "dolore in corsa.", "Si allena in un'altra palestra.");
        assertThat(memory.athletesWithNotesToTidy(100)).doesNotContain(athlete);
        assertThat(memory.tidyOnce(athlete, (note, older) -> Optional.empty())).isZero();
    }
}
