package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Scan S-054: il lucchetto per atleta dei tetti AI non blocca un thread portante.
 *
 * <p>L'applicazione gira su thread virtuali, e un thread virtuale fermo su una query dentro a un
 * blocco {@code synchronized} tiene occupato il suo portante finche' la query non torna
 * ({@code -Djdk.tracePinnedThreads} lo stampava come {@code reason:MONITOR}). Un fatto sul sorgente -
 * che la parola non ci sia fuori dai commenti - e leggere il sorgente e' il modo giusto di guardarlo.
 */
class TheBudgetLockDoesNotPinTest {

    @Test
    @DisplayName("AiBudgetGuard non usa synchronized, usa un ReentrantLock")
    void noMonitorAroundTheLedger() throws IOException {
        String code = Files.readString(
                        Path.of("src/main/java/app/hybrx/service/AiBudgetGuard.java"),
                        StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("//[^\n]*", "");

        assertThat(code).doesNotContain("synchronized").contains("ReentrantLock");
    }
}
