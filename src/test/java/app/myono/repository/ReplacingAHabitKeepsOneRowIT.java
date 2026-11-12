package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;

/**
 * Un'abitudine ha una chiave: una riga per atleta, sostituita quando cambia, tolta quando cade.
 *
 * <p>Su un PostgreSQL vero, perché la garanzia è l'indice parziale di V129 e l'{@code ON CONFLICT}
 * che lo usa. Tre notti: la prima scrive due abitudini; la seconda ripete le stesse frasi e non tocca
 * niente - nemmeno {@code updated_at}, che il trigger aggiornerebbe, e che l'impronta dei riquadri
 * della home legge; la terza porta una frase cambiata e una chiave in meno, e la riga orfana se ne
 * va. Una riga vecchia senza chiave, com'erano le abitudini del modello prima del 03/10, cade la
 * prima notte. L'atleta accanto non vede niente di tutto questo.
 */
@SpringBootTest
@RequiresDocker
class ReplacingAHabitKeepsOneRowIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AiMemoryRepository memories;

    @Test
    @DisplayName("stessa chiave tre notti: una riga, ferma finche' la frase non cambia, via quando la chiave cade")
    void oneRowPerKey() {
        UUID athlete = ItUsers.insert(jdbc, "abitudini-chiave");
        UUID neighbour = ItUsers.insert(jdbc, "abitudini-vicino");
        // La forma vecchia: un'abitudine del modello, senza chiave e con il suo vettore.
        float[] vector = new float[1536];
        memories.save(UUID.randomUUID(), athlete, "Tende a saltare la seconda palestra.", vector,
                app.myono.model.MemorySource.INSIGHT);
        memories.save(UUID.randomUUID(), neighbour, "Il vicino corre la domenica.", vector,
                app.myono.model.MemorySource.INSIGHT);

        // Notte 1.
        assertThat(memories.upsertHabit(UUID.randomUUID(), athlete, "adherence.running.all", "Fa tutte le corse.", "12 su 12")).isEqualTo(1);
        assertThat(memories.upsertHabit(UUID.randomUUID(), athlete, "weight.falling", "Il peso scende.", "12 su 12")).isEqualTo(1);
        assertThat(memories.deleteHabitsNotIn(athlete, Set.of("adherence.running.all", "weight.falling"), 28))
                .as("la riga vecchia senza chiave cade").isEqualTo(1);
        Timestamp touched = jdbc.queryForObject(
                "SELECT updated_at FROM ai_memory WHERE user_id = ? AND habit_key = 'weight.falling'",
                Timestamp.class, athlete);

        // Notte 2: le stesse frasi. Niente si muove.
        assertThat(memories.upsertHabit(UUID.randomUUID(), athlete, "adherence.running.all", "Fa tutte le corse.", "12 su 12")).isZero();
        assertThat(memories.upsertHabit(UUID.randomUUID(), athlete, "weight.falling", "Il peso scende.", "12 su 12")).isZero();
        assertThat(memories.deleteHabitsNotIn(athlete, Set.of("adherence.running.all", "weight.falling"), 28)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT updated_at FROM ai_memory WHERE user_id = ? AND habit_key = 'weight.falling'",
                Timestamp.class, athlete)).isEqualTo(touched);

        // Notte 3: una frase cambia, una chiave cade.
        assertThat(memories.upsertHabit(UUID.randomUUID(), athlete, "weight.falling", "Il peso scende da settimane.", "12 su 12")).isEqualTo(1);
        assertThat(memories.deleteHabitsNotIn(athlete, Set.of("weight.falling"), 28)).isEqualTo(1);

        Map<String, Object> left = jdbc.queryForMap(
                "SELECT content, habit_key, embedding FROM ai_memory WHERE user_id = ? AND source = 'INSIGHT'", athlete);
        assertThat(left.get("content")).isEqualTo("Il peso scende da settimane.");
        assertThat(left.get("habit_key")).isEqualTo("weight.falling");
        assertThat(left.get("embedding")).as("un'abitudine a chiave non ha un vettore").isNull();
        assertThat(memories.findHabitKeys(athlete)).containsExactly("weight.falling");

        // «Non e' cosi'»: resta, resta aggiornata, e non e' fra le aperte.
        UUID row = jdbc.queryForObject("SELECT id FROM ai_memory WHERE user_id = ? AND habit_key = 'weight.falling'",
                UUID.class, athlete);
        assertThat(memories.hideHabit(row, athlete)).isTrue();
        assertThat(memories.findOpen(athlete, 50)).isEmpty();
        assertThat(memories.findHabitKeys(athlete)).isEmpty();
        assertThat(memories.findAll(athlete, 50)).singleElement().satisfies(entry -> assertThat(entry.isHidden()).isTrue());
        // E resta anche se la chiave cade: «Non e' cosi'» sopravvive a un'abitudine che va e viene
        // al confine di una soglia (analisi del 03/10).
        assertThat(memories.deleteHabitsNotIn(athlete, Set.of(), 28)).as("una messa da parte non cade subito").isZero();
        assertThat(memories.unhideHabit(row, athlete)).isTrue();
        assertThat(memories.findOpen(athlete, 50)).hasSize(1);

        // E non si riscrive, nemmeno dal suo proprietario: le query della correzione sono per le sole note.
        assertThat(memories.contentOf(row, athlete)).as("la correzione non la legge").isEmpty();
        assertThat(memories.updateContent(row, athlete, "Il peso sale.", vector)).as("ne' la scrive").isFalse();
        assertThat(jdbc.queryForObject("SELECT content FROM ai_memory WHERE id = ?", String.class, row))
                .isEqualTo("Il peso scende da settimane.");

        // La potatura delle righe generate non tocca le abitudini: hanno il loro tetto, venti, e la loro notte.
        assertThat(memories.pruneOldestGenerated(athlete, 0)).as("potare non tocca un'abitudine").isZero();
        assertThat(memories.findHabitKeys(athlete)).containsExactly("weight.falling");

        // Ma se sparisce dai dati per un mese dopo il «Non e' cosi'», cade; e quando torna vera torna
        // visibile, riga nuova (Luca, 03/10: «devono poter tornare se tornano vere»).
        assertThat(memories.hideHabit(row, athlete)).isTrue();
        jdbc.update("UPDATE ai_memory SET hidden_at = now() - interval '29 days' WHERE id = ?", row);
        assertThat(memories.deleteHabitsNotIn(athlete, Set.of(), 28)).as("nascosta da un mese e caduta: via").isEqualTo(1);
        assertThat(memories.upsertHabit(UUID.randomUUID(), athlete, "weight.falling", "Il peso scende.", "12 su 12")).isEqualTo(1);
        assertThat(memories.findOpen(athlete, 50)).as("tornata vera, tornata visibile").hasSize(1);

        // I numeri cambiano, la frase no: la riga si aggiorna (e' una scrittura), e il dettaglio si legge.
        assertThat(memories.upsertHabit(UUID.randomUUID(), athlete, "weight.falling", "Il peso scende.", "1,4 kg in 3 settimane"))
                .as("il dettaglio che cambia e' una riga scritta").isEqualTo(1);
        assertThat(memories.findOpen(athlete, 50)).singleElement()
                .satisfies(entry -> assertThat(entry.habitDetail()).isEqualTo("1,4 kg in 3 settimane"));

        assertThat(memories.findAll(neighbour, 50)).as("il vicino ha ancora la sua").hasSize(1);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, neighbour);
    }
}
