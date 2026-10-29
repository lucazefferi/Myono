package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La conversazione scorre nel suo riquadro, e si apre alla fine.
 *
 * <p>Tre giri. Il filo nacque blocco normale: scorreva la pagina, e aprendo la chat si arrivava al primo
 * messaggio di sempre, con la casella sotto la piega. Prese un'altezza e uno scorrimento suoi, e arrivava
 * giusto - ma uno scorrimento dentro a una pagina, sul telefono, fa una cosa diversa se il dito parte su
 * una bolla o due centimetri piu' giu'. Torno' alla pagina, e l'arrivo lo fece lo script. Il 01/10 Luca ha
 * visto quella versione - «la chat e' sempre aperta tutta e diventa lunghissima, chiudila in un box a
 * scorrimento fisso a schermo, l'intestazione sopra e la casella sotto» - e il riquadro e' tornato, alto
 * quanto lo schermo lascia: sopra «Chiedi a Hybrx», sotto la casella, fuori niente da scorrere per
 * leggere. Il filo resta un blocco: lo scorrimento e' sul riquadro intorno, che uno scambio non sostituisce.
 */
class ChatScrollTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path PAGE = Path.of("src/main/resources/templates/chat/index.html");

    @Test
    @DisplayName("scorre il riquadro intorno al filo, con un'altezza e senza trascinare la pagina")
    void theBoxScrolls() throws IOException {
        String css = withoutComments(read(CSS));

        assertThat(css)
                .as("il filo resta un blocco: uno scambio lo sostituisce, e la posizione andrebbe persa")
                .doesNotContainPattern("\\.thread \\{[^}]*height:")
                .doesNotContainPattern("\\.thread \\{[^}]*overflow-y: auto");
        assertThat(css)
                .as("il riquadro ha l'altezza misurata dallo script, con un ripiego, e scorre lui")
                .containsPattern("\\.chat-scroll \\{[^}]*height: var\\(--chat-box-h,")
                .containsPattern("\\.chat-scroll \\{[^}]*overflow-y: auto")
                .containsPattern("\\.chat-scroll \\{[^}]*overscroll-behavior: contain");
        String page = read(PAGE);
        assertThat(page.indexOf("id=\"chat-scroll\""))
                .as("il filo sta dentro al riquadro")
                .isPositive()
                .isLessThan(page.indexOf("fragments/chat-messages :: thread"));
    }

    /**
     * La chat e' una schermata ferma (Luca, 05/10: «taglia la parte bassa che qua non serve e da problemi
     * perche' scorre sempre su e giu'»): il piè sotto la casella allungava la pagina di 330 punti a 390x844,
     * e scorrendo la conversazione si trascinava la pagina. Ferma solo quando tutto ci sta: sotto il
     * pavimento la casella deve restare raggiungibile.
     */
    @Test
    @DisplayName("la pagina della chat sta ferma: niente piè, e scorre solo il riquadro")
    void thePageStaysStill() throws IOException {
        String css = withoutComments(read(CSS));
        assertThat(css)
                .as("il piè di pagina non c'e' sotto la casella")
                .contains("body:has(.chat-shell) .site-footer { display: none; }")
                .containsPattern("html\\.chat-fixed, html\\.chat-fixed body \\{[^}]*overflow: hidden");
        assertThat(read(JS))
                .as("ferma solo se il riquadro non e' sul pavimento")
                .contains("var ferma = resta >= 180;")
                .contains("document.documentElement.classList.toggle('chat-fixed', ferma);");
    }

    /**
     * Il blocco della pagina e' della chat, e su {@code <html>} sopravvive al cambio di pagina senza ricaricare: tornando
     * alla home dalla barra restava acceso, e la home non scorreva piu' sotto il dito finche' non si ricaricava (Luca,
     * 08/10, dopo il numero della carta «Dolore», che porta in chat: «smette di andare il touchscreen [...] riparte
     * ricaricando toccando il logo»). Riprodotto in Chromium col dito vero: dopo la chat, la home ferma a 0; con la
     * correzione, 485 punti.
     */
    @Test
    @DisplayName("fuori dalla chat la pagina non resta ferma: il blocco si spegne a ogni pagina che arriva")
    void theLockStaysInTheChat() throws IOException {
        String js = read(JS);
        int misura = js.indexOf("function misura() {");
        String corpo = js.substring(misura, js.indexOf("function toBottom(", misura));
        assertThat(corpo.substring(0, corpo.indexOf("var bar = ")))
                .as("senza la chat, misura spegne il blocco prima di uscire")
                .contains("document.documentElement.classList.remove('chat-fixed');");
        int arrivo = js.indexOf("// Arrivando alla chat senza ricaricare");
        assertThat(js.substring(arrivo, js.indexOf("});", arrivo)))
                .as("e misura si chiama per ogni pagina che arriva, non solo per la chat")
                .contains("} else {\n      misura();");
    }

    /**
     * Partita la domanda, il riquadro scende due volte: subito, e al fotogramma dopo, quando HTMX ha acceso
     * «Hybrx sta scrivendo…» (lo fa dopo htmx:beforeRequest). Con la sola prima volta il riquadro si
     * fermava sopra l'attesa, e del foglio si vedeva la punta della matita (Luca, 06/10: «rimane solo una
     * macchietta che scorre da sx verso dx»).
     */
    @Test
    @DisplayName("partita la domanda, il riquadro scende fino all'attesa accesa")
    void theWaitIsInView() throws IOException {
        String js = read(JS);
        int sent = js.indexOf("thread.appendChild(pendingBubble(text, thread));");
        assertThat(sent).isPositive();
        assertThat(js.substring(sent, js.indexOf("if (input && input.value)", sent)))
                .containsPattern("requestAnimationFrame\\(function \\(\\) \\{\\s*riquadro\\.scrollTo\\(\\{ top: riquadro\\.scrollHeight");
    }

    /**
     * E l'arrivo alla fine resta, dentro al riquadro: al caricamento, dopo una risposta, e non dopo il
     * bottone che chiede i messaggi piu' vecchi, che vuole il contrario.
     */
    @Test
    @DisplayName("il riquadro va in fondo all'arrivo e dopo ogni risposta, ma non quando si legge indietro")
    void itStartsAtTheEnd() throws IOException {
        String js = read(JS);

        assertThat(js)
                .as("il riquadro, non la pagina")
                .contains("return document.getElementById('chat-scroll') || document.scrollingElement");
        assertThat(js).contains("el.scrollTo({ top: el.scrollHeight");
        assertThat(js)
                .as("l'altezza e' misurata, e si rimisura")
                .contains("box.style.setProperty('--chat-box-h', Math.max(180, resta) + 'px');");
        assertThat(js).contains("DOMContentLoaded");
        assertThat(js)
                .as("the swap replaces the thread, and the box must follow the new last message")
                .contains("event.target.id !== 'thread'");
        assertThat(js)
                .as("a reply goes to the bottom; older messages must not")
                .contains("loadingEarlier");
    }

    @Test
    @DisplayName("il salto alla fine sta nell'angolo del riquadro e nasce nascosto")
    void theJumpButtonSitsInTheBox() throws IOException {
        String page = read(PAGE);

        // Hidden in the markup and unhidden only by the scroll listener: with scripting off it
        // never appears, which is right, because with scripting off it could not do anything.
        assertThat(page).containsPattern("class=\"chat-jump\"[^>]*hidden");
        assertThat(page).contains("type=\"button\"");
        assertThat(page.indexOf("class=\"chat-jump\""))
                .as("dentro al contenitore del riquadro")
                .isGreaterThan(page.indexOf("class=\"chat-box\""))
                .isLessThan(page.indexOf("<form class=\"chat-form\""));
        assertThat(withoutComments(read(CSS)))
                .containsPattern("\\.chat-box \\{[^}]*position: relative")
                .containsPattern("\\.chat-jump \\{[^}]*position: absolute");
        assertThat(read(JS))
                .as("shown only once the newest message is off screen")
                .contains("AT_BOTTOM_PX");
    }

    /**
     * A margin either side, on the size of screen that provoked the complaint.
     *
     * <p>The card used to be pulled out past the shell's gutter to within four pixels of the screen
     * edge. That was won back from a real measurement — 228px of text on a 390px phone is
     * unreadable — but it went too far, and the text looked like it was falling off the display.
     * Twelve pixels kept a visible margin and still left about 320px of line; sixteen since 29/10 (the 8-point scale).
     */
    @Test
    @DisplayName("the chat card sits inside a margin rather than out past it")
    void thereIsAMarginOnAPhone() throws IOException {
        String css = withoutComments(read(CSS));

        assertThat(css)
                .as("the pull-out is what made the text touch the edge of the screen")
                .doesNotContainPattern("\\.chat-shell > \\.chat-page \\{[^}]*margin-left: -");
        assertThat(css).containsPattern("\\.chat-shell \\{[^}]*padding-left: 16px");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** The stylesheet without its /* … *\/ blocks. */
    private static String withoutComments(String css) {
        return css.replaceAll("(?s)/\\*.*?\\*/", "");
    }
}
