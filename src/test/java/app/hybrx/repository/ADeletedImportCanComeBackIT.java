package app.hybrx.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;

/**
 * Un {@code .FIT} la cui attività è stata cancellata si può caricare di nuovo.
 *
 * <p>Giro 3 dello scan (C-3). La chiave {@code (user_id, file_sha256)} impedisce di importare due
 * volte lo stesso file, e deve impedire esattamente quello. Cancellata la corsa, il job restava
 * {@code COMPLETED} con l'attività a null, e ricaricando lo stesso file l'atleta leggeva
 * «duplicato»: per sempre, per una corsa che non esisteva più. Come un tentativo fallito (S-005), un
 * job che non tiene più niente non ha niente da proteggere.
 */
@SpringBootTest
@RequiresDocker
class ADeletedImportCanComeBackIT extends DatabaseIntegrationTestBase {

    private static final String HASH = "a".repeat(64);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ImportJobRepository jobs;

    @Test
    @DisplayName("cancellata la corsa, lo stesso file non è più un doppione; con la corsa, sì")
    void aDeletedRunCanBeUploadedAgain() {
        UUID athlete = ItUsers.insert(jdbc, "fit-again");
        UUID run = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type)
                VALUES (?, ?, 'FIT', ?, now(), 'RUNNING')
                """, run, athlete, HASH);
        jdbc.update("""
                INSERT INTO import_jobs (id, user_id, original_filename, stored_path, file_sha256,
                                         status, activity_id)
                VALUES (?, ?, 'corsa.fit', 'x', ?, 'COMPLETED', ?)
                """, UUID.randomUUID(), athlete, HASH, run);

        jobs.forgetWhatKeptNothing(athlete, HASH);
        assertThat(jobs.existsByUserIdAndFileSha256(athlete, HASH)).as("la corsa c'è: doppione").isTrue();

        jdbc.update("DELETE FROM activities WHERE id = ?", run);
        jobs.forgetWhatKeptNothing(athlete, HASH);
        assertThat(jobs.existsByUserIdAndFileSha256(athlete, HASH)).as("la corsa non c'è più").isFalse();
    }
}
