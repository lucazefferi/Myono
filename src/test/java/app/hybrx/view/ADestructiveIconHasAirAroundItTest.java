package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il comando che cancella un allenamento non si prende per sbaglio (Luca, 29/09: <i>«spesso toccando l'icona del
 * grafico per vedere i dettagli pesca invece l'icona elimina, non va bene: non vogliamo che uno per sbaglio elimini un
 * allenamento fatto, azione irreversibile»</i>). Prima i bersagli da 44 punti di grafici e X si toccavano; ora fra la X e
 * il comando accanto ci sono dieci punti dove il dito non prende niente ({@code --destructive-gap}), sulla carta
 * «Ultima sessione» (grafici e X) e sulle date (penna e X). Lo storico allenamenti no: li' condividi e la X, e la colonna
 * e' piena per prova - vedi {@code TheHistoryTakesAFingerTest} - e si e' lasciata com'e'.
 */
class ADestructiveIconHasAirAroundItTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("dieci punti fra la X e il comando accanto, sulla carta dell'ultima sessione e sulle date")
    void theXHasTenPointsOfAir() throws IOException {
        String css = css();
        assertThat(css).contains("--destructive-gap: 10px;");
        assertThat(css).as("ultima sessione: l'aria e' davanti al modulo della X")
                .containsPattern("\\.last-session-tools > \\.session-delete \\{[^}]*margin: 0 0 0 var\\(--destructive-gap\\)");
        assertThat(css).as("le date: la penna sta dieci punti piu' a sinistra, e il nome le lascia il posto")
                .contains("right: calc(14px + var(--destructive-gap));")
                .contains("padding-right: calc(62px + var(--destructive-gap));");
    }

    @Test
    @DisplayName("toccata la penna di una gara si stringe la penna, non tutta la riga")
    void thePenIsAnIconOfItsOwn() throws IOException {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(js).contains(".event-row-edit, .memory-row-edit, .discipline-edit");
    }
}
