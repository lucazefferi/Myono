package app.hybrx;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Scan S-020: ogni immagine di base del {@code Dockerfile} è fissata per impronta, non solo per nome.
 *
 * <p>Un'etichetta come {@code eclipse-temurin:21-jre-jammy} si può spostare su un contenuto diverso
 * dopo che è stata controllata; un'impronta {@code @sha256:…} no. Un fatto sul file, e leggere il
 * file è il modo giusto di guardarlo: la riga {@code FROM} nuova senza impronta è il difetto che
 * questa prova rifiuta.
 */
class TheImagesArePinnedByDigestTest {

    @Test
    @DisplayName("ogni FROM del Dockerfile porta un'impronta sha256")
    void everyBaseImageHasADigest() throws IOException {
        List<String> from = Files.readAllLines(Path.of("Dockerfile"), StandardCharsets.UTF_8).stream()
                .map(String::strip)
                .filter(line -> line.startsWith("FROM "))
                .toList();

        assertThat(from).isNotEmpty();
        assertThat(from).allMatch(line -> line.matches("FROM \\S+@sha256:[0-9a-f]{64}( AS \\S+)?"),
                "FROM immagine:etichetta@sha256:<64 cifre>");
    }
}
