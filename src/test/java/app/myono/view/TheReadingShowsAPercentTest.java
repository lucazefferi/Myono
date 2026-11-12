package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La percentuale della lettura degli screenshot di un allenamento (01/11, Luca: «metti una percentuale fittizia di
 * analisi»): con piu' foto, mandate una alla volta, dopo l'ultima restava «Leggo lo screenshot…» fermo, anche quaranta
 * secondi. Ora sale a tempo come quella di una foto sola - una stima, la stessa funzione per le due strade.
 *
 * <p>Guardato in Chromium con la rete rallentata e tre foto: «Sto inviando le foto… 1 di 3, 2 di 3», poi «Leggo lo
 * screenshot… 0%… 22%», poi la chat. Qui le forme su cui poggia: le prove non hanno un motore JavaScript.
 */
class TheReadingShowsAPercentTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il modulo degli screenshot chiede la stima, e la stima e' una sola per una foto e per piu' foto")
    void oneEstimateForBothWays() throws IOException {
        assertThat(read("src/main/resources/templates/fragments/last-session.html"))
                .containsPattern("data-photo-one-by-one data-read-seconds=\"\\d+\"");
        String script = read("src/main/resources/static/js/app.js");
        String many = script.substring(script.indexOf("function unaAllaVolta("), script.indexOf("function portaUnaFoto("));
        assertThat(many).as("piu' foto: la stima parte dopo l'ultima").contains("letturaATempo(form, etichetta, foto.length)");
        assertThat(script).as("una funzione sola, non due conti").containsOnlyOnce("LETTURA_BASE_S + perFoto");
    }
}
