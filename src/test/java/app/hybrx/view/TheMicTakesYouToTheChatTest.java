package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il microfono porta alla chat, e mentre si parla il telefono non si blocca.
 *
 * <p>Chiesto il 23/10, con la cattura della chat: <i>«quando parlo con il microfono rimane sulla home page, invece nel
 * momento che io premo il microfono mi deve portare automaticamente alla chat col coach, così io posso vedere cosa
 * trascrive»</i>, e <i>«se io parlo molto a lungo … interviene il blocco schermo del telefono, il telefono si blocca e si
 * interrompe il messaggio e non viene inviato»</i>. Il gesto vero (dalla home alla chat senza ricaricare, la
 * trascrizione nel campo, lo schermo tenuto e lasciato) è stato visto in Chromium con un riconoscimento finto; questa
 * prova tiene i pezzi che lo fanno, perché nessuno di loro va rosso da solo se sparisce.
 */
class TheMicTakesYouToTheChatTest {

    private static final Path APP = Path.of("src/main/resources/static/js/app.js");
    private static final Path RUN = Path.of("src/main/resources/static/js/run.js");

    private static String app() throws IOException {
        return Files.readString(APP, StandardCharsets.UTF_8);
    }

    /** Il modulo della dettatura, dalla sua testata a quella del modulo dopo. */
    private static String microfono() throws IOException {
        String app = app();
        int da = app.indexOf("Voice dictation for the chat (RF-10)");
        int a = app.indexOf("Confirmation before anything destructive", da);
        assertThat(da).as("il modulo della dettatura c'e'").isPositive();
        return app.substring(da, a);
    }

    /** Il corpo di un ascolto del riconoscimento, fino al prossimo. */
    private static String ascolto(String modulo, String evento) {
        int da = modulo.indexOf("recognition.addEventListener('" + evento + "'");
        assertThat(da).as("l'ascolto di '%s'", evento).isPositive();
        int a = modulo.indexOf("recognition.addEventListener(", da + 1);
        return modulo.substring(da, a > 0 ? a : modulo.length());
    }

    @Test
    @DisplayName("si detta solo nel campo della chat, non nella riga della home")
    void onlyTheChatFieldTakesTheWords() throws IOException {
        assertThat(microfono())
                .contains("const campo = () => document.getElementById('chat-input');")
                .doesNotContain("querySelector('.box-chat-ask-input')");
    }

    @Test
    @DisplayName("premuto fuori dalla chat, ascolta subito e porta alla chat")
    void aTapElsewhereListensAndGoesToTheChat() throws IOException {
        String modulo = ScriptSource.withoutComments(microfono());
        // Dal 02/11 il dito sul microfono comincia in hybrxDito (giu'), e tutte le strade passano da avvia.
        String avvia = ScriptSource.function(modulo, "avvia");

        assertThat(avvia)
                .as("dentro al gesto: un telefono accende il microfono solo cosi'")
                .contains("window.hybrxVersoLaChat()")
                .contains("ascolta(null, conIlDito);")
                .as("e mai una chat ricaricata che comincia da sola: su iPhone non partiva (02/11)")
                .doesNotContain("detta=1");
        assertThat(ScriptSource.block(modulo, modulo.indexOf('{', modulo.indexOf("giu: () =>"))))
                .as("il dito giu' sul microfono comincia subito").contains("avvia(true);");
        assertThat(modulo)
                .as("la chat arrivata mentre si parla continua la dettatura invece di chiuderla")
                .contains("if (dettando && campo()) {");
    }

    @Test
    @DisplayName("la chat arriva senza ricaricare anche dalla home con la lettura della salute")
    void theChatArrivesWithoutReloading() throws IOException {
        String app = app();
        int da = app.indexOf("window.hybrxVersoLaChat = function ()");
        assertThat(da).as("la strada alla chat c'e'").isPositive();
        String corpo = app.substring(da, app.indexOf("};", da));

        assertThat(corpo)
                .as("ricaricare spegnerebbe il microfono a meta' frase")
                .contains("vai(")
                .doesNotContain("data-health-sync-root");
    }

    @Test
    @DisplayName("lo schermo resta acceso mentre si ascolta, e si lascia quando si smette")
    void theScreenStaysOnWhileListening() throws IOException {
        String modulo = microfono();

        assertThat(ascolto(modulo, "start")).contains("schermo(true);");
        assertThat(ascolto(modulo, "end")).contains("schermo(false);");
        assertThat(ascolto(modulo, "error")).contains("schermo(false);");
    }

    @Test
    @DisplayName("lo schermo acceso ha una strada sola, per la corsa e per il microfono")
    void oneRoadKeepsTheScreenOn() throws IOException {
        String app = app();
        String run = Files.readString(RUN, StandardCharsets.UTF_8);

        assertThat(app.split("\\.keepScreenOn\\(\\{", -1))
                .as("app.js chiama il pezzo nativo in un punto solo, hybrxSchermoAcceso")
                .hasSize(2);
        assertThat(run)
                .contains("hybrxSchermoAcceso")
                .as("run.js chiede a lei, e non tocca ne' il pezzo nativo ne' il Wake Lock")
                .doesNotContain(".keepScreenOn({")
                .doesNotContain("wakeLock.request(");
    }
}
