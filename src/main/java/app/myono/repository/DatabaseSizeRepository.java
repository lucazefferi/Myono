package app.myono.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Quanto occupa il database sul disco (S-008, 14/11): la misura che {@code DiskSpace} confronta con il volume.
 *
 * <p>{@code pg_database_size} conta le tabelle, gli indici, il TOAST e le righe morte che il vacuum non ha ancora reso:
 * cioe' quello che riempie il volume. Non conta il WAL, che sta sullo stesso disco: per questo il blocco scatta
 * all'85% e non al 100%.
 */
@Repository
public class DatabaseSizeRepository {

    private static final String SIZE = "SELECT pg_database_size(current_database())";

    private final JdbcTemplate jdbc;

    public DatabaseSizeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** I byte del database su cui l'applicazione scrive. */
    public long bytes() {
        Long size = jdbc.queryForObject(SIZE, Long.class);
        return size == null ? 0 : size;
    }
}
