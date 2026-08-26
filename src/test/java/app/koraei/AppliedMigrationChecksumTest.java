package app.koraei;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Map;
import java.util.zip.CRC32;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Protects migrations that have already been recorded in the production Flyway history. */
class AppliedMigrationChecksumTest {

    private static final Map<String, Integer> APPLIED_CHECKSUMS = Map.of(
            "/db/migration/V61__daily_check_in.sql", -1627582022,
            "/db/migration/V62__checkup_feedback_and_memory_timestamps.sql", -1324882332);

    @Test
    @DisplayName("applied Check-up migrations remain byte-for-byte Flyway compatible")
    void appliedCheckUpMigrationsRemainImmutable() throws IOException {
        for (Map.Entry<String, Integer> migration : APPLIED_CHECKSUMS.entrySet()) {
            assertThat(flywayChecksum(migration.getKey()))
                    .as("checksum of already-applied migration %s", migration.getKey())
                    .isEqualTo(migration.getValue());
        }
    }

    /** Mirrors Flyway's line-based CRC32 calculation, which includes SQL comments. */
    private int flywayChecksum(String resourcePath) throws IOException {
        CRC32 checksum = new CRC32();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                requireNonNull(getClass().getResourceAsStream(resourcePath), resourcePath),
                UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                checksum.update(line.getBytes(UTF_8));
            }
        }
        return (int) checksum.getValue();
    }
}
