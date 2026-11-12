package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;

/**
 * Una seduta nuova si scrive senza essere letta prima (scan, giro 3, S-174).
 *
 * <p>{@code PlannedSession} ha l'id assegnato nel costruttore, e per Spring Data un id presente vuol
 * dire «esiste già»: {@code save} faceva {@code merge}, e Hibernate leggeva la riga prima di
 * inserirla - una {@code SELECT} per seduta, circa ottanta aprendo un programma. Qui si contano le
 * istruzioni preparate salvando cinque sedute nuove: cinque inserimenti, nessuna lettura.
 *
 * <p><b>Contate sul thread della prova</b> (25/10). Si contavano con le statistiche di Hibernate, che sono di tutta
 * l'applicazione: {@code ImportJobPoller} legge la coda degli import ogni cinque secondi su un altro thread, e quando il suo
 * giro cadeva dentro la transazione della prova le istruzioni erano due - rossa ogni tanto, nella suite completa. Ora le
 * guarda un {@link StatementInspector} che tiene solo quelle del thread che salva.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "app.myono.repository.ANewSessionIsNotReadBeforeItIsWrittenIT$ThisThread")
@RequiresDocker
class ANewSessionIsNotReadBeforeItIsWrittenIT extends DatabaseIntegrationTestBase {

    /** Le istruzioni che Hibernate prepara, solo quelle del thread che le registra; le altre passano senza contarle. */
    public static class ThisThread implements StatementInspector {
        static final ThreadLocal<List<String>> SEEN = new ThreadLocal<>();

        @Override
        public String inspect(String sql) {
            List<String> seen = SEEN.get();
            if (seen != null) {
                seen.add(sql.strip().toLowerCase(java.util.Locale.ROOT));
            }
            return sql;
        }
    }

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlannedSessionRepository sessions;
    @Autowired
    private TransactionTemplate transactions;

    @Test
    @DisplayName("cinque sedute nuove: nessuna SELECT prima degli INSERT")
    void savedWithoutAReadFirst() {
        UUID athlete = ItUsers.insert(jdbc, "sedute-nuove");
        List<String> seen = new ArrayList<>();
        ThisThread.SEEN.set(seen);
        try {
            transactions.executeWithoutResult(status -> {
                for (int i = 0; i < 5; i++) {
                    PlannedSession session = new PlannedSession(athlete);
                    session.describe(SportType.RUNNING, LocalDate.now().plusDays(i + 1), null, null, null, null, null);
                    sessions.save(session);
                }
            });
        } finally {
            ThisThread.SEEN.remove();
        }

        // Una lettura per id che non trova niente non carica un'entità: si contano le istruzioni.
        // Le cinque INSERT stanno in un batch, quindi una sola istruzione preparata.
        assertThat(seen).as("istruzioni per salvare cinque sedute nuove: solo il batch delle INSERT")
                .singleElement().asString().startsWith("insert into planned_sessions");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE user_id = ?", Integer.class, athlete))
                .isEqualTo(5);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }
}
