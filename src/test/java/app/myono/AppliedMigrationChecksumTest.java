package app.myono;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.CRC32;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una migrazione applicata non cambia più, nemmeno in un commento.
 *
 * <p><b>Scan S-029.</b> Questa prova fissava il checksum di due file su centosette, mentre
 * {@code FlywayConfig} faceva {@code repair()} a ogni avvio: una migrazione ritoccata dopo il deploy
 * veniva riallineata in silenzio, non girava in produzione e girava su ogni database nuovo - la CI, un
 * ripristino - e gli schemi divergevano senza che niente lo dicesse. Adesso il registro
 * {@code applied-migration-checksums.txt} ha una riga per ogni migrazione, e il repair all'avvio è
 * spento salvo emergenza.
 *
 * <p>V61 e V62 sono i due valori letti dalla tabella di storia di produzione: il calcolo qui sotto
 * li riproduce, ed è la prova che imita Flyway (CRC32 riga per riga, commenti compresi).
 */
class AppliedMigrationChecksumTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");
    private static final Path LEDGER = Path.of("src/test/resources/applied-migration-checksums.txt");

    @Test
    @DisplayName("ogni migrazione ha la sua riga nel registro, con lo stesso checksum")
    void everyMigrationKeepsItsChecksum() throws IOException {
        Map<String, Integer> ledger = readLedger();
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".sql")).sorted().toList()) {
                String name = file.getFileName().toString();
                int actual = flywayChecksum(file);
                Integer recorded = ledger.get(name);
                if (recorded == null) {
                    problems.add("migrazione nuova: aggiungi al registro la riga «" + name + " "
                            + actual + "»");
                } else if (recorded != actual) {
                    problems.add(name + " è cambiata (registro " + recorded + ", file " + actual
                            + "). Se è già in produzione, rimetti il file com'era e scrivi una"
                            + " migrazione nuova; solo se non ci è mai arrivata, aggiorna la riga");
                }
            }
        }
        assertThat(problems).isEmpty();
    }

    @Test
    @DisplayName("il registro non nomina migrazioni che non esistono più")
    void noMigrationDisappears() throws IOException {
        for (String name : readLedger().keySet()) {
            assertThat(MIGRATIONS.resolve(name))
                    .as("%s è nel registro: una migrazione applicata non si rinomina né si toglie", name)
                    .exists();
        }
    }

    @Test
    @DisplayName("il calcolo è quello di Flyway: V61 e V62 come nella storia di produzione")
    void theChecksumIsFlyways() throws IOException {
        assertThat(flywayChecksum(MIGRATIONS.resolve("V61__daily_check_in.sql"))).isEqualTo(-1627582022);
        assertThat(flywayChecksum(MIGRATIONS.resolve(
                "V62__checkup_feedback_and_memory_timestamps.sql"))).isEqualTo(-1324882332);
    }

    private static Map<String, Integer> readLedger() throws IOException {
        Map<String, Integer> ledger = new LinkedHashMap<>();
        for (String line : Files.readAllLines(LEDGER, UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.trim().split("\\s+");
            ledger.put(parts[0], Integer.parseInt(parts[1]));
        }
        return ledger;
    }

    /** Mirrors Flyway's line-based CRC32 calculation, which includes SQL comments. */
    private static int flywayChecksum(Path file) throws IOException {
        CRC32 checksum = new CRC32();
        try (BufferedReader reader = Files.newBufferedReader(file, UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                checksum.update(line.getBytes(UTF_8));
            }
        }
        return (int) checksum.getValue();
    }
}
