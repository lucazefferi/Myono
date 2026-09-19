package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una gara si toglie da dove la si vede, e chiede prima.
 *
 * <p><b>Chiesto così:</b> <i>"opzione «elimina evento», sempre con richiesta di conferma"</i>, sulla
 * schermata del recap delle gare.
 *
 * <p>Il comando esisteva già, ma in fondo a un cassetto: la riga della home apre <i>Modifica</i>, e
 * sotto tutti i campi del modulo c'è <i>Togli</i>. Chi si ritrova la stessa gara segnata due volte —
 * e succedeva, aprendo due volte lo stesso piano — la vede doppia <b>qui</b>, ed è qui che deve
 * poterla togliere.
 *
 * <p>Due cose si possono perdere in silenzio, e sono le due che questa classe tiene ferme: che il
 * comando <b>chieda</b>, e che dopo si <b>torni dove si era</b>.
 */
class ARaceComesOffTheCalendarTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/programme.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/AthleteEventController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * <b>Il comando sta fuori dalla riga.</b> La riga della gara è un collegamento — si tocca per
     * correggerla — e un {@code <button>} dentro a un {@code <a>} non è markup valido: il browser lo
     * riordina come gli pare, e quello che succede al tocco smette di essere prevedibile.
     */
    @Test
    @DisplayName("ogni gara del recap porta il suo comando, fuori dal collegamento")
    void everyRaceCarriesItsOwnRemoveCommand() throws IOException {
        String page = read(PAGE);
        int list = page.indexOf("programme-race-list");
        String block = page.substring(list, page.indexOf("</ul>", list));

        assertThat(block)
                .contains("th:action=\"@{'/events/' + ${race.id()} + '/delete'}\"");
        // Fratello e non figlio: il comando comincia DOPO che il frammento della riga si e' chiuso.
        assertThat(block.indexOf("<form"))
                .as("prima la riga, poi il comando")
                .isGreaterThan(block.indexOf("eventRow"));
        assertThat(block.substring(block.indexOf("eventRow"), block.indexOf("<form")))
                .as("e in mezzo ci sta la chiusura del frammento, non altro markup")
                .contains("</th:block>");
    }

    @Test
    @DisplayName("chiede prima, con le parole dell'azione")
    void itAsksBeforeItRemoves() throws IOException {
        String page = read(PAGE);
        int form = page.indexOf("th:action=\"@{'/events/' + ${race.id()} + '/delete'}\"");
        String command = page.substring(form, page.indexOf("</form>", form));

        assertThat(command)
                .contains("data-confirm=#{programme.races.confirm(${race.title()})}")
                .as("«no, tienila» e «si, eliminala»: le parole arrivano dal bottone premuto")
                .contains("data-confirm-yes=#{programme.races.confirm.yes}")
                .contains("data-confirm-no=#{programme.races.confirm.no}");

        ResourceBundle italian = ResourceBundle.getBundle("messages", Locale.ITALIAN);
        assertThat(new java.text.MessageFormat(
                italian.getString("programme.races.confirm"), Locale.ITALIAN)
                .format(new Object[] {"HYROX Milano"}))
                .as("la domanda nomina la gara: due righe identiche si distinguono solo cosi'")
                .contains("HYROX Milano")
                .endsWith("Sei sicuro?");
        assertThat(italian.getString("programme.races.confirm.yes")).isEqualTo("Sì, eliminala");
        assertThat(italian.getString("programme.races.confirm.no")).isEqualTo("No, tienila");
    }

    /**
     * <b>Si torna dove si è premuto.</b> Le gare si eliminano da due posti — il riquadro in fondo
     * alla home e il recap di «Preparazione gare» — e rimandare sempre alla home vuol dire che chi
     * stava facendo pulizia fra i piani si ritrova altrove dopo ogni riga tolta.
     *
     * <p>E il parametro è un <b>valore noto</b>, non un indirizzo: accettare un indirizzo e
     * rimandarci sopra è un redirect aperto — un collegamento che sembra nostro e fa atterrare
     * l'atleta dove vuole chi l'ha scritto.
     */
    @Test
    @DisplayName("tolta dal recap si torna al recap, e il ritorno non è un indirizzo")
    void itComesBackWhereItWasPressed() throws IOException {
        String page = read(PAGE);
        assertThat(page).contains("name=\"from\" value=\"programma\"");

        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(controller)
                .contains("\"programma\".equals(from) ? \"redirect:/programma#gare\"")
                .as("e il ripiego resta il riquadro in fondo alla home")
                .contains(": \"redirect:/dashboard#evento\"");
        assertThat(controller)
                .as("mai un indirizzo preso dalla richiesta")
                .doesNotContain("\"redirect:\" + from");
    }

    /**
     * <b>La riga si impagina sempre allo stesso modo.</b> <i>"Sistema l'impaginazione delle
     * informazioni"</i>, con la riga di mezzo cerchiata: era un flex che andava a capo, quindi il
     * giorno stava in fondo alla prima riga finché ci stava e scendeva quando il nome era lungo.
     * Quattro gare, quattro impaginazioni diverse — e su una il «Modifica» finiva da solo su una
     * terza riga, incollato alla gara sotto.
     *
     * <p>Si verifica che le posizioni siano <b>dette</b>: una griglia e delle aree, non un flusso che
     * decide da sé. E che il modulo aperto prenda la riga intera, che è la metà che fa reggere il
     * resto — senza, si aprirebbe schiacciato nella colonna larga quanto la parola «Modifica».
     */
    @Test
    @DisplayName("la riga di una data segnata ha posizioni dette, non contrattate")
    void theEventRowIsAGridAndNotAWrappingFlex() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"),
                        StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        int rule = css.indexOf(".event-row {");
        String block = css.substring(rule, css.indexOf('}', rule));

        assertThat(block)
                .contains("display: grid")
                .as("era il ritorno a capo a decidere l'impaginazione, ed e' cio' che se ne va")
                .doesNotContain("flex-wrap");
        assertThat(css)
                .as("il nome sopra, il giorno sotto, il comando a destra del giorno")
                .contains(".event-title {\n  grid-area: 1 / 2;")
                .contains(".event-when {\n  grid-area: 2 / 2 / 2 / 4;")
                .contains(".event-edit { grid-area: 2 / 4;")
                .as("e aperto si prende una riga sua, da un bordo all'altro")
                .contains(".event-edit[open] { grid-area: 4 / 1 / 4 / -1;");
    }
}
