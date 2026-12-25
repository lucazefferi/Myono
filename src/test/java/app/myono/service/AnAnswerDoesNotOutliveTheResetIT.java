package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.MemorySource;

/**
 * An answer of the model asked for before «Ricomincia da zero» is not used after it (25/12, audit F-04). The reset emptied
 * the notes, and a call still in flight then wrote one from the words just erased, in the account that had started over.
 */
@SpringBootTest
@RequiresDocker
class AnAnswerDoesNotOutliveTheResetIT extends DatabaseIntegrationTestBase {

    private static final String PASSWORD = "Allenamento-di-prova-2";
    private static final String NOTE = "Lavori su turni e ti alleni la mattina presto.";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiBudgetGuard budget;
    @Autowired private MemoryService memory;
    @Autowired private GdprService gdpr;
    @Autowired private PasswordEncoder passwords;
    @MockitoBean private EmbeddingModel embeddings;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = ItUsers.insert(jdbc, "risposta-dopo-reset");
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?", passwords.encode(PASSWORD), athlete);
        when(embeddings.embed(anyString())).thenReturn(vector());
    }

    @Test
    @DisplayName("la risposta chiesta prima dell'azzeramento si rifiuta, con la spesa scritta; quella chiesta dopo passa")
    void theAnswerIsRefused() {
        UUID before = budget.recordCall(athlete, "chat");
        budget.recordSpend(before, answer());

        startOver();

        assertThatThrownBy(() -> budget.recordSpend(before, answer())).isInstanceOf(AiBudgetGuard.StartedOver.class);
        UUID after = budget.recordCall(athlete, "chat");
        budget.recordSpend(after, answer());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_calls WHERE user_id = ?", Integer.class, athlete))
                .as("il registro della spesa resta").isEqualTo(2);
    }

    @Test
    @DisplayName("una nota che si stava salvando durante l'azzeramento non resta; la prossima sì")
    void theNoteIsNotSaved() {
        when(embeddings.embed(anyString())).thenAnswer(call -> {
            startOver();
            return vector();
        });

        assertThat(memory.rememberIfNew(athlete, NOTE, MemorySource.SELF_REPORT))
                .isEqualTo(MemoryService.Remembered.WRITE_FAILED);
        assertThat(memory.rememberGoals(athlete, NOTE)).isEqualTo(MemoryService.Remembered.WRITE_FAILED);
        assertThat(memory.remember(athlete, NOTE, MemorySource.CHAT_SUMMARY)).isFalse();
        assertThat(notes()).isZero();

        org.mockito.Mockito.doReturn(vector()).when(embeddings).embed(anyString());
        assertThat(memory.rememberIfNew(athlete, NOTE, MemorySource.SELF_REPORT)).isEqualTo(MemoryService.Remembered.STORED);
        assertThat(notes()).isOne();
    }

    /** The merge is a call of its own, and a failed one saves the note as it is: not when it fails for the reset. */
    @Test
    @DisplayName("l'azzeramento durante l'unione con le vecchie: la nota non si salva nemmeno da sola")
    void theMergeDoesNotSaveIt() {
        assertThat(memory.remember(athlete, NOTE, MemorySource.SELF_REPORT)).isTrue();
        MemoryService.NoteMerging merging = (note, older) -> {
            UUID call = budget.recordCall(athlete, "note-merge");
            startOver();
            budget.recordSpend(call, answer());
            return Optional.empty();
        };

        assertThat(memory.remember(athlete, NOTE, MemorySource.CHAT_SUMMARY, merging)).isFalse();
        assertThat(notes()).isZero();
    }

    private void startOver() {
        assertThat(gdpr.resetRecordedData(athlete, PASSWORD)).isTrue();
    }

    private int notes() {
        return jdbc.queryForObject("SELECT count(*) FROM ai_memory WHERE user_id = ?", Integer.class, athlete);
    }

    private static ChatResponse answer() {
        return new ChatResponse(List.of(new Generation(new AssistantMessage("Va bene."))));
    }

    private static float[] vector() {
        float[] vector = new float[1536];
        vector[0] = 1;
        return vector;
    }
}
