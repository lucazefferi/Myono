package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'ordine della colonna, dettato riga per riga: <i>"cerchio per le spunte / giorno / allenamento
 * programmato, eseguito o saltato"</i>.
 *
 * <p>Il giorno stava in fondo. E' salito perche' con i chilometri previsti i nomi delle discipline
 * sono diventati due o tre righe, quindi il giorno finiva a un'altezza diversa in ogni colonna e per
 * leggere la settimana bisognava cercarlo sette volte. Al primo tentativo e' salito troppo, sopra il
 * cerchio, ed e' stato corretto: il segno e' la cosa che si guarda per prima scorrendo la striscia -
 * sette cerchi in fila si leggono senza leggere - e il giorno serve subito dopo, per dire a quale di
 * quei sette si sta guardando.
 *
 * <p>Le colonne sono celle di una griglia, quindi alte uguali: cerchi e giorni restano incolonnati
 * fra loro qualunque cosa ci sia scritto sotto.
 */
class WeekStripOrderTest {

    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");

    private static String read() throws IOException {
        return Files.readString(STRIP, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il cerchio, poi il giorno, poi l'allenamento")
    void theMarkComesFirst() throws IOException {
        String strip = read();

        int mark = strip.indexOf("class=\"week-mark\"");
        int weekday = strip.indexOf("class=\"week-weekday\"");
        int sport = strip.indexOf("class=\"week-sport\"");

        assertThat(mark).isGreaterThan(0);
        assertThat(mark).as("il cerchio con la spunta apre la colonna").isLessThan(weekday);
        assertThat(weekday).as("poi il giorno").isLessThan(sport);
    }

    /** Scritto una volta sola: due nomi del giorno in una colonna sarebbero due da tenere in pari. */
    @Test
    @DisplayName("il nome del giorno compare una volta sola nella colonna")
    void thereIsOnlyOneOfThem() throws IOException {
        assertThat(read().split("class=\"week-weekday\"", -1).length - 1).isEqualTo(1);
    }
}
