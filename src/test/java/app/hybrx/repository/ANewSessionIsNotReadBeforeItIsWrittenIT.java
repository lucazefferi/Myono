package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.UUID;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;

import jakarta.persistence.EntityManagerFactory;

/**
 * Una seduta nuova si scrive senza essere letta prima (scan, giro 3, S-174).
 *
 * <p>{@code PlannedSession} ha l'id assegnato nel costruttore, e per Spring Data un id presente vuol
 * dire «esiste già»: {@code save} faceva {@code merge}, e Hibernate leggeva la riga prima di
 * inserirla - una {@code SELECT} per seduta, circa ottanta aprendo un programma. Qui si contano le
 * istruzioni preparate salvando cinque sedute nuove: cinque inserimenti, nessuna lettura.
 */
@SpringBootTest
@RequiresDocker
class ANewSessionIsNotReadBeforeItIsWrittenIT extends DatabaseIntegrationTestBase {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlannedSessionRepository sessions;
    @Autowired
    private EntityManagerFactory entities;
    @Autowired
    private TransactionTemplate transactions;

    @Test
    @DisplayName("cinque sedute nuove: nessuna SELECT prima degli INSERT")
    void savedWithoutAReadFirst() {
        UUID athlete = ItUsers.insert(jdbc, "sedute-nuove");
        Statistics stats = entities.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();

        transactions.executeWithoutResult(status -> {
            for (int i = 0; i < 5; i++) {
                PlannedSession session = new PlannedSession(athlete);
                session.describe(SportType.RUNNING, LocalDate.now().plusDays(i + 1), null, null, null, null, null);
                sessions.save(session);
            }
        });

        // Una lettura per id che non trova niente non carica un'entità: si contano le istruzioni.
        // Le cinque INSERT stanno in un batch, quindi una sola istruzione preparata.
        assertThat(stats.getEntityInsertCount()).isEqualTo(5);
        assertThat(stats.getPrepareStatementCount())
                .as("istruzioni per salvare cinque sedute nuove: solo il batch delle INSERT")
                .isEqualTo(1);
        stats.setStatisticsEnabled(false);
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }
}
