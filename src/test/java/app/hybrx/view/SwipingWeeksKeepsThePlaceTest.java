package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Sfogliare le settimane non riporta in cima alla pagina.
 *
 * <p><b>Chiesto così:</b> <i>"quando visioni un piano per confermarlo, passando da una settimana
 * all'altra ricarica la pagina dall'inizio: no, deve mantenere la stessa posizione della
 * schermata"</i>.
 *
 * <p>Ed era proprio quello che succedeva. Ogni settimana è un link con il suo {@code ?settimana=N} —
 * è così che ognuna ha un indirizzo da mandare a qualcuno e che si sfoglia anche senza script — ma
 * un link è un caricamento di pagina, che riparte dalla cima. Chi controlla il piano prima di
 * confermarlo passa dodici settimane di fila, e a ogni passo si ritrovava in testa alla pagina con
 * la settimana tre schermate più giù.
 *
 * <p>Due cose si possono perdere in silenzio, e sono le due che questa classe tiene ferme: che i
 * link restino <b>link</b> — senza script si sfoglia come prima, e ogni settimana conserva il suo
 * indirizzo — e che lo scambio prenda <b>tutto</b> ciò che cambia con la settimana. Metà blocco
 * scambiato non dà errore: dà una striscia che indica la settimana quattro sopra la settimana
 * cinque, oppure un "metti in calendario" che salva la settimana che si guardava prima.
 */
class SwipingWeeksKeepsThePlaceTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/programme.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/ProgrammeController.java");

    private static String withoutComments(String source) {
        return source.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String page() throws IOException {
        return withoutComments(Files.readString(PAGE, StandardCharsets.UTF_8));
    }

    /**
     * Quattro comandi portano a un'altra settimana: le dodici pastiglie della striscia, «precedente»,
     * «successiva» e «questa settimana». Uno solo che restasse un link normale basterebbe a riportare
     * in cima, e sarebbe quello che si scopre per caso.
     */
    @Test
    @DisplayName("ogni comando che cambia settimana chiede lo scambio, e resta un link")
    void everyWeekControlSwapsAndStaysALink() throws IOException {
        String markup = page();

        assertThat(count(markup, "th:hx-get=\"@{/programma(settimana="))
                .as("la striscia, i due passi e «questa settimana»")
                .isEqualTo(4);
        assertThat(count(markup, "th:href=\"@{/programma(settimana="))
                .as("e tutti e quattro tengono l'href: senza script si sfoglia come prima")
                .isEqualTo(4);
        assertThat(count(markup, "hx-target=\"#programme-week\" hx-swap=\"outerHTML\""))
                .isEqualTo(4);
        assertThat(count(markup, "hx-push-url=\"true\""))
                .as("l'indirizzo resta vero, quindi il tasto indietro fa ancora quello che deve")
                .isEqualTo(4);
    }

    /**
     * <b>Lo scambio prende tutto quello che cambia.</b> Non solo la settimana aperta: anche la
     * striscia delle dodici, che dice quale è accesa, e i due campi nascosti con cui il salvataggio
     * e il feedback dicono su quale settimana agiscono. Lasciarne fuori uno non dà errore, dà una
     * pagina che si contraddice.
     */
    @Test
    @DisplayName("il blocco scambiato contiene la striscia, la settimana e i due campi nascosti")
    void theSwappedBlockHoldsEverythingThatMoves() throws IOException {
        String markup = page();

        int open = markup.indexOf("<div id=\"programme-week\" th:fragment=\"week\">");
        assertThat(open).as("il blocco che si scambia").isGreaterThan(0);
        String block = markup.substring(open, markup.indexOf("programme-close", open));

        assertThat(block)
                .contains("<ol class=\"programme-strip\">")
                .contains("class=\"card programme-week\"")
                .as("il salvataggio dice su quale settimana scrive")
                .contains("name=\"settimana\" th:value=\"${shown}\"");
        assertThat(count(block, "name=\"settimana\" th:value=\"${shown}\""))
                .as("e anche il feedback, che e' l'altro dei due")
                .isEqualTo(2);
    }

    /**
     * Stesso indirizzo, stesso metodo, stesso modello: cambia solo quanto se ne rimanda indietro. È
     * la forma che questa applicazione usa ovunque — un frammento per HTMX, la pagina intera per
     * tutti gli altri — e il ramo intero deve restare, perché è quello che si ottiene con gli script
     * spenti.
     */
    @Test
    @DisplayName("la richiesta HTMX torna il frammento, quella normale la pagina")
    void itAnswersTwice() throws IOException {
        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(controller)
                .contains("@RequestHeader(value = \"HX-Request\", required = false) String htmx")
                .contains("return htmx != null ? \"training/programme :: week\" : \"training/programme\";");
    }

    private static int count(String haystack, String needle) {
        return haystack.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
    }
}
