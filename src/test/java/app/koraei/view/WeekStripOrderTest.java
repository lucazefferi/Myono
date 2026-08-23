package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni colonna della settimana si presenta: prima il giorno, poi com'e' andato.
 *
 * <p><i>"Nome del giorno della settimana in alto per primo sopra le altre info, sotto i cerchi con
 * le spunte."</i> Il giorno stava in fondo, e finche' sotto la spunta c'era una parola sola stava
 * bene dov'era. Poi sono arrivati i chilometri previsti, e i nomi delle discipline sono diventati due
 * o tre righe: il giorno finiva a un'altezza diversa in ogni colonna, quindi per leggere la settimana
 * bisognava cercarlo sette volte.
 *
 * <p>In cima e' allo stesso posto in tutte e sette - le colonne sono celle di una griglia, quindi
 * alte uguali - ed e' anche l'ordine in cui si legge una cosa del genere: "questo e' martedi'" prima
 * di "ed e' andata cosi'".
 */
class WeekStripOrderTest {

    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");

    private static String read() throws IOException {
        return Files.readString(STRIP, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il giorno, poi il segno, poi le discipline")
    void theDayComesFirst() throws IOException {
        String strip = read();

        int weekday = strip.indexOf("class=\"week-weekday\"");
        int mark = strip.indexOf("class=\"week-mark\"");
        int sport = strip.indexOf("class=\"week-sport\"");

        assertThat(weekday).isGreaterThan(0);
        assertThat(weekday).as("il nome del giorno apre la colonna").isLessThan(mark);
        assertThat(mark).as("poi il cerchio con la spunta").isLessThan(sport);
    }

    /** Scritto una volta sola: due nomi del giorno in una colonna sarebbero due da tenere in pari. */
    @Test
    @DisplayName("il nome del giorno compare una volta sola nella colonna")
    void thereIsOnlyOneOfThem() throws IOException {
        assertThat(read().split("class=\"week-weekday\"", -1).length - 1).isEqualTo(1);
    }
}
