package app.myono;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un dump del database, una chiave o un heap dump lasciati nella radice non entrano con un
 * {@code git add -A}.
 *
 * <p>{@code OPERAZIONI.md} faceva il restore da {@code backup.dump} nella cartella corrente, e il
 * {@code .gitignore} non escludeva né i dump né le chiavi (scan, giro 3, S-181): un dump di
 * produzione è ogni dato sanitario di ogni atleta, e la storia di git è per sempre. Chiesto a git
 * stesso ({@code git check-ignore}), perché è git che decide, non il testo del file - e le
 * migrazioni, che sono {@code .sql}, devono restare dentro.
 */
class ADumpNeverEntersTheRepositoryTest {

    @Test
    @DisplayName("dump, chiavi e heap dump sono ignorati; le migrazioni no")
    void dumpsAndKeysAreIgnored() throws Exception {
        assumeTrue(gitWorks(), "git non c'è: la prova gira dove c'è il repository");
        for (String path : List.of("backup.dump", "hybrx-2026-09-24.dump", "dump.sql", "backup.sql.gz",
                "backups/hybrx.dump", "java_pid1.hprof", "server.pem", "server.key", "keystore.p12",
                "release.jks", "upload.keystore")) {
            assertThat(ignored(path)).as(path + " deve essere ignorato").isTrue();
        }
        assertThat(ignored("src/main/resources/db/migration/V1__init.sql"))
                .as("una migrazione non si ignora").isFalse();
        assertThat(ignored("src/test/resources/account-deletion/one-row-per-table.sql"))
                .as("un fixture delle prove non si ignora").isFalse();
    }

    private static boolean ignored(String path) throws IOException, InterruptedException {
        return run("git", "check-ignore", "-q", "--no-index", path) == 0;
    }

    private static boolean gitWorks() {
        try {
            return run("git", "rev-parse", "--is-inside-work-tree") == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }

    private static int run(String... command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getInputStream().readAllBytes();
        return process.waitFor(20, TimeUnit.SECONDS) ? process.exitValue() : -1;
    }
}
