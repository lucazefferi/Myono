package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Salvare il check-up ha un limite all'ora, e sta prima del salvataggio.
 *
 * <p>L'audit di sicurezza di settembre 2026 (C-1): questo controller non aveva nessun limitatore,
 * e ogni salvataggio poteva far partire una chiamata al modello — il testo libero viene letto per
 * estrarne una nota. Con la risposta HTTP che torna subito (la lettura è {@code @Async}) un ciclo su
 * {@code /check-in} era un ciclo sul provider, frenato solo dal semaforo dei venti permessi.
 */
class TheCheckUpIsThrottledTest {

    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/DailyCheckInController.java");

    @Test
    @DisplayName("il limite per atleta si consuma prima del salvataggio, non dopo")
    void theLimiterComesBeforeTheSave() throws IOException {
        String source = Files.readString(CONTROLLER, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");

        int limite = source.indexOf("rateLimiter.tryConsume(\"check-in:user:\" + userId");
        int salva = source.indexOf("checkIns.saveToday(");
        assertThat(limite).as("il limitatore c'e', per atleta").isGreaterThan(0);
        assertThat(salva).as("e il salvataggio c'e'").isGreaterThan(0);
        assertThat(limite)
                .as("il limitatore sta prima: dopo bounderebbe il redirect e non la chiamata")
                .isLessThan(salva);
        assertThat(source).contains("checkInsPerHour").contains("Duration.ofHours(1)");
    }

    @Test
    @DisplayName("il numero sta nelle proprieta' e il rifiuto ha una frase in tutte e due le lingue")
    void theNumberAndTheWordsExist() throws IOException {
        assertThat(Files.readString(Path.of("src/main/resources/application.properties")))
                .contains("app.ratelimit.check-ins-per-hour=");
        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            assertThat(Files.readString(Path.of("src/main/resources/" + bundle)))
                    .as(bundle).contains("checkin.error.tooFast=");
        }
    }
}
