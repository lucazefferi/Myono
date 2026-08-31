package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le foto nella chat, e le due cose che non funzionavano.
 *
 * <p><i>"La chat non carica correttamente le foto, inoltre quando carico delle foto devo poter
 * allegare un messaggio di testo."</i> Sono due difetti diversi con lo stesso sintomo.
 *
 * <p>Il primo e' vero: i due rifiuti di una foto rispondevano con un {@code redirect:/chat} a una
 * richiesta HTMX che scambia la risposta dentro {@code #thread} con {@code outerHTML}. HTMX segue il
 * reindirizzamento, riceve la pagina intera e la infila nel filo della conversazione - la chat viene
 * sostituita da una seconda copia dell'applicazione. E il messaggio si perdeva comunque, perche' un
 * attributo messo sul model prima di un redirect non sopravvive.
 *
 * <p>Il secondo non era un divieto: scrivere insieme alla foto si e' sempre potuto. Semplicemente
 * sceglierne una non lasciava alcun segno sullo schermo - il campo file e' dentro all'etichetta con
 * la macchina fotografica, quindi invisibile - e chi non vede l'allegato preme invia senza scrivere.
 * E' la terza volta che questa mancanza viene segnalata come "le foto non funzionano": prima sulla
 * scansione delle schede, poi sulla correzione di un pasto.
 */
class ChatPhotoTest {

    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/ChatController.java");
    private static final Path PAGE = Path.of("src/main/resources/templates/chat/index.html");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * Una richiesta HTMX riceve un frammento, mai un reindirizzamento.
     *
     * <p>La regola vale per tutto l'endpoint e non solo per i due casi corretti: qualunque uscita
     * futura che rimandi altrove rimette la pagina dentro alla conversazione.
     */
    @Test
    @DisplayName("una foto rifiutata risponde con il filo, non con la pagina intera")
    void arefusedPhotoAnswersWithTheThread() throws IOException {
        String controller = read(CONTROLLER);
        int send = controller.indexOf("public String sendMessage(");
        assertThat(send).isGreaterThan(0);
        String method = controller.substring(send, controller.indexOf("\n    }", send));

        assertThat(method)
                .as("un redirect qui finisce dentro a #thread come documento intero")
                .doesNotContain("redirect:");
        assertThat(controller).contains(
                "private String refuse(Model model, UUID userId, UUID conversationId, String errorKey)");
        assertThat(controller)
                .as("e la chiave e' quella che il frammento disegna davvero. Cercata come chiamata e"
                        + " non come parola: il commento qui sopra nomina quella vecchia per"
                        + " raccontare cosa non andava")
                .contains("model.addAttribute(\"errorKey\", errorKey);")
                .doesNotContain("model.addAttribute(\"chatError\"");
    }

    /**
     * Scegliere una foto si vede, e accanto c'e' scritto che si puo' scrivere.
     *
     * <p>Il paragrafo e' quello che app.js riempie per qualunque modulo lo contenga: la scansione
     * delle schede e la correzione di un pasto lo usano gia', quindi qui bastava il markup.
     */
    @Test
    @DisplayName("la barra dice quali foto ha preso e che ci si puo' scrivere accanto")
    void theComposerShowsWhatItTook() throws IOException {
        String page = read(PAGE);

        assertThat(page).contains("class=\"magic-fill-chosen chat-chosen\"");
        assertThat(page).contains("th:attr=\"data-many=#{photo.chosen.many}\"");
        assertThat(page).contains("th:text=\"#{chat.photo.hint}\"");
        assertThat(page.indexOf("class=\"magic-fill-chosen chat-chosen\""))
                .as("dentro al modulo, dove app.js lo cerca per primo")
                .isLessThan(page.indexOf("</form>"));
    }

    /**
     * E la bolla provvisoria, che non e' mai comparsa.
     *
     * <p>Cercava {@code input[name="message"]}: il campo della chat e' un {@code <textarea>}, quindi
     * il selettore non trovava niente e usciva subito. Chi scriveva vedeva il proprio messaggio
     * sparire dalla casella e ricomparire solo a risposta arrivata - sui secondi che il modello
     * impiega, si legge come "non e' partito".
     */
    @Test
    @DisplayName("la bolla provvisoria trova la casella, che e' una textarea")
    void theProvisionalBubbleFindsTheField() throws IOException {
        String js = read(JS);

        assertThat(js).contains("form.querySelector('[name=\"message\"]')");
        assertThat(js)
                .as("il selettore vecchio non trovava una textarea")
                .doesNotContain("querySelector('input[name=\"message\"]')");
        assertThat(read(PAGE))
                .as("ed e' davvero una textarea")
                .contains("<textarea name=\"message\" id=\"chat-input\"");
    }
}
