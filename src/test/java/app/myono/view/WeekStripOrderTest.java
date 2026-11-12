package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.SportType;

/**
 * L'ordine della colonna, dettato riga per riga: <i>"cerchio per le spunte / giorno / allenamento
 * programmato, eseguito o saltato"</i>.
 *
 * <p>Il giorno stava in fondo. E' salito perche' con i chilometri previsti i nomi delle discipline
 * sono diventati due o tre righe, quindi il giorno finiva a un'altezza diversa in ogni colonna e per
 * leggere la settimana bisognava cercarlo sette volte. Al primo tentativo e' salito sopra il
 * cerchio, ed e' stato rimesso sotto.
 *
 * <p><b>Poi e' tornato sopra, e questa volta ci resta.</b> E' arrivato un campione disegnato — sette
 * lettere in fila, L M M G V S D, e sotto i cerchi — con la richiesta di copiarlo: <i>"copiamo queste
 * icone e il formato con giorno e numero del giorno nel mese"</i>. Nel campione la lettera sta in
 * cima, e funziona per una ragione che alla prima versione mancava: allora il cerchio conteneva una
 * spunta uguale per tutti e sette, quindi era la lettera a dire quale giorno si stava guardando e
 * doveva venire dopo il segno; adesso il cerchio contiene la disciplina — o il numero del giorno del
 * mese — ed e' lui la cosa da leggere, con la lettera sopra a intestare la colonna.
 *
 * <p>Quindi l'ordine e' lettera, cerchio, chilometri. Questo test segue il campione; il vincolo che
 * non e' mai cambiato, e che il test continua a sorvegliare, e' che di nome del giorno ce ne sia uno
 * solo e che le discipline si leggano sempre nello stesso ordine.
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
    @DisplayName("il giorno, poi il cerchio, poi i chilometri")
    void theWeekdayHeadsTheColumn() throws IOException {
        String strip = read();

        int weekday = strip.indexOf("class=\"week-weekday\"");
        int circle = strip.indexOf("class=\"week-disc\"");
        int sport = strip.indexOf("class=\"week-sport\"");

        assertThat(weekday).isGreaterThan(0);
        assertThat(weekday).as("la lettera intesta la colonna, come nel campione").isLessThan(circle);
        assertThat(circle).as("poi il cerchio, che e' la cosa da leggere").isLessThan(sport);
    }

    /** Scritto una volta sola: due nomi del giorno in una colonna sarebbero due da tenere in pari. */
    @Test
    @DisplayName("il nome del giorno compare una volta sola nella colonna")
    void thereIsOnlyOneOfThem() throws IOException {
        assertThat(read().split("class=\"week-weekday\"", -1).length - 1).isEqualTo(1);
    }

    /**
     * E dentro la colonna, sempre le stesse discipline nello stesso ordine.
     *
     * <p>Le righe uscivano nell'ordine in cui le sedute erano state scritte: lunedi' palestra e poi
     * camminata, mercoledi' camminata e poi palestra, con le stesse due icone che si scambiavano di
     * posto da una colonna all'altra. Segnalato con le colonne cerchiate - <i>"crea coerenza visiva,
     * metti sempre in alto logo attrezzo e sotto logo camminata, non invertirle"</i>.
     */
    @Test
    @DisplayName("le discipline di un giorno seguono sempre lo stesso ordine")
    void disciplinesAlwaysReadTheSameWay() {
        List<String> suffixes = Stream.of("walking", "strength", "running", "hiking", "cycling")
                .sorted(java.util.Comparator.comparingInt(SportType::readingOrder))
                .toList();

        assertThat(suffixes)
                .as("l'ordine delle discipline dichiarabili, e in fondo quello che non lo e'")
                .containsExactly("running", "strength", "walking", "hiking", "cycling");
        assertThat(SportType.readingOrder("strength"))
                .as("l'attrezzo sta sopra la camminata, che e' la richiesta")
                .isLessThan(SportType.readingOrder("walking"));
    }

    /** E lo fa il servizio che costruisce la striscia, non ogni pagina che la disegna. */
    @Test
    @DisplayName("la striscia arriva gia' ordinata dal servizio")
    void theStripIsBuiltInOrder() throws IOException {
        assertThat(Files.readString(
                Path.of("src/main/java/app/myono/service/PlannedSessionService.java"),
                StandardCharsets.UTF_8))
                .contains("SportType.readingOrder(sport.name())");
    }
}
