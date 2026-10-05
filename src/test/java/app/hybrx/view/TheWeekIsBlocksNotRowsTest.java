package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La settimana prenotata e' una fila di blocchi, e ogni giorno ha il suo piu'.
 *
 * <p><b>Chiesto cosi':</b> <i>"Anziche' le sedute in verticale da spostare (scomodo) metti dei
 * blocchi orizzontali come in home, col comando per spostare le singole icone degli allenamenti nei
 * vari giorni"</i> e <i>"ogni giorno ha icona + per programmare manualmente un allenamento"</i>.
 *
 * <p>Sette righe alte una seduta l'una erano uno schermo e mezzo: portare il lungo dal sabato al
 * mercoledi' voleva dire trascinare oltre il bordo e aspettare che la pagina scorresse da sola, con
 * la seduta invisibile sotto il dito. In colonna il tragitto sta dentro uno schermo.
 */
class TheWeekIsBlocksNotRowsTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * Le colonne <b>non sono sempre sette</b>: la griglia parte da oggi, perche' qui si programma e
     * un martedi' passato non si sposta piu'. Con sette tracce fisse la domenica avrebbe una colonna
     * disegnata e sei corsie vuote a destra, quindi le colonne rimaste si dividono la larghezza.
     *
     * <p>E il minimo a zero: il minimo implicito di {@code 1fr} e' {@code min-content}, quindi la
     * parola "RIPOSO" dentro a una colonna vuota teneva tutte le colonne larghe quanto lei e la
     * griglia usciva dalla carta - sette giorni disegnati, cinque visibili. Trovato guardandola.
     */
    @Test
    @DisplayName("la settimana e' una griglia di colonne che si dividono la larghezza")
    void theWeekIsAGridOfColumns() throws IOException {
        String css = read(CSS);

        int rule = css.indexOf(".agenda-week {");
        assertThat(rule).isGreaterThan(0);
        String block = css.substring(rule, css.indexOf('}', rule));

        assertThat(block).contains("display: grid").contains("grid-auto-flow: column");
        assertThat(block)
                .as("minmax(0, 1fr): con 1fr nudo la colonna non scende sotto il suo contenuto e la"
                        + " griglia esce dalla carta")
                .contains("grid-auto-columns: minmax(0, 1fr)");
    }

    /**
     * Il piu' porta dove porta la casella del calendario, con il giorno gia' dentro: al foglio
     * «Nuova seduta» di {@code /programmazione}, dove l'inserimento a mano vive da quando la pagina
     * si e' divisa in due, ed e' uno solo (dal 26/09 un foglio a due passi, che arriva aperto su quel
     * giorno). Due moduli per scrivere la stessa riga sono due posti in cui aggiungere un campo, e il
     * secondo lo si scorda. Resa: l'indirizzo che conta e' quello che la pagina scrive.
     */
    @Test
    @DisplayName("ogni giorno non passato ha un +, e porta al foglio «Nuova seduta» su quel giorno")
    void everyDayCarriesAPlus() {
        String page = AgendaPages.planned(model -> { });

        java.util.List<String> pluses = new java.util.ArrayList<>();
        java.util.regex.Matcher plus = java.util.regex.Pattern
                .compile("<a class=\"agenda-add\"[^>]*href=\"([^\"]*)\"").matcher(page);
        while (plus.find()) {
            pluses.add(plus.group(1));
        }
        assertThat(pluses)
                .as("non sui giorni passati (lunedi' e martedi'): all'indietro non si programma, e"
                        + " un comando che rifiuta ogni pressione e' peggio di nessun comando")
                .containsExactly(java.util.stream.IntStream.range(0, 5)
                        .mapToObj(n -> "/programmazione?nuova=" + AgendaPages.OGGI.plusDays(n) + "&amp;da=agenda#nuova-seduta")
                        .toArray(String[]::new));
        // Lo stesso posto in cui porta la casella libera del mese: un foglio solo.
        assertThat(page).contains("href=\"/programmazione?nuova=" + AgendaPages.OGGI.plusDays(2)
                + "&amp;da=agenda#nuova-seduta\"");
    }

    /**
     * <b>Un giorno passato mostra cosa e' successo, e niente su cui premere.</b>
     *
     * <p><i>"Mostra sempre settimana intera con attivita' completate come in homepage."</i> La
     * griglia partiva da oggi, e al sabato restavano due colonne: la settimana appena fatta non si
     * vedeva da nessuna parte di questa pagina.
     *
     * <p>Quello che rende possibile rimettere i giorni passati e' che <b>non mostrano piu' il
     * programma</b>: niente cerchio-etichetta che apre una scheda, niente campo del giorno da
     * salvare, niente "+". Erano stati tolti esattamente per questo — <i>una riga che occupa spazio
     * e rifiuta ogni gesto</i> — e rimetterli com'erano riporterebbe quel difetto.
     */
    @Test
    @DisplayName("un giorno passato porta il consuntivo, non comandi")
    void aPastDayCarriesTheRecordAndNoControls() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        int past = page.indexOf("th:if=\"${slot.isPast(today)}\"");
        assertThat(past).as("il ramo del giorno passato c'e'").isNotNegative();
        String column = page.substring(past, page.indexOf("</th:block>", past));

        assertThat(column)
                .as("le stesse sagome della home, con la spunta su quelle fatte")
                .contains("th:each=\"sport : ${slot.recorded()}\"")
                .contains("th:if=\"${sport.done()}\"")
                .contains("${sport.missed()} ? 'agenda-disc-missed'")
                .as("e nessuna presa: non e' un <label> che apre una scheda")
                .doesNotContain("<label")
                .doesNotContain("agenda-day-field");

        assertThat(page)
                .as("le sedute si disegnano solo dove si puo' ancora fare qualcosa")
                .contains("th:each=\"booked : ${slot.sessions()}\" th:unless=\"${slot.isPast(today)}\"")
                .as("e nessuna scheda per un giorno passato: sarebbe markup irraggiungibile,"
                        + " perche' l'etichetta che la apre non c'e' piu'")
                .contains("<th:block th:unless=\"${slot.isPast(today)}\">");
    }

    /**
     * Il piu' e' l'ultimo elemento della colonna e ci deve restare.
     *
     * <p>Segnalato cosi': <i>"spostando una seduta il + si sposta, deve rimanere fisso sotto"</i> —
     * e non era il piu' a muoversi, era la seduta a scavalcarlo. Il rilascio faceva
     * {@code appendChild}, quindi una seduta lasciata cadere finiva in coda al giorno, cioe' dopo di
     * lui.
     *
     * <p>Il foglio di stile non poteva rimediare: {@code margin-top: auto} spinge il piu' in basso ma
     * non lo rimette in coda all'ordine del documento, e {@code order} avrebbe separato ordine visivo
     * e ordine del documento proprio nel modulo che sposta elementi nel documento.
     */
    @Test
    @DisplayName("una seduta lasciata cadere si mette prima del +, non dopo")
    void aDroppedSessionLandsBeforeThePlus() throws IOException {
        String js = Files.readString(
                Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);

        assertThat(js)
                .as("era day.appendChild(item), che lo metteva in coda al giorno")
                .contains("day.insertBefore(item, day.querySelector('.agenda-add'));");
        assertThat(js.replaceAll("(?s)/\\*.*?\\*/", ""))
                .as("e non e' rimasto un appendChild da nessun'altra parte in questo modulo")
                .doesNotContain("day.appendChild(item)");

        String css = Files.readString(
                Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        int rule = css.indexOf(".agenda-add {");
        assertThat(rule).isGreaterThan(0);
        assertThat(css.substring(rule, css.indexOf('}', rule)))
                .as("in fondo alla colonna, cosi' i piu' dei sette giorni stanno su una riga sola")
                .contains("margin-top: auto");
    }

    /**
     * Il campo nascosto resta dentro la seduta e agganciato al modulo del salva per id, perche' e'
     * quello che il trascinamento riscrive - e il salvataggio parte in un post solo, come prima.
     */
    @Test
    @DisplayName("la seduta porta ancora il giorno in cui finira'")
    void theSessionStillCarriesItsDay() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page)
                .contains("class=\"agenda-day-field\" form=\"agenda-moves\"")
                .contains("th:name=\"'day-' + ${booked.id()}\"");
        assertThat(page)
                .as("e la colonna dice a quale giorno appartiene, che e' cio' che il trascinamento"
                        + " legge per sapere dove e' stata lasciata")
                .contains("data-day=${slot.day()}, data-past=${slot.isPast(today)}");
    }

    /**
     * La tendina dei giorni e' uscita dalla seduta insieme alla scheda, quindi lo script non puo'
     * piu' trovarla salendo: la ritrova dall'id, che e' l'unica cosa che le due meta' hanno in
     * comune. Senza, il campo nascosto e la tendina direbbero due giorni diversi e a vincere sarebbe
     * quello che il server legge per ultimo.
     */
    @Test
    @DisplayName("la tendina fuori dalla seduta resta legata a lei dall'id")
    void thePickerOutsideTheSessionIsStillTiedToIt() throws IOException {
        String page = withoutMarkupComments(read(PAGE));
        String js = read(Path.of("src/main/resources/static/js/app.js"));

        assertThat(page).contains("th:attr=\"data-session=${booked.id()}\"");
        // Dall'id e non piu' discendendo dal modulo: da quando i tre comandi stanno in fila la
        // tendina e' uscita anche dal proprio modulo, agganciata per attributo form. L'id e' la sola
        // cosa che le tre meta' - cerchio, tendina e modulo - hanno in comune. Dal taglio 3 la
        // tendina sta nel frammento del pannello (fragments/planned-actions :: panel).
        assertThat(js).contains("document.getElementById('to-' + item.dataset.session)");
        // Che la tendina dichiari il suo modulo lo tiene la pagina resa
        // (TheSessionPanelIsTheSheetTest.theThreeCommandsShareOneRow...): qui una seconda lettura
        // dello stesso fatto sul sorgente era un doppione (verifica delle prove, 26/09).
        assertThat(js)
                .as("e l'invio della tendina si ascolta sul documento: partendo da sotto la griglia"
                        + " non passa piu' per .agenda-week salendo")
                .contains("document.addEventListener('submit', function (event) {");
    }
}
