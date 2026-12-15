package app.myono.view;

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

import app.myono.dto.AthleteNow;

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
            Path.of("src/main/java/app/myono/controller/DashboardController.java");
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
     * <b>La testata della home: la data come occhiello, il saluto come titolo</b> (mock 01, 26/09).
     *
     * <p>Stavano dentro l'anello, il saluto sopra e la data sotto, centrati. Con la grafica nuova
     * ogni pagina apre con la stessa testata ({@code .page-top}, nata con «Gare, eventi e
     * obiettivi»): una riga piccola sopra e il titolo grande. La data resta la stessa riga, con
     * l'ora, dallo stesso valore dei prompt — cambia il posto, non il perché. E sta ancora sopra
     * all'anello: si legge quando serve, e non ruba la prima cosa per cui l'atleta apre
     * l'applicazione.
     */
    @Test
    @DisplayName("la data è la riga piccola in cima, prima del saluto (solo per il lettore di schermo dal 15/12) e dell'anello")
    void theDateIsOnThePage() throws IOException {
        String home = withoutComments(read(HOME));

        int header = home.indexOf("<header class=\"page-top home-date\">");
        assertThat(header).as("la testata della pagina").isGreaterThan(-1);
        String top = home.substring(header, home.indexOf("</header>", header));
        assertThat(top)
                .as("la riga c'è, nella testata")
                .contains("class=\"greet-today\"")
                .contains("th:text=\"${todayLabel}\"");
        assertThat(top.indexOf("greet-today"))
                .as("sopra il saluto: e' l'occhiello, il saluto e' il titolo")
                .isLessThan(top.indexOf("class=\"page-title sr-only\""));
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
    @DisplayName("il giorno della settimana è scritto nella lingua dell'atleta, non dedotto; senza l'ora")
    void theWeekdayIsWrittenOut() {
        AthleteNow sundayNight = new AthleteNow(ZoneId.of("Europe/Rome"),
                LocalDate.of(2026, 9, 13), LocalTime.of(22, 9));

        // Dal 04/11 senza l'ora (Luca, con la cattura della home: la riga «Mercoledì 4 novembre, 17:27» con l'ora barrata):
        // il giorno resta, ed è ancora lo stesso valore dei prompt.
        assertThat(sundayNight.readable(Locale.ITALIAN))
                .isEqualTo("domenica 13 settembre");
        assertThat(sundayNight.readable(Locale.ENGLISH))
                .isEqualTo("Sunday 13 September");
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
