package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il numero di mesi che la pagina promette è quello che il database applica.
 *
 * <p>Due posti per una regola sola: la politica di TimescaleDB in V5 butta i campioni dopo tredici
 * mesi, e la pagina dell'attività dice fino a quando restano. Se uno dei due cambia da solo, la pagina
 * promette una data falsa.
 */
class TheDetailIsKeptThirteenMonthsTest {

    @Test
    @DisplayName("la migrazione e la pagina dicono lo stesso numero di mesi")
    void theMigrationAndThePageAgree() throws IOException {
        String retention = Files.readString(Path.of(
                "src/main/resources/db/migration/V5__telemetry_retention.sql"));

        assertThat(retention).contains("INTERVAL '" + ActivityDetail.TELEMETRY_KEPT_MONTHS + " months'");
    }
}
