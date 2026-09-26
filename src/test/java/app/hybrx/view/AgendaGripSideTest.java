package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un cerchio, due gesti: un tocco apre la scheda, un trascinamento sposta la seduta.
 *
 * <p><b>Come ci si e' arrivati.</b> La presa era nata perche' non si dovesse distinguere niente: si
 * trascinava dai puntini e si toccava il resto, e la regola di allora era dove metterli — <i>"i
 * comandi per spostare i giorni devono stare a destra non a sinistra"</i>. Poi la settimana e'
 * diventata sette colonne — <i>"anziche' le sedute in verticale da spostare (scomodo) metti dei
 * blocchi orizzontali come in home"</i> — e in una colonna larga quaranta pixel due bersagli uno
 * sotto l'altro sono due bersagli piccoli: <i>"togli pallini di spostamento e metti un piccolo
 * reminder «tocca e trascina le icone per spostare gli allenamenti»"</i>.
 *
 * <p><b>Cosa tiene ferma questa classe, adesso.</b> Tre cose, e tutte e tre sono il modo in cui i
 * due gesti restano due:
 *
 * <ol>
 *   <li>a separarli e' <b>quanto il dito si muove</b>, non quanto resta fermo — una pressione lunga
 *       si prova una volta e poi non la si aspetta piu';
 *   <li>un trascinamento <b>non deve anche aprire</b> la scheda, e a spuntare la casella non e' il
 *       pointerup ma il click che lo segue, che va fermato a parte e in cattura;
 *   <li>il gesto deve poter partire su un telefono, cioe' {@code touch-action: none} sul cerchio —
 *       e <b>solo</b> sul cerchio, se no la pagina non si scorre piu' toccando un giorno.
 * </ol>
 *
 * <p>La regola dei puntini disegnati dal foglio di stile invece che scritti nel documento non e'
 * sparita con la presa dell'agenda: vale ancora per la settimana proposta e per la libreria delle
 * schede, ed e' li' che questa classe la sorveglia adesso.
 */
class AgendaGripSideTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * I commenti nominano il difetto che si evita, quindi una ricerca sul file grezzo trova il
     * discorso invece del codice — e qui si cercano proprio delle assenze, che e' il caso in cui
     * quel difetto morde piu' forte.
     */
    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String withoutCodeComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    @Test
    @DisplayName("nella settimana non c'e' piu' una presa: si trascina l'icona")
    void thereIsNoGripLeftInTheAgenda() throws IOException {
        assertThat(withoutMarkupComments(read(PAGE)))
                .as("i pallini sono stati tolti dalla colonna")
                .doesNotContain("agenda-grip");
        assertThat(withoutCodeComments(read(CSS)))
                .as("e con loro la regola che li disegnava")
                .doesNotContain(".agenda-grip");
        assertThat(withoutMarkupComments(read(PAGE)))
                .as("quello che si trascina e' il cerchio, che e' anche l'etichetta della scheda")
                .contains("<label class=\"agenda-disc\"");
    }

    /**
     * La soglia, e non un tempo di pressione. Sei pixel perche' un dito appoggiato su un vetro non
     * sta mai del tutto fermo: sotto quella misura il tocco resta un tocco.
     */
    @Test
    @DisplayName("a distinguere i due gesti e' quanto il dito si muove")
    void theTwoGesturesAreToldApartByDistance() throws IOException {
        String js = withoutCodeComments(read(JS));

        // Il modulo del trascinamento e' il SECONDO che si ancora alla griglia: il primo e' quello
        // che accende il cerchio quando la scheda si apre. lastIndexOf, non indexOf - vedi la stessa
        // trappola in PlanProposalTest.
        int module = js.lastIndexOf("document.querySelector('.agenda-week')");
        assertThat(module).as("il modulo della settimana prenotata").isGreaterThan(0);
        String block = js.substring(module);

        assertThat(block)
                .as("una soglia in pixel, non un cronometro")
                .contains("var TO_DRAG =")
                .contains("Math.abs(event.clientX - startX)");
        assertThat(block)
                .as("il trascinamento comincia solo quando la soglia e' passata")
                .contains("beginDrag(pending);");
    }

    /**
     * Il cerchio e' un {@code <label for>}: se il click che segue il trascinamento arrivasse, ogni
     * spostamento aprirebbe anche la scheda della seduta appena spostata. Fermarlo in cattura e non
     * in risalita, perche' il browser lo consegna all'etichetta prima di farlo risalire. E non piu'
     * {@code once}: col dito il click dopo un trascinamento non arriva, e l'ascolto si mangiava il
     * tocco dopo - che si disarmi da solo lo tiene {@link TheTapAfterADragArrivesTest} (26/09).
     */
    @Test
    @DisplayName("un trascinamento non apre anche la scheda")
    void aDragDoesNotAlsoOpenThePanel() throws IOException {
        String js = withoutCodeComments(read(JS));

        assertThat(js).contains("function swallowNextClick()");
        assertThat(js)
                .as("in cattura")
                .containsPattern("document\\.addEventListener\\('click', \\w+, true\\)");
        int drop = js.indexOf("swallowNextClick();");
        assertThat(drop).as("chiamato al rilascio, dopo un trascinamento vero").isGreaterThan(0);
    }

    /**
     * Senza {@code touch-action: none} il browser si prende il movimento per scorrere e il
     * trascinamento non parte mai su un telefono; messo sulla colonna, la pagina non si potrebbe
     * piu' scorrere toccando un giorno. Sta sul cerchio, che e' largo trenta pixel.
     */
    @Test
    @DisplayName("il gesto parte sul telefono, e la pagina continua a scorrersi")
    void theGestureWorksOnAPhoneWithoutFreezingTheScroll() throws IOException {
        // Senza commenti: questa prova taglia il blocco alla prima graffa chiusa, e il commento che
        // spiega perche' il margine del <label> va azzerato contiene "label { margin: ... }" - cioe'
        // proprio una graffa chiusa, tre righe prima della fine vera della regola.
        String css = withoutCodeComments(read(CSS));

        int rule = css.indexOf(".agenda-disc {");
        assertThat(rule).isGreaterThan(0);
        String block = css.substring(rule, css.indexOf('}', rule));
        assertThat(block).contains("touch-action: none");

        int day = css.indexOf(".agenda-day {");
        assertThat(css.substring(day, css.indexOf('}', day)))
                .as("e non sulla colonna, se no la settimana e' una zona morta per lo scorrimento")
                .doesNotContain("touch-action");
    }

    /**
     * E il promemoria, perche' un cerchio che si trascina non ha piu' niente addosso che lo dica.
     * Una funzione che non si vede non esiste.
     */
    @Test
    @DisplayName("la pagina dice che le icone si trascinano")
    void thePageSaysTheIconsCanBeDragged() throws IOException {
        assertThat(withoutMarkupComments(read(PAGE)))
                .contains("class=\"muted agenda-hint\" th:text=\"#{planned.week.hint}\"");
        assertThat(Files.readString(
                        Path.of("src/main/resources/messages_it.properties"), StandardCharsets.UTF_8))
                .as("l'avviso deve nominare TUTTI E DUE i gesti: il dito sposta un allenamento,"
                        + " le frecce cambiano settimana - e da quando lo scorrimento col dito e'"
                        + " stato tolto da questa pagina, dire solo il primo lascia le frecce senza"
                        + " nessuno che le annunci")
                .contains("planned.week.hint=Tocca e sposta")
                .contains("premi le frecce per scorrere le settimane");
    }

    /**
     * I puntini, dove ci sono ancora, li disegna il foglio di stile.
     *
     * <p>Il contenuto di uno pseudo-elemento non fa parte del documento, quindi sotto il dito non
     * c'e' testo che una pressione lunga possa selezionare — il gesto che apriva "Copia | Cerca con
     * Google" sopra la settimana mentre il trascinamento andava avanti sotto. L'agenda non ha piu'
     * una presa; la settimana proposta e la libreria delle schede si', e la regola e' la loro.
     */
    @Test
    @DisplayName("i puntini che restano vengono dal foglio di stile, non dal documento")
    void theDotsAreDrawnRatherThanWritten() throws IOException {
        String css = read(CSS);
        assertThat(css)
                .as("e sono una regola sola: l'agenda ne aveva una terza, e non c'e' piu'")
                .contains(".proposal-grip::before,\n.plan-grip::before { content: \"\\28FF\"; }");
        assertThat(withoutMarkupComments(read(
                        Path.of("src/main/resources/templates/training/weekly.html"))))
                .as("scritta vuota nel documento: il carattere lo mette il foglio di stile")
                .contains("<span class=\"proposal-grip\" aria-hidden=\"true\"\n")
                .contains("th:attr=\"title=#{planned.propose.dragHint}\"></span>");
    }
}
