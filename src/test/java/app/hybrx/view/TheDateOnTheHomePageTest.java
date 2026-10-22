package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteNow;

/**
 * La data corrente in cima alla home, e il fatto che sia la stessa che legge il coach.
 *
 * <p><b>Chiesta così:</b> <i>"metti in alto in homepage la data corrente con orario corretto, e fa'
 * sì che tutti i coach siano sempre a conoscenza della data corrente e delle date degli eventi e
 * allenamenti pianificati"</i>. Le due metà della richiesta sono una cosa sola, ed è il motivo per
 * cui questo test sta in un file e non in due: la riga stampata serve a chi legge <em>e</em> a chi
 * indaga. Se un giorno il coach sbagliasse ancora data, quella riga dice subito se ha sbagliato lui
 * o se l'applicazione intera crede di essere in un altro giorno — e può dirlo soltanto se è lo
 * stesso valore.
 *
 * <p>Il valore è {@code CurrentAthlete.now()}, letto una volta per richiesta: prima ogni blocco
 * interrogava l'orologio per conto suo, venti volte per un prompt, e nessuna delle venti era
 * dichiarata come <em>il</em> riferimento.
 */
class TheDateOnTheHomePageTest {

    private static final Path HOME =
            Path.of("src/main/resources/templates/dashboard/index.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/DashboardController.java");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Il sorgente senza commenti.
     *
     * <p>Sette prove di questo progetto hanno imparato la stessa cosa nel modo peggiore: un
     * controllo che cerca una stringa trova il commento che spiega quella stringa. Qui morderebbe
     * subito — il commento nel controller nomina {@code CurrentAthlete.now()}, che contiene
     * {@code athlete.now()} come sottostringa.
     */
    private static String withoutComments(String source) {
        Matcher m = Pattern.compile("(?s)/\\*.*?\\*/|//[^\n]*|<!--.*?-->").matcher(source);
        return m.replaceAll("");
    }

    /**
     * <b>La testata della home: il giorno come titolo, l'ultima sincronizzazione come occhiello</b> (22/10).
     *
     * <p>Dal mock 01 (26/09) la data era l'occhiello, con l'ora, sopra a «Ciao, Davide». Il 22/10 il saluto è stato
     * barrato: il giorno ne prende il posto, dallo stesso valore dei prompt - cambia il posto, non il perché - e sopra
     * c'è l'ultima sincronizzazione. Tutte e due sopra all'anello: si leggono quando servono, e non rubano la prima cosa
     * per cui l'atleta apre l'applicazione.
     */
    @Test
    @DisplayName("il giorno e' il titolo della testata, sotto l'ultima sincronizzazione e sopra l'anello")
    void theDateIsOnThePage() throws IOException {
        String home = withoutComments(read(HOME));

        int header = home.indexOf("<header class=\"page-top page-top-hero\">");
        assertThat(header).as("la testata della pagina").isGreaterThan(-1);
        String top = home.substring(header, home.indexOf("</header>", header));
        assertThat(top)
                .as("il giorno e' il titolo della testata, e il saluto non c'e' piu'")
                .contains("<h1 class=\"page-title\" th:text=\"${todayLabel}\">")
                .doesNotContain("dashboard.greeting");
        assertThat(top.indexOf("greet-today"))
                .as("sopra il giorno: l'occhiello, con l'ultima sincronizzazione")
                .isGreaterThan(-1)
                .isLessThan(top.indexOf("class=\"page-title\""));
        assertThat(header)
                .as("e tutte e due prima dell'anello")
                .isLessThan(home.indexOf("readiness-hero :: hero"));

        assertThat(read(CSS))
                .as("e ha uno stile suo, altrimenti eredita quello del saluto e diventa un titolo")
                .contains(".greet-today {");
    }

    /**
     * La riga e i prompt leggono lo stesso valore, e questo è tutto il punto.
     *
     * <p>Una seconda lettura dell'orologio per la pagina sarebbe innocua il 99% delle volte e
     * sbagliata a mezzanotte — cioè proprio nell'unico momento in cui qualcuno guarderebbe la riga
     * per capire perché il coach ha sbagliato giorno.
     */
    @Test
    @DisplayName("la data stampata viene dallo stesso istante che ricevono i prompt")
    void itIsTheSameMomentTheCoachGets() throws IOException {
        assertThat(withoutComments(read(CONTROLLER)))
                .as("dal valore per-richiesta, non da una lettura nuova dell'orologio")
                .contains("athlete.now()")
                .doesNotContain("LocalDate.now(")
                .doesNotContain("clock.today(");
    }

    /**
     * Il testo si compone in Java, perché il nome del giorno è una conversione.
     *
     * <p>Regola della casa: le conversioni si fanno in Java e si consegna la risposta. Un foglio che
     * deducesse "domenica" da una data sarebbe la stessa scommessa che ha prodotto un coach convinto
     * che una gara fosse domani.
     */
    @Test
    @DisplayName("il giorno della settimana è scritto nella lingua dell'atleta, non dedotto")
    void theWeekdayIsWrittenOut() {
        AthleteNow sundayNight = new AthleteNow(ZoneId.of("Europe/Rome"),
                LocalDate.of(2026, 9, 13), LocalTime.of(22, 9));

        assertThat(sundayNight.day(Locale.ITALIAN))
                .as("un titolo: la maiuscola in testa").isEqualTo("Domenica 13 settembre");
        assertThat(sundayNight.day(Locale.ENGLISH))
                .isEqualTo("Sunday 13 September");
    }

    /**
     * L'ultima sincronizzazione nel fuso dell'atleta, con la data quando non è di oggi (22/10): «23:20» di ieri sera
     * letto stamattina sembrerebbe di stasera.
     */
    @Test
    @DisplayName("l'ultima sincronizzazione: l'ora se e' di oggi, il giorno e l'ora se no, nel fuso dell'atleta")
    void theLastSyncIsSaidFromToday() {
        AthleteNow morning = new AthleteNow(ZoneId.of("Europe/Rome"), LocalDate.of(2026, 10, 22), LocalTime.of(8, 0));

        assertThat(morning.when(java.time.Instant.parse("2026-10-22T05:30:00Z"))).isEqualTo("07:30");
        assertThat(morning.when(java.time.Instant.parse("2026-10-21T21:20:00Z")))
                .as("le 23:20 di ieri a Roma").isEqualTo("21/10, 23:20");
        assertThat(morning.when(java.time.Instant.parse("2026-10-21T22:10:00Z")))
                .as("mezzanotte e dieci di Roma e' gia' oggi, anche se in UTC e' ieri").isEqualTo("00:10");
    }

    /**
     * I secondi non ci sono, ed è una decisione.
     *
     * <p>Non decidono niente e cambiano a ogni richiesta: con loro dentro, due prompt costruiti a un
     * secondo di distanza sono due testi diversi, e confrontarli — che è come si scopre cosa è
     * cambiato quando il coach dice una cosa strana — smette di funzionare.
     */
    @Test
    @DisplayName("l'ora è al minuto, perché i secondi non decidono niente")
    void secondsAreDropped() {
        AthleteNow moment = AthleteNow.at(ZoneId.of("Europe/Rome"),
                java.time.Instant.parse("2026-09-13T20:09:47Z"));

        assertThat(moment.time()).isEqualTo(LocalTime.of(22, 9));
        assertThat(moment.today()).isEqualTo(LocalDate.of(2026, 9, 13));
    }
}
