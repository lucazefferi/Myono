package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Scan S-242: le opzioni della JVM stanno nell'{@code ENTRYPOINT}, non in una variabile d'ambiente.
 *
 * <p>Con {@code ENV JAVA_TOOL_OPTIONS=…} la JVM scrive a ogni avvio «Picked up JAVA_TOOL_OPTIONS» su stderr, e
 * Railway segna stderr come {@code error}: in sette giorni 81 righe ERROR, una per avvio, e sei vere (Strava). Il
 * pannello degli errori era rumore, e un errore vero ci affogava. {@code JDK_JAVA_OPTIONS} stampa anche lui una
 * riga, quindi nessuna delle due. Accanto a {@link TheImagesArePinnedByDigestTest}: un fatto sul {@code Dockerfile},
 * e leggere il file è il modo giusto di guardarlo.
 *
 * <p>E le opzioni sono quelle di prima, una per una: questo cambia come parte la produzione, e un'opzione persa
 * nello spostamento (il {@code -Xmx}, la GC periodica che restituisce l'heap) sarebbe la bolletta o un processo
 * che non muore quando dovrebbe (OPERAZIONI.md, «Memory, and why the JVM has an explicit -Xmx»).
 */
class TheJvmOptionsAreOnTheCommandLineTest {

    /** Le opzioni del 23/09, nell'ordine in cui la JVM le riceve. */
    private static final List<String> OPTIONS = List.of(
            "-Xmx1536m",
            "-XX:+UseG1GC",
            "-XX:G1PeriodicGCInterval=300000",
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=25",
            "-XX:+ExitOnOutOfMemoryError");

    private static String dockerfile() throws IOException {
        return Files.readString(Path.of("Dockerfile"), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("l'ENTRYPOINT porta le opzioni della JVM, e parte dal lanciatore di Spring Boot")
    void theEntrypointCarriesTheOptions() throws IOException {
        Matcher entrypoint = Pattern.compile("(?m)^ENTRYPOINT\\s+\\[(.*)]\\s*$").matcher(dockerfile());
        assertThat(entrypoint.find()).as("un ENTRYPOINT in forma exec, su una riga").isTrue();
        List<String> words = Pattern.compile("\"([^\"]*)\"").matcher(entrypoint.group(1)).results()
                .map(word -> word.group(1)).toList();

        assertThat(words).first().isEqualTo("java");
        assertThat(words).last().isEqualTo("org.springframework.boot.loader.launch.JarLauncher");
        assertThat(words.subList(1, words.size() - 1)).containsExactlyElementsOf(OPTIONS);
    }

    @Test
    @DisplayName("nessuna variabile d'ambiente che la JVM annuncia su stderr")
    void noVariableTheJvmAnnounces() throws IOException {
        List<String> instructions = dockerfile().lines().map(String::strip)
                .filter(line -> !line.startsWith("#")).toList();

        assertThat(instructions).noneMatch(line -> line.contains("JAVA_TOOL_OPTIONS"));
        assertThat(instructions).noneMatch(line -> line.contains("JDK_JAVA_OPTIONS"));
        assertThat(instructions).noneMatch(line -> line.contains("_JAVA_OPTIONS"));
    }
}
