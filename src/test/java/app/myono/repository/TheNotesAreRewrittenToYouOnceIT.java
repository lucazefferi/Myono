package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.MemorySource;

/**
 * The once-per-athlete rewrite of the notes to the athlete (V291) on a real PostgreSQL: who is still to do (an open note,
 * not a habit, not marked), the rewording keeps the vector and touches only open notes of that athlete, and a marked
 * athlete is not found again.
 */
@SpringBootTest
@RequiresDocker
class TheNotesAreRewrittenToYouOnceIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AiMemoryRepository memories;

    @Test
    @DisplayName("found once, reworded in place with its vector, and never again once marked")
    void onceAndInPlace() {
        UUID athlete = ItUsers.insert(jdbc, "note-al-tu");
        UUID onlyHabits = ItUsers.insert(jdbc, "note-al-tu-abitudini");
        UUID neighbour = ItUsers.insert(jdbc, "note-al-tu-vicino");
        float[] vector = new float[1536];
        vector[0] = 0.5f;
        UUID note = UUID.randomUUID();
        memories.save(note, athlete, "L'atleta ha dolore al ginocchio destro.", vector, MemorySource.SELF_REPORT);
        memories.upsertHabit(UUID.randomUUID(), onlyHabits, "weight.falling", "Il peso scende.", null);
        UUID theirs = UUID.randomUUID();
        memories.save(theirs, neighbour, "Corre la domenica.", vector, MemorySource.SELF_REPORT);

        assertThat(memories.findAthletesWithNotesNotToYou(100_000)).contains(athlete, neighbour).doesNotContain(onlyHabits);

        jdbc.update("UPDATE users SET account_status = 'SUSPENDED' WHERE id = ?", neighbour);
        assertThat(memories.findAthletesWithNotesNotToYou(100_000)).as("a suspended account's notes stay here")
                .contains(athlete).doesNotContain(neighbour);
        jdbc.update("UPDATE users SET account_status = 'ACTIVE' WHERE id = ?", neighbour);

        assertThat(memories.rewordOpenNote(note, neighbour, "Hai dolore.")).as("not the neighbour's to reword").isFalse();
        assertThat(memories.rewordOpenNote(note, athlete, "Hai dolore al ginocchio destro.")).isTrue();
        assertThat(jdbc.queryForObject("SELECT content FROM ai_memory WHERE id = ?", String.class, note))
                .isEqualTo("Hai dolore al ginocchio destro.");
        assertThat(jdbc.queryForObject("SELECT embedding IS NOT NULL FROM ai_memory WHERE id = ?", Boolean.class, note))
                .as("the vector stays").isTrue();

        memories.markNotesToYou(athlete);
        assertThat(memories.findAthletesWithNotesNotToYou(100_000)).doesNotContain(athlete).contains(neighbour);

        jdbc.update("UPDATE ai_memory SET resolved_at = now() WHERE id = ?", theirs);
        assertThat(memories.rewordOpenNote(theirs, neighbour, "Corri la domenica.")).as("a closed note is not reworded").isFalse();
        assertThat(memories.findAthletesWithNotesNotToYou(100_000)).as("no open note, nothing to do").doesNotContain(neighbour);
    }
}
