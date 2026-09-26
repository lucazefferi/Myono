package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La scheda si legge, e si modifica in un foglio che si apre dal basso.
 *
 * <p>Era una pagina di campi: nome, note, serie, tutto scrivibile appena aperta. Ma la pagina si
 * apre per <b>guardare</b> la scheda — tre volte a settimana, per mesi — e si modifica ogni tanto.
 * Chiesto copiando una schermata che già fa così: <i>"sarebbe bello avere anche la stessa logica di
 * checkup, ovvero la scheda è solo in visualizzazione poi clicco modifica scheda in basso ed entro
 * in modifica come succede per check-up, poi posso fare salva"</i>.
 *
 * <p>La prova guarda le due cose che rendono questo <i>lo stesso</i> flusso e non uno che gli
 * somiglia: che il foglio usi le classi del check-up invece di copiarle, e che il salva si comporti
 * come il suo — la parola che cambia e la spunta che compare.
 */
class ThePlanIsReadUntilYouEditItTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CHECKIN = Path.of("src/main/resources/templates/fragments/daily-check-in.html");
    private static final Path FORM = Path.of("src/main/java/app/hybrx/dto/PlanSaveForm.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutComments(String markup) {
        return markup.replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @DisplayName("la pagina mostra la scheda senza un campo, e un bottone apre il foglio")
    void thePageIsReadOnly() throws IOException {
        String markup = withoutComments(read(BUILDER));
        int card = markup.indexOf("class=\"card plan-read\"");
        int dialog = markup.indexOf("data-plan-edit-dialog");

        assertThat(card).as("la carta in sola lettura esiste").isGreaterThan(0);
        assertThat(dialog).as("e viene prima del foglio").isGreaterThan(card);

        String readCard = markup.substring(card, dialog);
        assertThat(readCard)
                .as("nomi, serie e note si leggono")
                .contains("class=\"plan-read-name\"")
                .contains("class=\"plan-read-grid\"")
                .contains("class=\"plan-read-how\"")
                .contains("data-plan-edit-open");
        assertThat(readCard)
                .as("e nessuno di loro e' un campo: quelli stanno tutti nel foglio")
                .doesNotContain("<input")
                .doesNotContain("<textarea");
    }

    /**
     * Ogni serie ha la sua riga, anche quando sono tutte uguali.
     *
     * <p>Per un giro le serie identiche si collassavano in una riga sola con davanti un «4×»: la
     * forma normale di una scheda è quattro serie uguali, e stamparle una per una sembrava ripetere
     * quattro volte la stessa cosa. Non lo è — <i>"ogni serie deve essere esplicita anche se sono
     * uguali"</i>: una scheda si legge mentre la si esegue, e lì la quarta riga non è una
     * ripetizione della prima, è la quarta serie, quella che manca da fare.
     *
     * <p>E il recupero ha la sua colonna come gli altri due. Era una pastiglia accanto al titolo
     * quando valeva per tutte — un numero senza etichetta, in un posto diverso da quello dove si
     * leggono gli altri: <i>"quando hanno lo stesso recupero comunque deve essere esplicito"</i>.
     */
    @Test
    @DisplayName("una riga per serie, con le quattro colonne, e nessun ramo che ne salta")
    void everySetGetsItsOwnRow() throws IOException {
        String markup = withoutComments(read(BUILDER));
        int card = markup.indexOf("class=\"card plan-read\"");
        String readCard = markup.substring(card, markup.indexOf("data-plan-edit-dialog"));

        assertThat(readCard)
                .as("una tabella sola, un ciclo su tutte le serie (con il contatore: il numero della"
                        + " serie e' il suo posto nell'elenco, ThePlanReadsItsNumbersTest)")
                // Il nome della variabile di stato non si fissa: rinominarla non è un difetto.
                .containsPattern("th:each=\"set(?:, \\w+)? : \\$\\{exercise\\.sets\\(\\)\\}\"")
                .contains("#{plan.field.repsShort}")
                .contains("#{plan.field.weight}")
                .contains("#{plan.read.restShort}");
        assertThat(readCard)
                .as("niente moltiplicatore e niente forma breve: erano il modo di NON dirle tutte")
                .doesNotContain("plan-read-times")
                .doesNotContain("hasUniformSets");
        assertThat(readCard)
                .as("e nessuna pastiglia del recupero accanto al titolo")
                .doesNotContain("plan-read-rest");
    }

    /**
     * «Stesso stile stessi font» vuol dire lo stesso foglio di stile, non una copia: le classi del
     * check-up portano la misura, il raggio in alto, l'animazione dal basso e il fondo appoggiato al
     * bordo inferiore. Due copie sarebbero due fogli che divergono al primo che ne tocca uno.
     */
    @Test
    @DisplayName("il foglio e' quello del check-up, per classi e non per somiglianza")
    void theSheetIsTheCheckUpSheet() throws IOException {
        String markup = withoutComments(read(BUILDER));
        String checkUp = read(CHECKIN);

        for (String shared : new String[] {
                "checkin-dialog", "checkin-form", "checkin-dialog-head",
                "checkin-save-row", "checkin-submit", "checkin-save-mark" }) {
            assertThat(markup).as("la scheda usa ." + shared).contains(shared);
            assertThat(checkUp).as("e il check-up e' dove quella classe e' nata").contains(shared);
        }
    }

    @Test
    @DisplayName("il salva dice «salvataggio…» e scopre la spunta, come quello del check-up")
    void theSaveSaysItIsSaving() throws IOException {
        String markup = withoutComments(read(BUILDER));
        String js = read(JS);

        assertThat(markup)
                .contains("data-plan-edit-save")
                .contains("data-saving-label=#{plan.saving}")
                .as("il bottone manda il modulo che sta fuori dal foglio, per attributo")
                .contains("form=\"plan-save\"");
        assertThat(js)
                .contains("save.classList.add('is-saving')")
                .contains("label.textContent = save.dataset.savingLabel");
    }

    /**
     * <b>Un campo che non si vede non può mettere il veto al salvataggio.</b>
     *
     * <p>Segnalato così: <i>"il bottone aggiorna la scheda non funziona"</i>. Non funzionava
     * davvero, e nel modo più silenzioso disponibile: <b>un solo</b> controllo non valido in tutto
     * il modulo ferma l'invio, e qui i campi stanno quasi tutti dentro a un {@code <details>}
     * chiuso — dove il browser non può nemmeno mettere a fuoco quello che rifiuta, quindi scrive
     * <i>"An invalid form control is not focusable"</i> nella console e non fa altro. Nessuna
     * richiesta, nessun messaggio, il bottone che non cambia nemmeno parola.
     *
     * <p>Bastava un recupero non multiplo di quindici — {@code step="15"} — o un nome di esercizio
     * vuoto sotto a una piega chiusa. Riprodotto guidando il browser: con un {@code restSeconds} a
     * 20 dentro a un esercizio chiuso, premere il salva non produceva nessuna POST.
     *
     * <p>Si può togliere la validazione del browser perché il server non si fida comunque di questi
     * valori: in {@code PlanSaveForm} arriva tutto come stringa e «illeggibile» vuol già dire
     * «lascia stare quel campo». Il {@code required} e il passo restano, e fanno il lavoro per cui
     * servono davvero — dire cosa ci si aspetta e far muovere le frecce del campo.
     */
    @Test
    @DisplayName("il salva non lo ferma un campo nascosto che il browser considera storto")
    void aHiddenFieldCannotVetoTheSave() throws IOException {
        String markup = withoutComments(read(BUILDER));
        int save = markup.indexOf("data-plan-edit-save");
        assertThat(save).as("il bottone del salva").isGreaterThan(0);
        String button = markup.substring(markup.lastIndexOf("<button", save),
                markup.indexOf('>', save));

        assertThat(button)
                .as("la validazione del browser non decide se la richiesta parte")
                .contains("formnovalidate");
        assertThat(read(FORM))
                .as("e il server non si fida comunque: tutto stringa, illeggibile = lascia stare")
                .contains("private String name;");
    }

    /**
     * Aggiungere un esercizio rimpiazza tutto il costruttore, {@code <dialog>} compreso, e quello
     * nuovo arriva chiuso: senza riaprirlo, premere «Aggiungi esercizio» sbatte fuori dal foglio.
     * Il segno sta sul {@code <body>} e non sull'elemento, che è appena stato buttato via.
     */
    @Test
    @DisplayName("dopo uno scambio HTMX il foglio si riapre da solo")
    void theSheetSurvivesASwap() throws IOException {
        String js = read(JS);

        assertThat(js)
                .contains("var RIAPRI = 'planEditWasOpen';")
                .contains("document.body.dataset[RIAPRI] = '1';")
                .contains("htmx:afterSwap");
    }

    /**
     * <b>Chiudere il foglio butta via la bozza.</b>
     *
     * <p><i>"Quando chiudo la modale e la riapro devo perdere le modifiche fatte se non ho premuto
     * aggiorna scheda."</i> Il costruttore è una bozza che vive nel DOM — una serie aggiunta col
     * «+», un esercizio tolto, un numero riscritto non sono nel database finché non si preme
     * «Aggiorna la scheda» — e il {@code <dialog>} non viene ridisegnato quando si riapre: si
     * riapriva com'era, con addosso modifiche che la scheda non ha e nessun modo di distinguerle
     * da quelle salvate.
     *
     * <p>Si ricarica dal server invece di rimettere a posto i campi: {@code form.reset()} riporta i
     * valori ma non toglie le righe aggiunte col «+» né rimette quelle cancellate.
     *
     * <p>Sull'evento {@code close} e non sul bottone, perché il foglio si chiude anche con Escape —
     * e in fase di <b>cattura</b>, perché {@code close} non rimbalza.
     */
    @Test
    @DisplayName("chiudere il foglio ricarica la scheda dal server, comunque lo si chiuda")
    void closingTheSheetThrowsTheDraftAway() throws IOException {
        String js = read(JS);

        assertThat(js)
                .as("si ricarica il costruttore dal server, non si rimettono a posto i campi")
                .contains("window.htmx.ajax('GET', window.location.href, {")
                .contains("target: '#plan-builder', swap: 'outerHTML', select: '#plan-builder'")
                .as("su 'close', che copre la X, Escape e una close() chiamata da altrove")
                .contains("document.addEventListener('close', function (event) {")
                .as("in cattura: 'close' non rimbalza")
                .contains("}, true);");
    }

    @Test
    @DisplayName("showModal, cosi' fuoco, Escape e sfondo inerte li fa il browser")
    void theBrowserDoesTheHardPart() throws IOException {
        assertThat(read(JS))
                .contains("typeof dialog.showModal === 'function'")
                .as("e un ripiego, se no un <dialog> senza showModal non si disegna affatto")
                .contains("dialog.setAttribute('open', '')");
    }
}
