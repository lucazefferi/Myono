package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nessun repository legge una colonna con {@code getObject(..., Double.class)}.
 *
 * <p>Il driver di PostgreSQL non converte NUMERIC in Double per quella strada: la home è andata in
 * errore per chiunque avesse un allenamento oggi, e nessuna prova locale poteva vederlo, perché le
 * query vere girano solo con Docker ({@code TheEnergyQueryReadsNumericIT}, in CI). Questa è la
 * guardia che gira dappertutto: un fatto sul sorgente, cercato nel sorgente. Si legge con
 * {@code getBigDecimal} e si converte, come fa {@code ActivityQueryRepository.decimal}.
 */
class NumericIsNotReadAsDoubleTest {

    @Test
    @DisplayName("nessun getObject(..., Double.class) nei repository")
    void noRepositoryReadsADoubleThatWay() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/app/myono/repository"))) {
            files.filter(f -> f.toString().endsWith(".java")).forEach(f -> {
                try {
                    String code = Files.readString(f).replaceAll("(?s)/\\*.*?\\*/", "")
                            .replaceAll("(?m)//.*$", "");
                    assertThat(code).as(f.getFileName().toString())
                            .doesNotContainPattern("getObject\\([^)]*Double\\.class\\)");
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
        }
    }
}
