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
    private UUID otherUserId;

    @AfterEach
    void cleanUp() {
        if (testUserId != null) {
            users.deleteById(testUserId);
        }
        if (otherUserId != null) {
            users.deleteById(otherUserId);
        }
    }

    /**
     * A correction reads the note first, on PostgreSQL, for its athlete only (verifica del server del taglio
     * 7, D2, 27/09): the same words cost no embedding, and another athlete's note is not there - it changes
     * nothing and costs nothing, where it used to reserve one of the twenty-five and pay an embedding.
     */
    @Test
    @DisplayName("a correction reads the note for its athlete: the same words and a stranger's note pay nothing")
    void aCorrectionReadsTheNoteFirst() throws Exception {
        testUserId = UUID.randomUUID();
        otherUserId = UUID.randomUUID();
        for (UUID id : new UUID[] {testUserId, otherUserId}) {
            users.saveAndFlush(new UserAccount(id, "memory-edit-" + id + "@example.test",
                    "{bcrypt}$2a$10$012345678901234567890123456789012345678901234567890123", "Memory edit",
                    Instant.parse("2026-01-01T00:00:00Z")));
        }
        UUID mine = UUID.randomUUID();
        UUID theirs = UUID.randomUUID();
        memories.save(mine, testUserId, "Il ginocchio fa male sulle scale", new float[1536],
                app.hybrx.model.MemorySource.CHAT_NOTE);
        memories.save(theirs, otherUserId, "Corre al mattino", new float[1536], app.hybrx.model.MemorySource.CHAT_NOTE);

        assertThat(memories.contentOf(mine, testUserId)).contains("Il ginocchio fa male sulle scale");
        assertThat(memories.contentOf(theirs, testUserId)).as("another athlete's note is not there").isEmpty();
        assertThat(memories.contentOf(UUID.randomUUID(), testUserId)).isEmpty();

        EmbeddingModel embedding = mock(EmbeddingModel.class);
        when(embedding.embed(anyString())).thenReturn(new float[1536]);
        @SuppressWarnings("unchecked")
        ObjectProvider<EmbeddingModel> embeddingProvider = mock(ObjectProvider.class);
        when(embeddingProvider.getIfAvailable()).thenReturn(embedding);
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        MemoryService memory = new MemoryService(memories, embeddingProvider, budget, mock(IdGenerator.class), 0.70,
                mock(org.springframework.context.ApplicationEventPublisher.class));
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(testUserId, "memory-edit@example.test", "Memory edit",
                Role.USER));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new MemoryController(memory, currentUser,
                mock(PhotoReadingService.class),
                new app.hybrx.controller.PhotoUploadLimit(new app.hybrx.util.RateLimiter(), 1000),
                new app.hybrx.controller.PhotoIntake())).build();

        mvc.perform(post("/memory/" + mine).param("content", " Il ginocchio fa male sulle scale "))
                .andExpect(redirectedUrl("/memory#nota-" + mine))
                .andExpect(flash().attribute("successKey", "memory.saved"));
        mvc.perform(post("/memory/" + theirs).param("content", "Mia adesso"))
                .andExpect(redirectedUrl("/memory"));

        org.mockito.Mockito.verifyNoInteractions(embedding, budget);
        assertThat(jdbc.queryForObject("SELECT content FROM ai_memory WHERE id = ?", String.class, theirs))
                .isEqualTo("Corre al mattino");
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
