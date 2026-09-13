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

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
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

    @Test
    @DisplayName("la riga con la data sta in cima alla home, subito sotto il saluto")
    void theDateIsOnThePage() throws IOException {
        String hero = withoutComments(read(HERO));

        assertThat(hero)
                .as("la riga c'è")
                .contains("class=\"greet-today\"")
                .contains("th:text=\"${todayLabel}\"");

        assertThat(hero.indexOf("greet-today"))
                .as("sotto il saluto e sopra l'anello: si legge quando serve, e non ruba la prima"
                        + " cosa per cui l'atleta apre l'applicazione")
                .isGreaterThan(hero.indexOf("class=\"greet\""))
                .isLessThan(hero.indexOf("class=\"readiness\""));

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

        assertThat(sundayNight.readable(Locale.ITALIAN))
                .isEqualTo("domenica 13 settembre, 22:09");
        assertThat(sundayNight.readable(Locale.ENGLISH))
                .isEqualTo("Sunday 13 September, 22:09");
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
