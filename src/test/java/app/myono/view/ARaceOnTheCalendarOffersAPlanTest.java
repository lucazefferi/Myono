package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.model.EventKind;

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
 * chiedergli se creare un piano di allenamento apposta e portarlo a questa schermata."</i> E dal 03/10
 * (Luca): <i>«ogni volta che l'utente crea un nuovo evento o un nuovo piano, gli deve venire chiesto se
 * vuole collegarli tra di loro o no»</i> - per ogni tipo di data, non solo gara e test.
 *
 * <p>Due cose vanno tenute ferme insieme, e sono entrambe scelte che si perdono facilmente in un
 * riordino: che sia <b>una domanda e non un dirottamento</b>, e che la domanda porti con sé la data, così
 * il piano nuovo nasce già collegato.
 */
class ARaceOnTheCalendarOffersAPlanTest {

    private static final Path EVENTS =
            Path.of("src/main/resources/templates/fragments/athlete-events.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/myono/controller/AthleteEventController.java");
    private static final Path PROGRAMME =
            Path.of("src/main/resources/templates/training/programme.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * Un intervento chirurgico è una data <em>da cui</em> ci si allontana, un rientro un punto da
     * cui si riparte piano: un piano si collega a loro, ma non finisce lì. Solo una gara e un test sono
     * la fine del piano che li prepara ({@code PlanBookService.create}).
     */
    @Test
    @DisplayName("solo una gara e un test sono la fine di un piano")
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
    @DisplayName("la domanda porta con sé la data, così il piano nasce gia' collegato")
    void theQuestionCarriesTheEvent() throws IOException {
        String fragment = read(EVENTS);
        int sheet = fragment.indexOf("th:fragment=\"eventLinkSheet\"");
        assertThat(sheet)
                .as("la domanda e' un frammento suo: sta nella carta delle gare, fuori dal foglio della data")
                .isGreaterThan(0);
        assertThat(read(PROGRAMME))
                .as("e la pagina delle gare la include, perche' /events rimanda sempre li'")
                .contains("~{fragments/athlete-events :: eventLinkSheet}");

        String question = fragment.substring(sheet, fragment.indexOf("</th:block>", sheet));
        assertThat(question)
                .as("compare solo dopo una data salvata")
                .contains("th:if=\"${linkEvent != null}\"")
                .as("e manda la data e la risposta")
                .contains("th:action=\"@{/piani/collega-evento}\"")
                .contains("name=\"evento\" th:value=\"${linkEvent}\"")
                .contains("value=\"nuovo\"").contains("value=\"no\"");
    }

    /**
     * In questa pagina {@code .alert-success} è un avviso a comparsa: fisso in cima e sfumato dopo
     * quattro secondi. È la forma giusta per «salvato» e quella sbagliata per una domanda con dentro
     * le risposte. Era l'avviso dell'offerta di prima ({@code .alert-notice}); dal 03/10 è un foglio.
     */
    @Test
    @DisplayName("la domanda e' un foglio, non un avviso che sfuma")
    void theQuestionDoesNotFadeAway() throws IOException {
        String fragment = read(EVENTS);
        int sheet = fragment.indexOf("th:fragment=\"eventLinkSheet\"");
        String question = fragment.substring(sheet, fragment.indexOf("</th:block>", sheet));

        assertThat(question)
                .contains("<dialog class=\"checkin-dialog\"")
                .contains("data-sheet-autoopen")
                .doesNotContain("alert-success");
    }

    @Test
    @DisplayName("le parole della domanda ci sono nei due bundle, una per tipo di data")
    void theWordsExist() {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.ITALIAN)) {
            ResourceBundle bundle = ResourceBundle.getBundle("messages", locale);
            for (EventKind kind : EventKind.values()) {
                String key = "trainingPlan.eventLink.title." + kind.messageSuffix();
                assertThat(bundle.getString(key)).as(key + " in " + locale).isNotBlank();
            }
            for (String key : List.of("trainingPlan.eventLink.saved", "trainingPlan.eventLink.new", "trainingPlan.eventLink.no",
                    "trainingPlan.eventLink.submit")) {
                assertThat(bundle.getString(key)).as(key + " in " + locale).isNotBlank();
            }
        }
    }
}
