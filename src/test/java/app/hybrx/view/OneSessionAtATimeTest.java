package app.hybrx.view;

import static app.hybrx.view.AgendaPages.LUNEDI;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlannedSessionView;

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
 *
 * <p>Dal 26/09 (taglio 3) il pannello è disegnato come il foglio del mock 03b, ma resta un radio:
 * le prove sul markup rendono la pagina, e quelle sullo script e sul foglio di stile ne leggono i
 * fatti. Il resto del pannello - la testata, i numeri, la fila dei comandi - lo tiene
 * {@link TheSessionPanelIsTheSheetTest}.
 */
class OneSessionAtATimeTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static final PlannedSessionView GIOVEDI = AgendaPages.corsa(LUNEDI.plusDays(3));
    private static final PlannedSessionView SABATO = AgendaPages.corsa(LUNEDI.plusDays(5));
    private static final PlannedSessionView LONTANA = AgendaPages.corsa(LUNEDI.plusDays(20));

    private static String page() {
        return AgendaPages.planned(model -> {
            model.put("agendaWeek", AgendaPages.settimana(GIOVEDI, SABATO));
            model.put("planned", List.of(LONTANA));
        });
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutCodeComments(String source) {
        return source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
    }

    private static List<String> radios(String page) {
        List<String> found = new ArrayList<>();
        Matcher m = Pattern.compile("<input[^>]*class=\"agenda-manage-toggle\"[^>]*>").matcher(page);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }

    /**
     * La mutua esclusione sta <b>nel tipo di controllo</b>, non in uno script: un gruppo di radio
     * apre uno e chiude l'altro perché il browser non sa fare altrimenti. Un gruppo solo in tutto il
     * documento, anche con i pannelli delle sedute fuori da questa settimana.
     */
    @Test
    @DisplayName("i pannelli della settimana sono un gruppo di radio solo; le righe fuori settimana hanno il loro foglio")
    void thePanelsAreOneRadioGroup() {
        List<String> radios = radios(page());

        assertThat(radios).as("«nessuno», giovedì e sabato: la seduta fuori settimana e' un foglio dal basso, non un radio")
                .hasSize(3);
        assertThat(radios).allSatisfy(radio -> assertThat(radio)
                .contains("type=\"radio\"").contains("name=\"agenda-open\""));
    }

    /**
     * Un radio non si toglie premendolo di nuovo, si sposta: senza un radio «nessuno» la pagina
     * avrebbe sempre un pannello aperto, dal primo tocco in poi. La X di ogni pannello è
     * l'etichetta che lo sceglie.
     */
    @Test
    @DisplayName("c'è un radio «nessuno», scelto all'inizio e prima dei pannelli, ed è quello che chiude")
    void thereIsANoneRadioAndTheCrossPointsAtIt() {
        String page = page();
        List<String> radios = radios(page);

        assertThat(radios.get(0)).as("il primo del gruppo").contains("id=\"agenda-open-none\"")
                .contains("checked");
        assertThat(radios.subList(1, radios.size()))
                .allSatisfy(radio -> assertThat(radio).doesNotContain("checked"));
        for (PlannedSessionView session : List.of(GIOVEDI, SABATO)) {
            assertThat(AgendaPages.element(page, "id=\"seduta-" + session.id() + "\""))
                    .as("la X di ogni pannello sceglie «nessuno»")
                    .containsPattern("<label class=\"orb-x\" for=\"agenda-open-none\"[^>]*aria-label=\"Chiudi editor\"");
        }
        assertThat(AgendaPages.element(page, "<dialog class=\"checkin-dialog agenda-dialog\" id=\"seduta-" + LONTANA.id() + "\""))
                .as("e il foglio di una seduta fuori settimana si chiude con la sua X, che e' un collegamento")
                .containsPattern("<a class=\"orb-x\" data-sheet-close\\s+href=\"[^\"]*#fuori\"");
    }

    /**
     * Il messaggio sta dentro al pannello, dove si legge nel momento in cui serve: quando si sta per
     * toccare un secondo cerchio. Con un valore vero: «aprendone un'altra questa si chiude» c'era
     * scritto anche quando la domanda del piano era se il foglio sarebbe diventato modale.
     */
    @Test
    @DisplayName("il pannello dice che se ne apre una alla volta")
    void thePanelSaysItIsOneAtATime() {
        assertThat(AgendaPages.element(page(), "id=\"seduta-" + GIOVEDI.id() + "\""))
                .contains("Una seduta alla volta.");
    }

    /**
     * L'evidenziazione è in JavaScript, e non per scelta: il radio sta <b>sotto</b> la griglia e
     * nessun combinatore CSS guarda all'indietro. Meglio la funzione senza script e l'evidenziazione
     * con, che il contrario.
     */
    @Test
    @DisplayName("il cerchio della seduta aperta si accende, e si spegne chiudendo")
    void theOpenSessionLightsUpInTheWeek() throws IOException {
        String js = withoutCodeComments(read(JS));

        assertThat(js).contains("document.querySelector('.agenda-panels')");
        assertThat(js)
                .as("su change del gruppo, ascoltato sul documento: cambia anche per la X, per la"
                        + " tastiera e per il ritorno indietro del browser, e un pannello fuori"
                        + " settimana manda il change soltanto a se stesso")
                // Dal 01/10 attraverso hybrxPagina, che lo toglie quando la pagina cambia senza ricaricare:
                // e' sempre il documento ad ascoltare.
                .containsPattern("pagina\\.ascolta\\(document, 'change', function \\(event\\) \\{\\s+"
                        + "if \\(event\\.target\\.matches && event\\.target\\.matches\\('\\.agenda-manage-toggle'\\)\\) \\{");
        assertThat(js)
                .as("e senza nessun radio scelto non resta acceso niente")
                .contains("var open = document.querySelector('.agenda-manage-toggle:checked');")
                .contains("var id = open ? open.dataset.session : null;")
                .contains("item.classList.remove('is-editing');");

        String css = withoutCodeComments(read(CSS));
        int rule = css.indexOf(".agenda-item.is-editing .agenda-disc {");
        assertThat(rule).isPositive();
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
        assertThat(page())
                .as("il salva è un modulo, quindi una pagina nuova")
                .containsPattern("<form id=\"agenda-moves\" action=\"/planned/move\" method=\"post\">");
        assertThat(withoutCodeComments(read(JS)))
                .as("e l'annulla ricarica, che è la stessa cosa per la pagina")
                .contains("location.reload();");
    }
}
