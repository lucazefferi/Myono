package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Nell'app Android la pagina ascolta e legge con il telefono, e il modulo del microfono resta uno</b> (25/11).
 *
 * <p>Luca, da Android: <i>«pk su app mobile non vedo il bottone vocale chat?»</i>, e poi <i>«implementa la chat vocale
 * anche su app android»</i>. Il bottone era nascosto di proposito: la WebView dell'app non ha il riconoscimento della voce
 * che il browser ha. Ora il pezzo nativo ascolta e legge, e {@code voce.js} gli mette davanti le stesse due cose del
 * browser ({@code myonoVoceNativa}); il modulo del microfono di {@code app.js} prende quelle dove ci sono.
 *
 * <p>Come gira il ponte lo provano le prove del progetto mobile ({@code mobile/tests/voce.test.mjs}), con un pezzo
 * nativo finto. Qui i legami fra i file, che quelle non vedono: l'ordine in cui la pagina carica gli script, e chi usa
 * cosa.
 */
class TheAndroidAppTalksThroughThePhoneTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path BRIDGE = Path.of("src/main/resources/static/js/voce.js");

    /** Il modulo del microfono della chat, dall'inizio della sua funzione alla chiusura. */
    private static String microphone() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int listens = code.indexOf("const recognition = new SpeechRecognition();");
        assertThat(listens).as("il modulo del microfono della chat").isPositive();
        int from = code.lastIndexOf("(function () {", listens);
        return code.substring(from, code.indexOf("})();", listens));
    }

    @Test
    @DisplayName("la pagina carica la voce del telefono prima di app.js, che la legge quando parte")
    void theBridgeLoadsBeforeTheApp() throws IOException {
        String layout = Files.readString(LAYOUT, StandardCharsets.UTF_8).replaceAll("(?s)<!--/\\*.*?\\*/-->", "");

        int bridge = layout.indexOf("<script th:src=\"@{/js/voce.js}\" defer></script>");
        int app = layout.indexOf("<script th:src=\"@{/js/app.js}\" defer></script>");
        assertThat(bridge).as("voce.js è nella pagina, con defer come gli altri").isPositive();
        assertThat(app).as("e viene prima di app.js: defer tiene l'ordine del documento").isGreaterThan(bridge);
    }

    @Test
    @DisplayName("il modulo del microfono usa la voce del telefono dove c'è, e il browser dove non c'è: per ascoltare e per leggere")
    void theMicrophoneTakesThePhonesVoice() throws IOException {
        String module = microphone();

        assertThat(module).contains("const nativa = window.myonoVoceNativa || null;")
                .contains("(nativa && nativa.Riconoscimento) || window.SpeechRecognition")
                .contains("const sintesi = nativa ? nativa.sintesi : window.speechSynthesis;")
                .contains("const Frase = nativa ? nativa.Frase : window.SpeechSynthesisUtterance;");
        assertThat(module.indexOf("const nativa =")).as("scelta prima di costruire il riconoscimento")
                .isLessThan(module.indexOf("const recognition = new SpeechRecognition();"));
    }

    @Test
    @DisplayName("nell'app Android la chat vocale c'è solo con il pezzo nativo: in un'app di prima il bottone resta nascosto")
    void anOlderAndroidAppKeepsTheButtonHidden() throws IOException {
        assertThat(ScriptSource.function(microphone(), "saParlare"))
                .contains("capacitor.getPlatform() === 'android'")
                .contains("(!android || !!nativa)");
    }

    /**
     * Dalla revisione indipendente del 25/11: nell'app Android la chiusura del microfono arriva dentro alla chiamata che lo
     * chiude, non al giro dopo come nel browser. Il gestore di «end» trovava lo stato «in ascolto» senza una riapertura
     * prenotata, chiedeva un tocco e rimetteva da capo il conto del silenzio: in una stanza rumorosa la chat vocale non si
     * chiudeva più da sola.
     */
    @Test
    @DisplayName("il modulo dice cosa sta facendo prima di chiudere il microfono, perché la chiusura può arrivare subito")
    void theModuleSaysWhatItIsDoingBeforeClosingTheMicrophone() throws IOException {
        String send = ScriptSource.function(microphone(), "mandaVocale");

        int reopens = send.indexOf("vocale.riapre = window.setTimeout(() => riascoltaVocale(true), VOCALE_RIAPRE_MS);");
        assertThat(reopens).as("un rumore scartato: la riapertura si prenota").isPositive()
                .as("prima di chiudere il microfono").isLessThan(send.indexOf("smetti();", reopens));
        assertThat(send.substring(0, reopens)).as("e non c'è una chiusura prima, nel ramo del rumore")
                .doesNotContain("smetti();");
        int thinking = send.indexOf("statoVocale('thinking');");
        assertThat(thinking).as("una domanda mandata: lo stato cambia").isPositive()
                .as("prima di chiudere il microfono").isLessThan(send.indexOf("smetti();", thinking));
        assertThat(send.substring(reopens + 1, thinking)).as("fra il ramo del rumore e lo stato, una sola chiusura: la sua")
                .containsOnlyOnce("smetti();");
    }

    @Test
    @DisplayName("il ponte dà alla pagina i tre nomi che il modulo legge, e c'è solo se il telefono ha tutti i metodi")
    void theBridgeGivesWhatTheModuleReads() throws IOException {
        String bridge = ScriptSource.code(BRIDGE);

        assertThat(bridge).contains("return { Riconoscimento: Riconoscimento, Frase: Frase, sintesi: sintesi };")
                .contains("root.myonoVoceNativa = nativo ? crea(nativo, root) : null;")
                .contains("var METODI = ['voiceStart', 'voicePoll', 'voiceStop', 'speak', 'speakStop'];");
        assertThat(bridge).as("nessuna parola a schermo e nessuna richiesta di rete da qui: solo il pezzo nativo")
                .doesNotContain("fetch(").doesNotContain("XMLHttpRequest").doesNotContain("innerHTML");
    }
}
