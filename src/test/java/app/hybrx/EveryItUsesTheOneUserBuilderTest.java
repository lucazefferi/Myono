package app.hybrx;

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
 * Un utente di prova si scrive in un posto solo, {@link ItUsers}.
 *
 * <p>S-002: due prove d'integrazione scrivevano l'utente a mano senza una colonna obbligatoria, e la
 * CI è rimasta rossa per settimane senza che nessuno lo vedesse, perché qui Docker non c'è e le IT si
 * saltano. Questa gira dappertutto: un fatto sul sorgente delle prove.
 */
class EveryItUsesTheOneUserBuilderTest {

    @Test
    @DisplayName("nessuna prova scrive INSERT INTO users fuori da ItUsers")
    void onlyTheBuilderInsertsUsers() throws IOException {
        List<Path> offenders;
        try (Stream<Path> files = Files.walk(Path.of("src/test/java"))) {
            offenders = files.filter(f -> f.toString().endsWith(".java"))
                    .filter(f -> !f.getFileName().toString().equals("ItUsers.java"))
                    .filter(f -> !f.getFileName().toString().equals(
                            "EveryItUsesTheOneUserBuilderTest.java"))
                    .filter(f -> {
                        try {
                            return Files.readString(f, StandardCharsets.UTF_8)
                                    .contains("INSERT INTO users");
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    })
                    .toList();
        }
        assertThat(offenders).as("usa ItUsers.insert: la prossima colonna obbligatoria si aggiunge lì")
                .isEmpty();
    }
}
