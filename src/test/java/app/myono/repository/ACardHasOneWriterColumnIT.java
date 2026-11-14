package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * <b>Dopo V230 una scheda dice chi l'ha scritta in una colonna sola, {@code myono_wrote}</b> (14/11, il secondo rilascio di
 * V229): la colonna di prima, il trigger che le teneva in pari e la sua funzione non ci sono più. La prova chiede al catalogo
 * del database ogni colonna «…_wrote» delle due tabelle, così non deve scrivere il nome che se n'è andato.
 */
@SpringBootTest
@RequiresDocker
class ACardHasOneWriterColumnIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("training_plans e macro_cycle_cards hanno solo myono_wrote, e nessun trigger la copia più")
    void oneColumnAndNoCopy() {
        for (String table : new String[] {"training_plans", "macro_cycle_cards"}) {
            assertThat(jdbc.queryForList("""
                    SELECT column_name FROM information_schema.columns
                     WHERE table_schema = current_schema() AND table_name = ? AND column_name LIKE '%\\_wrote'
                    """, String.class, table)).as(table).containsExactly("myono_wrote");
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_proc WHERE proname = 'keep_who_wrote_in_step'",
                Integer.class)).as("la funzione del trigger").isZero();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM pg_trigger WHERE tgname IN ('training_plans_who_wrote', 'macro_cycle_cards_who_wrote')
                """, Integer.class)).as("i due trigger").isZero();
    }
}
