package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un record si tocca e si apre il suo foglio, dal basso, con il salva in fondo.
 *
 * <p>Chiesto così: <i>«invece di avere una lista fai una piccola card che occupa tutto lo spazio
 * orizzontale, se cliccata apre dal basso il foglio modifica con un bottone sotto per salvare —
 * stesso flusso di aggiorna e visualizza checkup»</i>, e poi <i>«quando salvi il bottone salva deve
 * avere la stessa animazione salvataggio e poi spunta»</i>.
 *
 * <p><b>«Stesso flusso» vuol dire le stesse classi, non una copia che gli somiglia</b>: è la stessa
 * prova che tiene il foglio della scheda ({@code ThePlanIsReadUntilYouEditItTest}), perché una copia
 * si aggiorna solo dove qualcuno si ricorda che esiste.
 *
 * <p>Quello che questa prova <i>non</i> può vedere è il foglio che si apre davvero: {@code
 * showModal()} dentro a un {@code <details>} aperto, il fondo appoggiato al bordo inferiore, la
 * spunta che si scopre. Quelle sono state misurate rendendo la pagina in Chromium — i numeri
 * (dialogo modale, fondo a 844, spunta larga 18px e opaca) stanno in {@code docs/DECISIONI.md},
 * dove si può rifarle. Qui restano i fatti sul sorgente, che è l'unica cosa per cui una scansione
 * di testo è lo strumento giusto.
 */
class ARecordOpensInASheetTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/history/records.html");
    /** Le tre schermate del gruppo che sono fatte di tessere. Vedi {@link #theWholeGroupIsOneStyle}. */
    private static final Path[] GROUP = {
        Path.of("src/main/resources/templates/history/records.html"),
        Path.of("src/main/resources/templates/history/races.html"),
        Path.of("src/main/resources/templates/history/injuries.html"),
    };
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CHECKIN =
            Path.of("src/main/resources/templates/fragments/daily-check-in.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** I commenti via: spiegano perché una cosa NON c'è, e un `doesNotContain` li trova. */
    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * <i>«Tutte le sezioni sotto storico e record devono avere quello stile.»</i>
     *
     * <p>Tre delle quattro voci del gruppo sono elenchi di cose finite — record, gare e test,
     * infortuni — e sono la stessa cosa vista tre volte: una tessera per riga, con il nome, la
     * riga piccola sotto, un valore a destra e la X; toccarla apre il foglio dal basso.
     *
     * <p><b>La quarta non è qui, ed è voluto:</b> lo storico allenamenti ({@code session/list})
     * porta la stessa tessera dal 22/09, ma toccarne una apre l'allenamento, che è una pagina intera
     * e non sta in un foglio; e dal 26/09 (taglio 5) è passato dal mock prima dei suoi fratelli, con il
     * segno da 40 e i comandi in una colonna loro. Le sue righe le tiene {@code TheHistoryRowsTest}; i
     * tre qui sotto si allineano con il taglio 8. (Fino al 26/09 questo paragrafo diceva che portava
     * le righe {@code .plan-card-*}: non era vero da quattro giorni.)
     */
    @Test
    @DisplayName("le tre schermate del gruppo sono fatte della stessa tessera e dello stesso foglio")
    void theWholeGroupIsOneStyle() throws IOException {
        for (Path page : GROUP) {
            String markup = withoutComments(read(page));
            assertThat(markup)
                    .as("%s: l'elenco e la tessera", page.getFileName())
                    .contains("class=\"record-list\"")
                    .containsPattern("<li class=\"record-tile[^\"]*\"")
                    .as("%s: il bersaglio e' la tessera, e la X e' fuori dal bottone che apre",
                            page.getFileName())
                    .contains("class=\"record-open\"")
                    .contains("class=\"record-erase\"")
                    .as("%s: il foglio e' quello del check-up, salva compreso", page.getFileName())
                    .contains("checkin-dialog")
                    .contains("checkin-save-row")
                    .contains("data-sheet-open")
                    .contains("data-sheet-close")
                    .contains("data-sheet-save");
        }
    }

    @Test
    @DisplayName("il foglio e' quello del check-up, per classi e non per somiglianza")
    void theSheetIsTheCheckUpSheet() throws IOException {
        String markup = withoutComments(read(PAGE));
        String checkUp = read(CHECKIN);

        for (String shared : new String[] {
                "checkin-dialog", "checkin-form", "checkin-dialog-head",
                "checkin-save-row", "checkin-submit", "checkin-save-mark" }) {
            assertThat(markup).as("i record usano ." + shared).contains(shared);
            assertThat(checkUp).as("e il check-up e' dove quella classe e' nata").contains(shared);
        }
    }

    @Test
    @DisplayName("il salva dice «salvataggio…» e scopre la spunta, come quello del check-up")
    void theSaveSaysItIsSaving() throws IOException {
        String markup = withoutComments(read(PAGE));
        String js = read(JS);

        assertThat(markup)
                .as("il bottone si fa riconoscere dallo script, e porta con se' la parola nuova")
                .contains("data-sheet-save")
                .contains("data-saving-label=#{records.saving}")
                .as("e la parola da cambiare e' marcata: cambiarla tutta cancellerebbe la spunta")
                .contains("data-sheet-save-label");
        assertThat(js)
                .contains("salva.classList.add('is-saving')")
                .contains("parola.textContent = salva.dataset.savingLabel")
                .as("in cattura e senza fermare l'invio: un bottone disabilitato prima che il"
                        + " modulo parta e' il modo classico di non spedire niente")
                .doesNotContain("event.preventDefault();\n    salva");
    }

    @Test
    @DisplayName("ogni tessera apre il proprio foglio, e lo chiude")
    void everyTileOpensItsOwnSheet() throws IOException {
        String markup = withoutComments(read(PAGE));
        String js = read(JS);

        assertThat(markup)
                .as("il comando dice quale foglio")
                .contains("data-sheet-open=${foglio}")
                .as("e il foglio si chiama come dice il comando: due espressioni diverse qui"
                        + " vorrebbero dire un tocco che non apre niente, in silenzio")
                .contains("th:id=\"${foglio}\"")
                .contains("data-sheet-close");
        assertThat(js)
                .as("showModal e non l'attributo open: fuoco, Escape e sfondo inerte li fa il"
                        + " browser")
                .contains("foglio.showModal()")
                .contains("[data-sheet-open]")
                .contains("[data-sheet-close]");
    }

    /**
     * La tessera: nome, da dove viene, numero e X — e nient'altro, in quest'ordine.
     *
     * <p><i>«Togli il simbolo + davanti il simbolo espandi, lascia solo la x»</i>, e sotto al nome
     * <i>«una piccola data, a sinistra»</i>. Le assenze sono la forma di controllo che fallisce
     * aperta, quindi si guarda dentro alla tessera e non alla pagina intera.
     */
    @Test
    @DisplayName("sulla tessera ci sono il nome, il numero e la X: non un + e non una data")
    void theTileCarriesNameNumberAndTheX() throws IOException {
        String markup = withoutComments(read(PAGE));
        // Dal taglio 8 la tessera e' una riga della casa, con la sua classe (pr-row).
        String tessera = markup.substring(markup.indexOf("<li class=\"record-tile pr-row\""),
                markup.indexOf("<dialog"));

        assertThat(tessera)
                .contains("class=\"record-what\"")
                .contains("class=\"record-sub\"")
                .contains("class=\"record-time\"")
                .contains("class=\"record-erase\"")
                .as("il bersaglio e' la tessera intera, non un'icona da venti pixel")
                .contains("class=\"record-open\"")
                .as("la data c'e', ed e' quella sotto al nome")
                .contains("dayLabel")
                .as("e niente penna: la tessera stessa e' il comando che apre")
                .doesNotContain("icon('edit')");
        assertThat(markup)
                .as("e nessun + accanto alla freccia che apre l'area")
                .doesNotContain("record-card-add");
        assertThat(read(CSS))
                .as("la regola che lo disegnava se ne va con lui, o resta una classe che nessuno"
                        + " scrive piu'")
                .doesNotContain("record-card-add");
    }

    /**
     * Le tessere sono alte uguale, e lo sono perché dentro non va a capo niente.
     *
     * <p><i>«Le card devono avere tutte stessa altezza. Se titolo troppo lungo … il nome lo vedi in
     * visualizza.»</i> Una tessera su tre era alta il doppio - un nome di quarantasei caratteri
     * andava a capo tre volte - e l'elenco si leggeva a scalini. Tagliare non perde niente perché
     * il foglio c'è: toccando, il nome intero è il titolo.
     *
     * <p><b>Due righe, non una.</b> Anche la riga che dice da dove viene il numero deve stare su
     * una riga sola: «dai tuoi allenamenti» ne occupava due su uno schermo da 360 e rifaceva lo
     * scalino da sotto, con il nome già a posto. Misurate in Chromium a 360 e a 390: quattro
     * tessere alte 67, numeri a 266 e X a 310 su tutte e quattro.
     */
    @Test
    @DisplayName("niente va a capo dentro a una tessera: e' cio' che le tiene alte uguale")
    void nothingInsideATileWraps() throws IOException {
        String css = read(CSS);

        // La regola dal PRINCIPIO DI RIGA: ".record-sub {" si trova anche dentro a un selettore piu'
        // lungo - oggi ".event-row .record-sub {", la riga piccola di una gara, che dispone i suoi pezzi
        // e non dice niente sul ritorno a capo - e la prova leggeva quella e andava rossa su un foglio
        // giusto. E' la trappola del nome dentro a un nome piu' lungo, vista dal lato dei selettori.
        for (String parte : new String[] { ".record-tile .record-what {", "\n.record-sub {" }) {
            String regola = css.substring(css.indexOf(parte), css.indexOf("}", css.indexOf(parte)));
            assertThat(regola)
                    .as(parte + " sta su una riga sola")
                    .contains("white-space: nowrap")
                    .as("e quello che non ci sta si taglia con i puntini, invece di sparire")
                    .contains("overflow: hidden")
                    .contains("text-overflow: ellipsis");
        }
    }

    /**
     * Il fondo della tessera è quello della carta che la contiene.
     *
     * <p><i>«Lo sfondo delle card non deve essere chiaro.»</i> La regola del domino dice che una
     * tessera sopra a un'altra prende un gradino di chiaro, e vale: ma parla di <b>una</b> tessera
     * dentro a un'altra, e qui dentro ce ne stanno trenta di fila — trenta gradini sono una carta
     * che si schiarisce tutta. Il rilievo lo fa il filo del bordo, come nella riga della scheda da
     * cui questa tessera viene.
     */
    @Test
    @DisplayName("la tessera non ha un fondo suo: ha il filo del bordo, come la riga della scheda")
    void theTileHasNoLighterFace() throws IOException {
        String css = read(CSS);
        String regola = css.substring(css.indexOf(".record-tile {"),
                css.indexOf("}", css.indexOf(".record-tile {")));

        assertThat(regola)
                .as("nessun fondo dichiarato, in nessuna forma")
                .doesNotContain("background")
                .as("e il colore del fianco e' quello della carta, non un gradino di chiaro: il filo da un pixel del 27/09"
                        + " legge --solid, e --solid: var(--surface) e' la faccia di tutti")
                .contains("--solid: var(--surface);")
                .doesNotContain("#fff")
                .doesNotContain("color-mix")
                .as("il rilievo e' il filo, ed e' quello della riga della scheda")
                .contains("border: 1px solid var(--line-soft)");
        assertThat(withoutComments(read(PAGE)))
                .as("e nessuna tessera si scrive class=\"card\", che il gradino ce l'ha per"
                        + " definizione")
                .doesNotContain("class=\"card record-tile\"");
    }
}
