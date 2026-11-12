package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Le connessioni dell'applicazione hanno un tempo massimo, e gli errori del database non portano la
 * riga nel log - su un PostgreSQL vero, con la configurazione vera.
 *
 * <p><b>Scan S-135.</b> Nessun tempo massimo: una query dietro un lock teneva una delle dieci
 * connessioni finché voleva. <b>Scan S-136.</b> Il driver scriveva nel messaggio d'errore la riga
 * intera che violava un vincolo, e i messaggi d'errore finiscono nel log.
 */
@SpringBootTest
@RequiresDocker
class TheDatabaseHasTimeLimitsIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private AccountResetRepository reset;

    @Test
    @DisplayName("ogni connessione ha trenta secondi per istruzione, e un minuto di transazione ferma")
    void everyConnectionHasALimit() {
        assertThat(jdbc.queryForObject("SHOW statement_timeout", String.class)).isEqualTo("30s");
        assertThat(jdbc.queryForObject("SHOW idle_in_transaction_session_timeout", String.class)).isEqualTo("1min");
    }

    @Test
    @DisplayName("una cancellazione alza il limite per la sua transazione, e solo per quella")
    void anErasureLiftsItForItsOwnTransaction() {
        String inside = transactions.execute(status -> {
            reset.allowALongErasure();
            return jdbc.queryForObject("SHOW statement_timeout", String.class);
        });

        assertThat(inside).isEqualTo("10min");
        assertThat(jdbc.queryForObject("SHOW statement_timeout", String.class)).isEqualTo("30s");
    }

    @Test
    @DisplayName("un vincolo violato non porta la riga nel messaggio d'errore")
    void aViolatedConstraintDoesNotCarryTheRow() {
        // Bound, as the application binds every value: the statement's own text is in the message
        // by design, and it carries placeholders, not data. A ledger row without its athlete: the
        // violation is the missing user_id, and the row it would print carries the tag.
        Throwable failure = catchThrowable(() -> jdbc.update(
                "INSERT INTO ai_calls (id, feature) VALUES (?, ?)", UUID.randomUUID(), "riga-segreta"));

        assertThat(failure).isNotNull();
        StringBuilder chain = new StringBuilder();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            chain.append(cause.getMessage()).append('\n');
        }
        assertThat(chain.toString()).contains("violates").doesNotContain("riga-segreta");
    }
}
