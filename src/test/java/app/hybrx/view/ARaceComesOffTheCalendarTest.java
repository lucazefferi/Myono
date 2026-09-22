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
 * Una data segnata si toglie da dentro il suo riquadro, e chiede prima.
 *
 * <p><b>Chiesto così:</b> <i>"opzione «elimina evento», sempre con richiesta di conferma"</i>, e poi
 * <i>"aggiungi una piccola X in alto a destra per eliminare l'evento fissato, dopo richiesta di
 * conferma, e una voce piccola «modifica»"</i> — con, sul recap delle gare, <i>"togli l'opzione
 * elimina gara da lì, applica stessa X e modifica: il box deve essere identico"</i>.
 *
 * <p>Il comando esisteva già, ma in due forme diverse a seconda della pagina: sul recap un bottone
 * scritto <b>sotto</b> il riquadro, sulla home niente — bisognava aprire la correzione e scorrere
 * fino a <i>Togli</i> in fondo al modulo. Stava fuori perché il riquadro era un {@code <a>} e un
 * {@code <button>} dentro a un collegamento non è markup valido.
 *
 * <p>Adesso il riquadro è un {@code <div>}, il collegamento è dentro ed è esteso a tutta la
 * superficie, e la X sta <b>sopra</b>. Quattro cose si possono perdere in silenzio, e sono le
 * quattro che questa classe tiene ferme: che il comando sia <b>nel frammento</b> (cioè identico
 * nelle due pagine), che <b>chieda</b>, che la X resti <b>sopra</b> il collegamento esteso, e che
 * dopo si <b>torni dove si era</b>.
 */
class ARaceComesOffTheCalendarTest {

    private static final Path PAGE =
            Path.of("src/main/resources/templates/training/programme.html");
    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/AthleteEventController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * <b>Il comando sta dentro al riquadro, cioè dentro al frammento.</b> È così che <i>"il box deve
     * essere identico"</i> smette di essere una cosa da tenere allineata a mano fra la home e il
     * recap: c'è un markup solo, e le due pagine lo includono.
     *
     * <p>Il recap non può più avere un comando suo. Ne aveva uno — <i>Elimina la gara</i>, a piena
     * riga sotto il riquadro — ed è esattamente la seconda forma che la richiesta toglie.
     */
    @Test
    @DisplayName("la X sta nel frammento del riquadro, e il recap non ne ha uno suo")
    void theCommandLivesInTheSharedFragment() throws IOException {
        String strip = read(STRIP);
        int fragment = strip.indexOf("th:fragment=\"eventRow(event, from)\"");
        assertThat(fragment).as("il frammento del riquadro").isGreaterThan(0);
        String box = strip.substring(fragment, strip.indexOf("</div>", fragment));

        assertThat(box)
                .as("il comando che toglie la data, dentro al riquadro")
                .contains("th:action=\"@{'/events/' + ${event.id()} + '/delete'}\"")
                .as("e la voce che nomina il tocco che apre la correzione")
                .contains("class=\"week-next-event-edit\"");

        String list = read(PAGE);
        int start = list.indexOf("programme-race-list");
        String block = list.substring(start, list.indexOf("</ul>", start));
        assertThat(block)
                .as("il recap include il riquadro e dice soltanto da dove si sta premendo")
                .contains("eventRow(${race}, 'programma')")
                .as("e non ha piu' un comando suo sotto la riga")
                .doesNotContain("<form");
    }

    @Test
    @DisplayName("chiede prima, con le parole dell'azione")
    void itAsksBeforeItRemoves() throws IOException {
        String strip = read(STRIP);
        int form = strip.indexOf("th:action=\"@{'/events/' + ${event.id()} + '/delete'}\"");
        String command = strip.substring(form, strip.indexOf("</form>", form));

        assertThat(command)
                .contains("data-confirm=#{event.drop.confirm(${event.title()})}")
                .as("«no, tienila» e «si, eliminala»: le parole arrivano dal bottone premuto")
                .contains("data-confirm-yes=#{event.drop.confirm.yes}")
                .contains("data-confirm-no=#{event.drop.confirm.no}");

        ResourceBundle italian = ResourceBundle.getBundle("messages", Locale.ITALIAN);
        assertThat(new java.text.MessageFormat(
                italian.getString("event.drop.confirm"), Locale.ITALIAN)
                .format(new Object[] {"HYROX Milano"}))
                .as("la domanda nomina la data: due righe identiche si distinguono solo cosi'")
                .contains("HYROX Milano")
                .endsWith("Sei sicuro?");
        assertThat(italian.getString("event.drop.confirm.yes")).isEqualTo("Sì, eliminala");
        assertThat(italian.getString("event.drop.confirm.no")).isEqualTo("No, tienila");
    }

    /**
     * <b>La X sta sopra il collegamento esteso.</b> Il riquadro si tocca tutto perché il
     * collegamento dentro si allarga con uno {@code ::after} che copre l'area; se la X restasse
     * sotto quel velo, premerla aprirebbe la correzione invece di togliere la data — e non
     * andrebbe rosso niente, perché il riquadro si disegna lo stesso e il tocco fa <em>qualcosa</em>.
     *
     * <p>Si asserisce sull'ordine dei due {@code z-index} e non su un valore: è la relazione a
     * contare, e un test che pianta il numero si rompe da solo al primo ritocco.
     */
    @Test
    @DisplayName("il comando resta sopra il collegamento esteso a tutto il riquadro")
    void theCommandSitsAboveTheStretchedLink() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");

        int veil = css.indexOf(".week-next-event-open::after {");
        assertThat(veil).as("il collegamento esteso").isGreaterThan(0);
        String veilRule = css.substring(veil, css.indexOf('}', veil));
        assertThat(veilRule).contains("position: absolute").contains("inset: 0");

        int drop = css.indexOf(".week-next-event-drop {");
        assertThat(drop).as("il comando").isGreaterThan(0);
        String dropRule = css.substring(drop, css.indexOf('}', drop));
        assertThat(dropRule).contains("position: absolute");

        assertThat(zIndexIn(dropRule))
                .as("la X sopra il velo, altrimenti apre la correzione invece di togliere")
                .isGreaterThan(zIndexIn(veilRule));
    }

    /**
     * <b>E i due moduli stanno sopra al velo, come la X.</b>
     *
     * <p>Riferito così, con il campo cerchiato in rosso: <i>«se clicco qua non mi fa scrivere, non
     * succede nulla»</i>. Il velo che rende toccabile tutto il riquadro è {@code inset: 0} su una
     * riga {@code position: relative}, quindi con la correzione aperta copriva ottocento pixel di
     * modulo: il dito arrivava sul collegamento, che riapre la stessa pagina. Da fuori, «non
     * succede niente».
     *
     * <p>Misurato in un browser vero prima e dopo — {@code elementFromPoint} sotto al centro della
     * casella rispondeva {@code A.week-next-event-open} e adesso risponde {@code TEXTAREA} — e qui
     * resta il fatto che lo tiene: <b>l'impilamento è una proprietà di due regole</b>, e due numeri
     * confrontati sono esattamente ciò per cui una lettura del foglio è lo strumento giusto.
     */
    @Test
    @DisplayName("i moduli della riga stanno sopra al velo del collegamento esteso")
    void theFormsSitAboveTheVeil() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        int veil = css.indexOf(".week-next-event-open::after {");
        assertThat(veil).as("il velo").isGreaterThan(0);
        int forms = css.indexOf(".event-edit, .result-entry {");
        assertThat(forms).as("i due moduli, in una regola sola").isGreaterThan(0);

        String formsRule = css.substring(forms, css.indexOf('}', forms));
        assertThat(formsRule)
                .as("z-index non fa niente su un elemento statico")
                .contains("position: relative");
        assertThat(zIndexIn(formsRule))
                .as("sotto al velo, i campi del modulo non prendono il dito")
                .isGreaterThan(zIndexIn(css.substring(veil, css.indexOf('}', veil))));
    }

    private static int zIndexIn(String rule) {
        java.util.regex.Matcher found =
                java.util.regex.Pattern.compile("z-index:\\s*(-?\\d+)").matcher(rule);
        assertThat(found.find()).as("la regola dice il suo z-index: " + rule).isTrue();
        return Integer.parseInt(found.group(1));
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
        assertThat(read(PAGE))
                .as("il recap dice da dove si preme passandolo al frammento")
                .contains("eventRow(${race}, 'programma')");
        assertThat(read(STRIP))
                .as("e il frammento lo spedisce com'e' arrivato")
                .contains("<input type=\"hidden\" name=\"from\" th:value=\"${from}\">");

        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        // Il verso si e' invertito, ed e' il seguito di "ora apre il form in homepage e non va bene,
        // deve rimandare alla sezione dedicata": la pagina delle gare e' la regola e la home
        // l'eccezione, perche' la X della home e' l'unico comando rimasto li'.
        // La traduzione sta in un posto solo - backTo(String) - perche' adesso la chiedono in
        // quattro: la X, "Modifica", il salvataggio della correzione e quello del risultato. Due
        // elenchi di pagine conosciute divergono al primo che se ne tocca uno.
        assertThat(controller)
                .as("una pagina conosciuta per valore, non un indirizzo")
                .contains("\"dashboard\".equals(from)")
                .contains("\"redirect:/dashboard\"")
                .contains("\"storico\".equals(from)")
                .contains("\"redirect:/storico/gare\"")
                .as("e il ripiego e' la pagina che quelle date le possiede")
                .contains("\"redirect:/programma#gare\"");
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
