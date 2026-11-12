package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import java.time.Instant;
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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.controller.MemoryController;
import app.myono.model.Role;
import app.myono.model.UserAccount;
import app.myono.repository.AiMemoryRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.util.IdGenerator;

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
                app.myono.model.MemorySource.CHAT_NOTE);
        memories.save(theirs, otherUserId, "Corre al mattino", new float[1536], app.myono.model.MemorySource.CHAT_NOTE);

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
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new MemoryController(memory, currentUser)).build();

        mvc.perform(post("/memory/" + mine).param("content", " Il ginocchio fa male sulle scale "))
                .andExpect(redirectedUrl("/memory#nota-" + mine))
                .andExpect(flash().attribute("successKey", "memory.saved"));
        mvc.perform(post("/memory/" + theirs).param("content", "Mia adesso"))
                .andExpect(redirectedUrl("/memory"));

        org.mockito.Mockito.verifyNoInteractions(embedding, budget);
        assertThat(jdbc.queryForObject("SELECT content FROM ai_memory WHERE id = ?", String.class, theirs))
                .isEqualTo("Corre al mattino");
    }

}
