package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Scan S-054: il lucchetto per atleta dei tetti AI non blocca un thread portante.
 *
 * <p>L'applicazione gira su thread virtuali, e un thread virtuale fermo su una query dentro a un
 * blocco {@code synchronized} tiene occupato il suo portante finche' la query non torna
 * ({@code -Djdk.tracePinnedThreads} lo stampava come {@code reason:MONITOR}). Un fatto sul sorgente -
 * che la parola non ci sia fuori dai commenti - e leggere il sorgente e' il modo giusto di guardarlo.
 *
 * <p><b>Scan S-098</b>: la stessa forma era tornata il giorno stesso in {@code ReadinessController},
 * con la correzione di S-004, dove la prova non guardava. Ora guarda tutto {@code src/main/java}: un
 * monitor intorno a una query non serve da nessuna parte, e dove serve un lucchetto c'e'
 * {@code ReentrantLock}.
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

    /**
     * E ne tiene un numero fisso. Le serrature e il «senza limiti» stavano in due mappe per atleta
     * senza tetto né scadenza: crescevano con ogni atleta visto dall'avvio, cancellati compresi,
     * contro la regola delle cache (scan, giro 3, S-178). Pochi KB a mille atleti, ma una mappa
     * per atleta è la forma che diventa una perdita di memoria. Una serratura non si può togliere
     * mentre qualcuno la tiene, quindi niente cache per quelle: strisce fisse, un atleta in una.
     */
    @Test
    @DisplayName("AiBudgetGuard non tiene una mappa per atleta senza tetto")
    void noMapGrowsWithTheAthletes() throws IOException {
        String code = Files.readString(
                        Path.of("src/main/java/app/hybrx/service/AiBudgetGuard.java"),
                        StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("//[^\n]*", "")
                // L'eccezione, con il nome e il perche'. I posti che ogni atleta tiene (S-216): un
                // atleta esce dalla mappa con il suo ultimo posto, quindi le voci non superano mai i
                // posti in volo, venti. Lo prova a runtime
                // OneAthleteCannotTakeEveryCallSlotTest.aReturnedSlotIsHisAgain.
                .replace("ConcurrentHashMap<UUID, Integer> slotsHeld = new ConcurrentHashMap<>()", "");

        assertThat(code).doesNotContainPattern("Map<UUID,[^>]*>\\s+\\w+\\s*=\\s*new ConcurrentHashMap");
    }

    @Test
    @DisplayName("nessuna classe dell'applicazione usa synchronized")
    void noMonitorAnywhere() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                // Strings first: "/css/**" opens a block comment that is not one (src/test/CLAUDE.md).
                String code = Files.readString(file, StandardCharsets.UTF_8)
                        .replaceAll("\"(?:[^\"\\\\\n]|\\\\.)*\"", "\"\"")
                        .replaceAll("(?s)/\\*.*?\\*/", "")
                        .replaceAll("//[^\n]*", "");
                if (code.matches("(?s).*\\bsynchronized\\b.*")) {
                    found.add(file.toString());
                }
            }
        }
        assertThat(found).as("un synchronized blocca il portante del thread virtuale: usa un ReentrantLock")
                .isEmpty();
    }
}
