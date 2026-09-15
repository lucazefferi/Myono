package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nella settimana si apre una seduta alla volta, e si vede quale.
 *
 * <p><b>Chiesto così:</b> <i>"Devi poter aprire e vedere i dettagli solo di una seduta alla volta,
 * comandi salta, elimina e chiudi editor. La icona della seduta che sto modificando si deve
 * evidenziare nella settimana, chiudendo editor si toglie evidenziazione. Messaggio che dice che
 * puoi modificare solo una seduta alla volta."</i>
 *
 * <p>Erano caselle di spunta, quindi indipendenti: aprendone tre si scorreva una colonna di moduli
 * tutti uguali — tre «Sposta», tre «Salta», tre «Elimina» — e quale fosse di chi lo diceva solo
 * l'intestazione, già scorsa via in alto. <b>Premere «Elimina» nel pannello sbagliato non è un
 * fastidio, è una seduta cancellata.</b>
 */
class OneSessionAtATimeTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String withoutCodeComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    /**
     * La mutua esclusione sta <b>nel tipo di controllo</b>, non in uno script: un gruppo di radio
     * apre uno e chiude l'altro perché il browser non sa fare altrimenti. Una regola imposta dal
     * controllo non si può dimenticare di applicare in un ramo.
     */
    @Test
    @DisplayName("i pannelli sono un gruppo di radio, non caselle indipendenti")
    void thePanelsAreOneRadioGroup() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page)
                .as("erano caselle di spunta, e tre aperte erano tre moduli identici da distinguere")
                .doesNotContain("<input type=\"checkbox\" class=\"agenda-manage-toggle\"");
        assertThat(page)
                .contains("<input type=\"radio\" name=\"agenda-open\" class=\"agenda-manage-toggle\"")
                .contains("th:id=\"'manage-' + ${booked.id()}\"");
    }

    /**
     * Un radio non si toglie premendolo di nuovo, si sposta: senza un radio «nessuno» la pagina
     * avrebbe sempre un pannello aperto, dal primo tocco in poi. È quello che rende richiudibile un
     * pannello che, aperto, copre la settimana a cui si riferisce.
     */
    @Test
    @DisplayName("c'è un radio «nessuno», scelto all'inizio, ed è quello che chiude")
    void thereIsANoneRadioAndTheCloseLabelPointsAtIt() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        int none = page.indexOf("id=\"agenda-open-none\"");
        assertThat(none).as("il radio «nessuno» c'è").isGreaterThan(0);
        // Scelto quando NON si arriva da un riquadro della home: se ci si arriva, a nascere aperta
        // e' la seduta che il collegamento porta con se'. Vedi TapADayOnTheHomeTest.
        assertThat(page).contains("class=\"agenda-manage-toggle\" th:checked=\"${openSession == null}\"");
        assertThat(none)
                .as("e viene prima dei pannelli, come tutti gli altri del gruppo")
                .isLessThan(page.indexOf("th:id=\"'manage-' + ${booked.id()}\""));

        assertThat(page)
                .as("«chiudi editor» è un'etichetta che sceglie quel radio")
                .contains("<label class=\"agenda-panel-close\" for=\"agenda-open-none\"")
                .contains("th:text=\"#{planned.session.close}\"");
    }

    /**
     * In fondo e da solo. Sopra ci sono i comandi che fanno qualcosa alla seduta — spostarla,
     * saltarla, cancellarla — e questo non le fa niente: chiude e basta. In mezzo a loro sarebbe il
     * bottone che si preme credendo di chiudere.
     */
    @Test
    @DisplayName("il chiudi viene dopo i comandi che agiscono, non in mezzo a loro")
    void theCloseComesAfterTheCommandsThatAct() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        int actions = page.indexOf("~{fragments/planned-actions :: actions(${booked}");
        int close = page.indexOf("class=\"agenda-panel-close\"");
        assertThat(actions).isGreaterThan(0);
        assertThat(close).isGreaterThan(actions);
    }

    /**
     * Il messaggio sta dentro al pannello, dove si legge nel momento in cui serve: quando si sta per
     * toccare un secondo cerchio. Sopra la griglia sarebbe una riga da leggere ogni volta per una
     * cosa che succede solo a pannello aperto.
     */
    @Test
    @DisplayName("il pannello dice che se ne apre una alla volta")
    void thePanelSaysItIsOneAtATime() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page).contains("th:text=\"#{planned.session.oneAtATime}\"");
        assertThat(Files.readString(
                        Path.of("src/main/resources/messages_it.properties"), StandardCharsets.UTF_8))
                .contains("planned.session.oneAtATime=Una seduta alla volta");
    }

    /**
     * Il giorno davanti alla disciplina: da quando se ne apre una sola, questa riga è l'unico posto
     * in cui si legge <b>su quale giorno</b> si sta lavorando.
     */
    @Test
    @DisplayName("l'intestazione del pannello nomina il giorno")
    void theHeadingNamesTheDay() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page).contains("<span class=\"agenda-panel-day\"");
        assertThat(page).contains("${slot.dayName(#locale)} + ' ' + ${slot.dayLabel()}");
    }

    /**
     * <i>"Sposta, salta ed elimina sulla stessa riga."</i>
     *
     * <p>Erano su tre righe perché sono tre <b>moduli</b> — tre azioni diverse sul server — e tre
     * moduli si mettono in fila solo se sono fratelli nella stessa riga. Uno di loro, quello dello
     * sposta, si portava dietro anche la tendina dei giorni: perciò la tendina è uscita dal proprio
     * modulo e ci si aggancia per attributo {@code form}, lo stesso meccanismo del salva in
     * sovraimpressione.
     *
     * <p>«Modifica» resta fuori e sotto: non è un'azione ma un modulo che si apre, e in fila con gli
     * altri tre sarebbe il quarto bottone che invece di fare qualcosa scopre sei campi.
     */
    @Test
    @DisplayName("sposta, salta ed elimina stanno sulla stessa riga")
    void theThreeCommandsShareOneRow() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        int row = page.indexOf("<div class=\"agenda-panel-controls\">");
        assertThat(row).as("la riga c'è").isGreaterThan(0);
        int end = page.indexOf("</div>", page.indexOf("planned-actions :: actions", row));
        String inside = page.substring(row, end);

        assertThat(inside)
                .as("lo sposta e gli altri due sono dentro la stessa riga")
                .contains("class=\"agenda-move\"")
                .contains("~{fragments/planned-actions :: actions(${booked}");
        assertThat(inside)
                .as("e la tendina non è dentro il modulo dello sposta: si porterebbe dietro la riga")
                .doesNotContain("<select");
        assertThat(page)
                .as("ci si aggancia per attributo form, come il salva in sovraimpressione")
                .contains("th:attr=\"form='move-' + ${booked.id()}\"")
                .contains("th:id=\"'move-' + ${booked.id()}\"");

        String css = withoutCodeComments(read(CSS));
        assertThat(css)
                .as("il gruppo che arriva dal frammento condiviso diventa parte della riga")
                .contains(".agenda-panel-controls > .planned-actions { display: contents; }");
    }

    /**
     * <i>"Quando apro un'attività deve dirmi cosa è previsto nell'allenamento (ripetute, lungo,
     * lento ecc), come nell'altra foto, stesso formato. E deve essere in grassetto data e cosa è
     * previsto."</i>
     *
     * <p>È la nota della seduta — quella che il generatore ci scrive dentro quando porta il programma
     * sul calendario. La lista in fondo alla pagina la mostrava già; il pannello no, quindi aprendo
     * una seduta si leggeva «Corsa 5 km» e per sapere <b>quale</b> corsa bisognava scorrere fino in
     * fondo e ritrovarla.
     */
    @Test
    @DisplayName("il pannello dice cosa è previsto, e lo dice in grassetto come il giorno")
    void thePanelSaysWhatTheSessionIs() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page)
                .contains("<p class=\"agenda-panel-plan\" th:if=\"${booked.hasNote()}\"")
                .contains("th:text=\"${booked.note()}\"");

        String css = withoutCodeComments(read(CSS));
        for (String rule : new String[] { ".agenda-panel-plan {", ".agenda-panel-day {" }) {
            int at = css.indexOf(rule);
            assertThat(at).as(rule).isGreaterThan(0);
            assertThat(css.substring(at, css.indexOf('}', at)))
                    .as(rule + " in grassetto")
                    .contains("font-weight: 6");
        }
    }

    /**
     * L'evidenziazione è in JavaScript, e non per scelta: il radio sta <b>sotto</b> la griglia e
     * nessun combinatore CSS guarda all'indietro. Spostare i radio sopra la settimana li
     * staccherebbe dal pannello che aprono, e l'apertura — che è la funzione — tornerebbe a dipendere
     * da uno script. Meglio il contrario: la funzione senza script, l'evidenziazione con.
     */
    @Test
    @DisplayName("il cerchio della seduta aperta si accende, e si spegne chiudendo")
    void theOpenSessionLightsUpInTheWeek() throws IOException {
        String js = withoutCodeComments(read(JS));

        assertThat(js).contains("document.querySelector('.agenda-panels')");
        assertThat(js)
                .as("su change del gruppo: cambia anche per il chiudi, per la tastiera e per il"
                        + " ritorno indietro del browser, e un ascoltatore sui click li perde")
                .contains("panels.addEventListener('change', show);");
        assertThat(js)
                .as("e senza nessun radio scelto non resta acceso niente")
                .contains("var id = open ? open.dataset.session : null;")
                .contains("item.classList.remove('is-editing');");

        String css = withoutCodeComments(read(CSS));
        assertThat(css).contains(".agenda-item.is-editing .agenda-disc {");
        int rule = css.indexOf(".agenda-item.is-editing .agenda-disc {");
        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .as("pieno, non contornato: il contorno è già il dito che passa e il giorno di oggi")
                .contains("background: var(--accent)")
                .as("e l'inchiostro è quello che si legge sul riempimento, non quello della pagina")
                .contains("color: var(--on-accent)");
    }

    /**
     * Salvare chiude l'editor e spegne il cerchio, e non serve una riga per farlo: il salva è un
     * POST che ridisegna la pagina, e la pagina nasce con il radio «nessuno» scelto. Lo stesso vale
     * per «annulla modifiche», che ricarica.
     */
    @Test
    @DisplayName("salvare ricarica, quindi chiude l'editor e spegne il cerchio da sé")
    void savingClosesTheEditorByItself() throws IOException {
        String page = withoutMarkupComments(read(PAGE));
        String js = withoutCodeComments(read(JS));

        assertThat(page)
                .as("il salva è un modulo, quindi una pagina nuova")
                .contains("<form id=\"agenda-moves\" th:action=\"@{/planned/move}\" method=\"post\"></form>");
        assertThat(js)
                .as("e l'annulla ricarica, che è la stessa cosa per la pagina")
                .contains("location.reload();");
    }
}
