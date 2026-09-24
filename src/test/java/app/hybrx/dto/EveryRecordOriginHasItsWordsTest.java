package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Ogni provenienza di un record si legge, in tutte e due le lingue.
 *
 * <p>La provenienza è il suffisso di {@code records.from.*}. Il lotto 19 ne aveva scritta una che
 * nessun ramo della pagina conosceva, e il record di una corsa scritta a mano non si toglieva più
 * (scan, giro 4, S-170); le costanti di {@link PersonalRecord} sono ora l'unico posto dove i valori
 * esistono (giro 5), e qui si vuole la loro chiave.
 */
class EveryRecordOriginHasItsWordsTest {

    @ParameterizedTest
    @ValueSource(strings = {"messages.properties", "messages_it.properties"})
    void everyOriginHasItsKey(String bundle) throws IOException {
        Properties words = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of("src/main/resources", bundle), StandardCharsets.UTF_8)) {
            words.load(reader);
        }
        // Le costanti stringa della classe, lette per riflessione: un elenco scritto accanto a loro
        // esisteva solo per questa prova, ed era una seconda copia da tenere al passo (giro 6).
        java.util.List<String> origins = java.util.Arrays.stream(PersonalRecord.class.getFields())
                .filter(field -> java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        && field.getType() == String.class)
                .map(field -> {
                    try {
                        return (String) field.get(null);
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException(e);
                    }
                })
                .toList();
        assertThat(origins).contains(PersonalRecord.DETECTED, PersonalRecord.RACE, PersonalRecord.MANUAL,
                PersonalRecord.HAND);
        assertThat(origins)
                .allSatisfy(origin -> assertThat(words.getProperty("records.from." + origin))
                        .as("records.from." + origin + " in " + bundle)
                        .isNotBlank());
    }
}
