package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La riga di una serie, durante l'allenamento: dov'è la spunta e cosa dice ogni campo.
 *
 * <p>Due richieste, e tutte e due si perdono in un riordino innocente del markup: <i>"la spunta
 * spostala a destra"</i> e <i>"crea dei box più evidenti per carichi, rep e rest"</i>.
 *
 * <p>La seconda è la meno ovvia e la più importante. I tre campi avevano il nome solo nel
 * segnaposto, che sparisce appena il campo ha un valore — e qui il campo ha <b>sempre</b> un valore,
 * perché le cifre arrivano già scritte dalla scheda. Il nome quindi non c'era mai quando serviva.
 * Rimetterci un segnaposto al posto della didascalia sembrerebbe una semplificazione e
 * riporterebbe esattamente quel difetto, per giunta invisibile a chi guarda il template con i campi
 * vuoti.
 */
class TrackerSetRowTest {

    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    /**
     * La spunta sta in fondo alla riga di testa, e ci sta spinta dal margine.
     *
     * <p>Spinta e non riordinata: {@code order} sposta quello che si vede e lascia dov'era quello
     * che si raggiunge col tasto di tabulazione, quindi la riga si leggerebbe in un ordine e si
     * percorrerebbe in un altro.
     */
    @Test
    @DisplayName("la spunta della serie sta a destra, in tutte e due le liste")
    void theTickIsOnTheRight() throws IOException {
        String html = Files.readString(TRACKER, StandardCharsets.UTF_8);
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        // Due liste: l'allenamento aperto e il riepilogo di quello finito. Tutte e due hanno una
        // testa, e in tutte e due la spunta è l'ultima cosa dentro.
        assertThat(countHeads(html)).as("ogni lista di serie ha la sua riga di testa").isEqualTo(2);

        for (String head : heads(html)) {
            int plan = head.indexOf("session-set-plan");
            int tick = head.indexOf("plan-tick");
            assertThat(plan).as("la testa dice cosa chiedeva la scheda").isGreaterThan(-1);
            assertThat(tick).as("e porta la spunta").isGreaterThan(-1);
            assertThat(tick)
                    .as("la spunta viene dopo il piano nel markup, così si legge e si tabula uguale")
                    .isGreaterThan(plan);
        }

        assertThat(css)
                .as("ed è il margine a spingerla a destra, non un order che scollegherebbe i due ordini")
                .contains(".session-set-head .plan-tick,")
                .contains(".session-set-head .plan-tick-static { margin-left: auto; }");
        assertThat(cssRule(css, ".session-set-head {"))
                .as("la testa non riordina niente")
                .doesNotContain("order:")
                .doesNotContain("row-reverse");
    }

    /**
     * Ognuno dei tre valori è una scatola con la sua didascalia, e la didascalia non è un segnaposto.
     *
     * <p>Il conto è sei: tre nella riga della serie e tre in quella che ne aggiunge una.
     */
    @Test
    @DisplayName("rep, carico e recupero hanno ciascuno una scatola con il nome sotto")
    void eachFigureIsANamedBox() throws IOException {
        String html = Files.readString(TRACKER, StandardCharsets.UTF_8);
        String stripped = stripComments(html);

        assertThat(count(stripped, "class=\"set-field\""))
                .as("tre scatole per la serie e tre per quella da aggiungere")
                .isEqualTo(6);
        assertThat(count(stripped, "class=\"set-field-name\""))
                .as("e ognuna porta il proprio nome scritto")
                .isEqualTo(6);

        // Il difetto che questo test esiste per impedire: il nome tornato a essere un segnaposto,
        // che con un campo pieno non si vede. Cercato sul sorgente senza commenti, perché il
        // commento qui sopra la riga dei campi contiene la parola.
        assertThat(stripped)
                .as("nessun campo della serie affida il proprio nome a un segnaposto: sparisce"
                        + " appena il campo ha un valore, e qui il valore c'è sempre")
                .doesNotContain("placeholder=#{plan.field.reps}")
                .doesNotContain("placeholder=#{plan.field.weight}")
                .doesNotContain("placeholder=#{plan.field.restShort}");
    }

    /** Le tre scatole si dividono la riga in parti uguali, invece di spartirsi quello che avanza. */
    @Test
    @DisplayName("le tre scatole hanno la stessa larghezza")
    void theBoxesShareTheRowEvenly() throws IOException {
        assertThat(cssRule(Files.readString(CSS, StandardCharsets.UTF_8), ".set-field {"))
                .as("flex: 1 1 0 con min-width: 0 è quello che le rende uguali:"
                        + " senza il min-width ognuna si allarga fino al proprio contenuto")
                .contains("flex: 1 1 0")
                .contains("min-width: 0");
    }

    /** Il corpo di una regola, dalla graffa aperta alla chiusa. */
    private static String cssRule(String css, String selector) {
        int start = css.indexOf(selector);
        assertThat(start).as("la regola %s esiste", selector).isGreaterThan(-1);
        return css.substring(start, css.indexOf('}', start));
    }

    private static java.util.List<String> heads(String html) {
        java.util.List<String> found = new java.util.ArrayList<>();
        int from = 0;
        while (true) {
            int start = html.indexOf("<span class=\"session-set-head\">", from);
            if (start < 0) {
                return found;
            }
            int end = html.indexOf("</span>\n", html.indexOf("plan-tick", start));
            found.add(html.substring(start, end < 0 ? html.length() : end));
            from = start + 1;
        }
    }

    private static int countHeads(String html) {
        return count(html, "class=\"session-set-head\"");
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + 1)) {
            n++;
        }
        return n;
    }

    /** Thymeleaf commenta con {@code <!--/* ... *&#47;-->}; un commento normale è {@code <!-- -->}. */
    private static String stripComments(String html) {
        return html.replaceAll("(?s)<!--.*?-->", "");
    }
}
