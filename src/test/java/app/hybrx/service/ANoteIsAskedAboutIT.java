package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiMemoryRepository;

/**
 * <b>Le note con la loro data, e la domanda del coach, sul database vero</b> (V224, 09/11): le note che prendono il posto
 * delle vecchie si scrivono con il giorno in cui erano state dette, e la domanda segnata su una nota si legge in attesa,
 * esce con «Fa ancora male» o chiude la nota con «È passato» - solo sulla nota dell'atleta.
 */
@SpringBootTest
@RequiresDocker
class ANoteIsAskedAboutIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AiMemoryRepository memories;

    private static float[] vector(int axis) {
        float[] vector = new float[1536];
        vector[axis] = 1f;
        return vector;
    }

    @Test
    @DisplayName("una nota per argomento con la sua data, e le vecchie chiuse")
    void theDatesAreKept() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "note-dated");
        UUID old = UUID.randomUUID();
        memories.save(old, athlete, "Ginocchio e soleo destro; tono colloquiale.", vector(0), MemorySource.CHAT_NOTE);
        Instant october = Instant.parse("2026-10-27T08:00:00Z");

        memories.saveReplacing(athlete, List.of(
                new AiMemoryRepository.DatedNote(UUID.randomUUID(), "Fastidio al soleo destro.", vector(1),
                        MemorySource.CHAT_NOTE, october),
                new AiMemoryRepository.DatedNote(UUID.randomUUID(), "Preferisce un tono colloquiale.", vector(2),
                        MemorySource.CHAT_NOTE, null)), List.of(old), MemoryService.SPLIT);

        Map<String, Object> calf = jdbc.queryForMap("SELECT created_at, updated_at FROM ai_memory WHERE user_id = ? "
                + "AND content LIKE 'Fastidio%'", athlete);
        assertThat(((java.sql.Timestamp) calf.get("created_at")).toInstant()).isEqualTo(october);
        assertThat(((java.sql.Timestamp) calf.get("updated_at")).toInstant()).isEqualTo(october);
        assertThat(jdbc.queryForObject("SELECT created_at > now() - interval '1 minute' FROM ai_memory WHERE user_id = ? "
                + "AND content LIKE 'Preferisce%'", Boolean.class, athlete)).as("senza data, adesso").isTrue();
        assertThat(jdbc.queryForObject("SELECT resolved_because FROM ai_memory WHERE id = ?", String.class, old))
                .isEqualTo(MemoryService.SPLIT);
    }

    @Test
    @DisplayName("la domanda in attesa, «Fa ancora male» e «È passato»; la nota di un altro non si tocca")
    void theQuestionAndItsAnswers() {
        UUID athlete = app.hybrx.ItUsers.insert(jdbc, "note-asked");
        UUID stranger = app.hybrx.ItUsers.insert(jdbc, "note-asked-other");
        UUID elbow = UUID.randomUUID();
        UUID knee = UUID.randomUUID();
        memories.save(elbow, athlete, "Dolore al gomito destro dopo le partite.", vector(3), MemorySource.SELF_REPORT);
        memories.save(knee, athlete, "Dolore al ginocchio destro in discesa.", vector(4), MemorySource.SELF_REPORT);
        Instant before = Instant.now().minus(1, ChronoUnit.MINUTES);

        assertThat(memories.pendingQuestion(athlete, before)).isEmpty();
        assertThat(memories.ask(elbow, stranger, "Come va il gomito?")).as("la nota di un altro").isFalse();
        assertThat(memories.ask(elbow, athlete, "Come va il gomito, fa ancora male dopo le partite?")).isTrue();
        assertThat(memories.pendingQuestion(athlete, before)).hasValueSatisfying(question -> {
            assertThat(question.noteId()).isEqualTo(elbow);
            assertThat(question.question()).isEqualTo("Come va il gomito, fa ancora male dopo le partite?");
        });
        assertThat(memories.followUps(athlete)).containsOnlyKeys(elbow);
        assertThat(memories.closeAsked(elbow, stranger, MemoryService.PAIN_GONE)).isFalse();

        assertThat(memories.confirm(elbow, athlete)).isTrue();
        assertThat(memories.pendingQuestion(athlete, before)).as("risposta data").isEmpty();
        assertThat(memories.followUps(athlete).get(elbow).at()).as("controllata adesso").isAfter(before);
        assertThat(memories.closeAsked(elbow, athlete, MemoryService.PAIN_GONE)).as("senza domanda in attesa").isFalse();

        memories.ask(knee, athlete, "Come va il ginocchio in discesa?");
        assertThat(memories.closeAsked(knee, athlete, MemoryService.PAIN_GONE)).isTrue();
        assertThat(jdbc.queryForMap("SELECT resolved_at IS NOT NULL AS closed, resolved_because, follow_up_question "
                + "FROM ai_memory WHERE id = ?", knee)).containsEntry("closed", true)
                .containsEntry("resolved_because", MemoryService.PAIN_GONE).containsEntry("follow_up_question", null);
        assertThat(memories.followUps(athlete)).as("solo le aperte").containsOnlyKeys(elbow);
    }
}
