package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.controller.MemoryController;
import app.hybrx.model.Role;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.AiMemoryRepository;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.util.IdGenerator;

/** End-to-end persistence contract for the permanent-note form, excluding authentication itself. */
@SpringBootTest
@RequiresDocker
class MemoryPersistenceFlowIT extends DatabaseIntegrationTestBase {

    @Autowired
    private AiMemoryRepository memories;

    @Autowired
    private UserAccountRepository users;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID testUserId;

    @AfterEach
    void cleanUp() {
        if (testUserId != null) {
            users.deleteById(testUserId);
        }
    }

    @Test
    @DisplayName("POST /memory persists one tenant-scoped note with reliable timestamps")
    void uiControllerServiceAndDatabaseStayConnected() throws Exception {
        testUserId = UUID.randomUUID();
        UUID noteId = UUID.randomUUID();
        String marker = "memory-flow-" + UUID.randomUUID();
        users.saveAndFlush(new UserAccount(
                testUserId,
                "memory-flow-" + testUserId + "@example.test",
                "{bcrypt}$2a$10$012345678901234567890123456789012345678901234567890123",
                "Memory flow",
                Instant.parse("2026-01-01T00:00:00Z")));

        EmbeddingModel embedding = mock(EmbeddingModel.class);
        when(embedding.embed(anyString())).thenReturn(new float[1536]);

        @SuppressWarnings("unchecked")
        ObjectProvider<EmbeddingModel> embeddingProvider = mock(ObjectProvider.class);
        when(embeddingProvider.getIfAvailable()).thenReturn(embedding);

        // Una nota passa dal tetto delle interazioni come un passo solo, riservato (scan S-116): un
        // mock senza risposta a reserve() e' un budget che non risponde, e l'IT si fermava li'.
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.reserve(any(), anyString()))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenReturn(noteId);

        MemoryService memory = new MemoryService(
                memories,
                embeddingProvider,
                budget,
                ids,
                0.70,
                org.mockito.Mockito.mock(org.springframework.context.ApplicationEventPublisher.class));
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(
                testUserId,
                "memory-flow@example.test",
                "Memory flow",
                Role.USER));

        MemoryController controller = new MemoryController(
                memory,
                currentUser,
                mock(PhotoReadingService.class),
                // Generoso: questo test riguarda la persistenza delle note, non il tetto.
                new app.hybrx.controller.PhotoUploadLimit(new app.hybrx.util.RateLimiter(), 1000),
                new app.hybrx.controller.PhotoIntake());
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

        mvc.perform(post("/memory")
                        .param("content", marker)
                        .param("userId", UUID.randomUUID().toString()))
                .andExpect(status().is3xxRedirection())
                // The page lands on the note just written, the last row (taglio 7, 26/09: the list reads
                // oldest first, and it used to open at the top).
                .andExpect(redirectedUrl("/memory#nota-ultima"))
                .andExpect(flash().attribute("successKey", "memory.added"));

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT user_id, content, created_at, updated_at
                FROM ai_memory
                WHERE id = ?
                """, noteId);

        assertThat(row.get("user_id")).isEqualTo(testUserId);
        assertThat(row.get("content")).isEqualTo(marker);
        assertThat(row.get("created_at")).isNotNull();
        assertThat(row.get("updated_at")).isNotNull();
    }
}
