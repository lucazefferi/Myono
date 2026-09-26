package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.model.EventKind;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Segnare una gara a calendario propone di prepararla.
 *
 * <p><b>Chiesto così:</b> <i>"Quando l'utente fissa una data in calendario per gara o test dobbiamo
 * chiedergli se creare un piano di allenamento apposta e portarlo a questa schermata."</i>
 *
 * <p>Due cose vanno tenute ferme insieme, e sono entrambe scelte che si perdono facilmente in un
 * riordino: che l'offerta arrivi <b>solo per una gara o un test</b>, e che sia <b>un'offerta e non un
 * dirottamento</b>.
 */
class ARaceOnTheCalendarOffersAPlanTest {

    private static final Path EVENTS =
            Path.of("src/main/resources/templates/fragments/athlete-events.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/AthleteEventController.java");
    private static final Path PROGRAMME =
            Path.of("src/main/resources/templates/training/programme.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * Un intervento chirurgico è una data <em>da cui</em> ci si allontana, un rientro un punto da
     * cui si riparte piano. Offrire dodici settimane di preparazione a chi ha appena segnato
     * un'operazione è il tipo di domanda che fa chiudere l'applicazione.
     */
    @Test
    @DisplayName("solo una gara e un test meritano una preparazione")
    void onlyARaceAndATestDeserveAPlan() {
        assertThat(EventKind.RACE.deservesAPlan()).isTrue();
        assertThat(EventKind.TEST.deservesAPlan()).isTrue();

        assertThat(EventKind.SURGERY.deservesAPlan()).isFalse();
        assertThat(EventKind.RETURN.deservesAPlan()).isFalse();
        assertThat(EventKind.OTHER.deservesAPlan()).isFalse();
    }

    /**
     * Chi ha appena segnato la data di una gara può aver voluto solo segnarla. Spedirlo d'ufficio su
     * un modulo da cinque campi che non ha chiesto è il modo più rapido di fargli evitare il
     * calendario la prossima volta.
     */
    @Test
    @DisplayName("è un'offerta, non un dirottamento: si resta dov'era")
    void itOffersInsteadOfRedirecting() throws IOException {
        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");

        /*
          L'ASSENZA SI CERCA DENTRO IL METODO CHE SEGNA, non su tutto il file. Cercata sul file
          intero, questa riga e' diventata rossa il giorno in cui una GARA TOLTA dal recap di
          "Preparazione gare" ha avuto il suo ritorno - "redirect:/programma#gare" - che con l'offerta
          di un piano non c'entra niente. E' la trappola di casa nella sua forma piu' comune: un
          controllo su un'assenza pesca la parola dovunque sia scritta.
        */
        int adds = controller.indexOf("public String add(");
        String writing = controller.substring(adds, controller.indexOf("public String edit("));

        // Il ritorno adesso e' la carta delle gare - "ora apre il form in homepage e non va bene,
        // deve rimandare alla sezione dedicata" - cioe' il riquadro che si e' appena usato. Quello
        // che questa prova sorveglia non e' cambiato: si torna DOVE SI ERA, e non si finisce sul
        // costruttore del piano, che e' il dirottamento. A distinguerli e' il parametro: e'
        // ?evento=<id> ad aprire il modulo del programma sulla gara appena segnata, ed e' l'offerta
        // a portarlo, non il salvataggio.
        assertThat(writing)
                .as("dopo aver segnato una data si torna al riquadro che la elenca, sempre")
                .contains("return \"redirect:/programma#gare\";")
                .as("e non si viene spediti sul modulo del programma")
                .doesNotContain("evento=");
    }

    @Test
    @DisplayName("l'offerta porta con sé l'evento, così la data non si batte due volte")
    void theOfferCarriesTheEvent() throws IOException {
        String fragment = read(EVENTS);
        int offer = fragment.indexOf("th:fragment=\"eventOffer\"");
        assertThat(offer)
                .as("l'offerta e' un frammento suo: sta nella carta delle gare, fuori dal foglio")
                .isGreaterThan(0);
        assertThat(read(PROGRAMME))
                .as("e la pagina delle gare la include, perche' /events rimanda sempre li'")
                .contains("~{fragments/athlete-events :: eventOffer}");

        assertThat(fragment)
                .as("compare solo quando c'è qualcosa da preparare")
                .contains("th:if=\"${programmeOffer}\"");
        assertThat(fragment)
                .as("e il link porta l'id della gara alla pagina del programma")
                .contains("@{/programma(evento=${programmeOffer})}");
    }

    /**
     * Una gara segnata e una gara preparata sono lo stesso giorno. Due righe scollegate sono il modo
     * in cui diventano due giorni diversi, il giorno in cui una delle due si sposta.
     */
    @Test
    @DisplayName("e il foglio lo rimanda indietro, così il programma va verso quella gara")
    void theFormSendsTheEventBack() throws IOException {
        String page = read(EVENTS);

        assertThat(page).contains("name=\"eventId\"");
        assertThat(page)
                .as("con una riga che dice per cosa si sta costruendo")
                .contains("#{programme.setup.forEvent(${fromEvent.title()})}");
    }

    /**
     * In questo foglio {@code .alert-success} è un avviso a comparsa: fisso in cima e sfumato dopo
     * quattro secondi. È la forma giusta per «salvato» e quella sbagliata per un'offerta con dentro
     * un bottone — il bottone sparirebbe mentre lo si sta guardando. Era già costato una volta, sul
     * messaggio dopo la registrazione, ed è il motivo per cui {@code .alert-notice} esiste.
     */
    @Test
    @DisplayName("l'offerta resta in pagina invece di sfumare via col suo bottone")
    void theOfferDoesNotFadeAway() throws IOException {
        String fragment = read(EVENTS);
        int offer = fragment.indexOf("${programmeOffer}");
        String tag = fragment.substring(fragment.lastIndexOf('<', offer), offer);

        assertThat(tag)
                .as("un toast si porterebbe via anche il bottone")
                .contains("alert-notice")
                .doesNotContain("alert-success");

        int forEvent = read(EVENTS).indexOf("programme.setup.forEvent");
        String line = read(EVENTS).substring(
                read(EVENTS).lastIndexOf('<', forEvent), forEvent);
        assertThat(line)
                .as("e nemmeno la riga che dice per quale gara si sta costruendo")
                .contains("alert-notice");
    }

    @Test
    @DisplayName("le parole dell'offerta ci sono nei due bundle")
    void theWordsExist() {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.ITALIAN)) {
            ResourceBundle bundle = ResourceBundle.getBundle("messages", locale);
            for (String key : List.of("event.offerProgramme", "event.offerProgramme.yes",
                    "programme.setup.forEvent")) {
                assertThat(bundle.getString(key)).as(key + " in " + locale).isNotBlank();
            }
        }
    }
}
