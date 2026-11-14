package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni serie secondo per secondo entra da una porta sola, {@link TelemetryIntake}.
 *
 * <p>Le regole della porta - dentro all'allenamento, al più tremilaseicento punti, niente valori
 * impossibili, una serie sola per allenamento - valgono solo se nessuno scrive i campioni passando di
 * lato. Il 25/09 c'erano il {@code .FIT} e una fonte esterna; domani il telefono (<i>«predisponi il codice in modo
 * che in futuro [...] importeremo quanti più dati possibili anche tramite Apple e Google»</i>), e la
 * strada più corta per chi lo scriverà è chiamare lo scrittore dei campioni direttamente. Questa prova
 * la chiude: {@code TelemetryBatchWriter} lo nomina solo la porta.
 */
class EverySeriesComesThroughTheIntakeTest {

    private static final Path MAIN = Path.of("src/main/java");

    @Test
    @DisplayName("lo scrittore dei campioni lo usa solo l'ingresso delle serie")
    void onlyTheIntakeWritesSamples() throws IOException {
        List<String> aside;
        try (Stream<Path> files = Files.walk(MAIN)) {
            aside = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !file.endsWith("TelemetryIntake.java")
                            && !file.endsWith("TelemetryBatchWriter.java"))
                    .filter(file -> mentionsTheWriter(file))
                    .map(file -> MAIN.relativize(file).toString())
                    .toList();
        }
        assertThat(aside).as("scrivono campioni senza passare da TelemetryIntake").isEmpty();
    }

    /** Il nome nel codice, non in un commento che spiega perché non ci deve stare. */
    private static boolean mentionsTheWriter(Path file) {
        try {
            String code = Files.readString(file, StandardCharsets.UTF_8)
                    .replaceAll("(?s)/\\*.*?\\*/", "")
                    .replaceAll("//[^\\n]*", "");
            return code.matches("(?s).*\\bTelemetryBatchWriter\\b.*");
        } catch (IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
    }
}
