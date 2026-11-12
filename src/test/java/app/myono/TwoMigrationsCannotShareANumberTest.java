package app.myono;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Due migrazioni con lo stesso numero, e l'applicazione non parte affatto.
 *
 * <p>Non è una tabella sbagliata: Flyway si rifiuta di cominciare — <i>"Found more than one
 * migration with version 85"</i> — quindi il deploy viene su morto, con `ddl-auto=validate` che non
 * arriva nemmeno a lamentarsi. È il modo di fallire più caro che abbia questo progetto, e il modo
 * più facile di provocarlo è quello che è successo davvero: un branch aperto quando l'ultima
 * migrazione era la V84, due migrazioni nuove su `main` mentre era aperto, e il merge che le mette
 * una accanto all'altra. Il merge non dice niente. I test non dicono niente, perché tutti quelli
 * che aprono un database chiedono Docker e si saltano dove non c'è. Lo dice il deploy.
 *
 * <p>Quindi lo dice questo, che non chiede niente a nessuno: legge i nomi dei file. È un fatto sul
 * sorgente — un numero scritto in un nome — ed è l'unico genere di cosa per cui una scansione del
 * testo è lo strumento giusto.
 *
 * <p>Sorveglia anche l'altra metà: che i numeri siano una sequenza senza buchi. Un buco non rompe
 * niente da solo, ma è il segno che una migrazione è stata rinominata o cancellata dopo essere
 * stata applicata da qualche parte, e una migrazione applicata è immutabile — commenti compresi.
 */
class TwoMigrationsCannotShareANumberTest {

    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");
    private static final Pattern VERSIONED = Pattern.compile("^V(\\d+)__[a-z0-9_]+\\.sql$");

    @Test
    @DisplayName("nessun numero di versione è usato due volte")
    void everyVersionIsUsedOnce() throws IOException {
        Map<Integer, List<String>> byVersion = versions();

        List<String> shared = byVersion.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .map(entry -> "V" + entry.getKey() + ": " + entry.getValue())
                .toList();

        assertThat(shared)
                .as("Flyway non parte con due migrazioni sullo stesso numero, e il deploy viene su"
                        + " morto. Rinumerare quella non ancora applicata in produzione.")
                .isEmpty();
    }

    @Test
    @DisplayName("e i numeri sono una sequenza da 1, senza buchi")
    void thereAreNoHoles() throws IOException {
        Map<Integer, List<String>> byVersion = versions();
        List<Integer> missing = new ArrayList<>();
        for (int version = 1; version <= byVersion.keySet().stream().mapToInt(Integer::intValue)
                .max().orElse(0); version++) {
            if (!byVersion.containsKey(version)) {
                missing.add(version);
            }
        }

        assertThat(missing)
                .as("un buco vuol dire che una migrazione è stata rinominata o tolta dopo essere"
                        + " stata applicata da qualche parte, e una migrazione applicata è immutabile")
                .isEmpty();
    }

    /** E i nomi restano leggibili: solo `V<numero>__parole_separate.sql`. */
    @Test
    @DisplayName("ogni migrazione ha la forma che Flyway sa leggere")
    void everyFileIsNamedTheWayFlywayReadsIt() throws IOException {
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            List<String> odd = files.map(path -> path.getFileName().toString())
                    .filter(name -> !VERSIONED.matcher(name).matches())
                    .toList();
            assertThat(odd).isEmpty();
        }
    }

    private static Map<Integer, List<String>> versions() throws IOException {
        Map<Integer, List<String>> byVersion = new TreeMap<>();
        try (Stream<Path> files = Files.list(MIGRATIONS)) {
            files.map(path -> path.getFileName().toString()).sorted().forEach(name -> {
                Matcher matcher = VERSIONED.matcher(name);
                if (matcher.matches()) {
                    byVersion.computeIfAbsent(Integer.parseInt(matcher.group(1)),
                            version -> new ArrayList<>()).add(name);
                }
            });
        }
        assertThat(byVersion).as("il test guarda nella cartella giusta").isNotEmpty();
        return byVersion;
    }
}
