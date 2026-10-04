package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.ImportJob;

/**
 * L'errore di un import si legge nella lingua dell'atleta (scan, giro 3, S-190).
 *
 * <p>La colonna teneva frasi inglesi fisse e la pagina le stampava così: un atleta italiano leggeva
 * «The file is damaged or not a recognised activity file.». Ora ci va una chiave dei messaggi, e
 * una riga scritta prima - con la frase inglese - ricade sul messaggio generico nella lingua giusta.
 */
class AnImportErrorIsReadInTheAthletesLanguageTest {

    private static ImportJob failedWith(String message) {
        ImportJob job = new ImportJob(UUID.randomUUID(), UUID.randomUUID(), "corsa.fit", "x/y.fit", "sha");
        job.markRunning(UUID.randomUUID());
        job.markFailed(message);
        return job;
    }

    @Test
    @DisplayName("una chiave resta la chiave, una frase vecchia ricade sul generico")
    void theViewCarriesAKey() {
        assertThat(ImportJobView.from(failedWith(ImportJob.DAMAGED), null).errorKey()).isEqualTo(ImportJob.DAMAGED);
        assertThat(ImportJobView.from(failedWith("The file is damaged or not a recognised activity file."), null)
                .errorKey()).isEqualTo(ImportJob.FAILED_KEY);
    }

    @Test
    @DisplayName("ogni chiave che il lavoro scrive ha il suo testo in tutte e due le lingue")
    void everyKeyIsTranslated() throws IOException {
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(Path.of("src/main/resources", bundle))) {
                messages.load(in);
            }
            for (String key : ImportJob.ERROR_KEYS) {
                assertThat(messages.getProperty(key)).as(bundle + " " + key).isNotBlank();
            }
        }
    }
}
