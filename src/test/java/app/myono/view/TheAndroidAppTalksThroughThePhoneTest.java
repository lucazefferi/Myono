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
 * che il browser ha. Ora il pezzo nativo ascolta e legge, e {@code native-voice.js} gli mette davanti le stesse due cose del
 * browser ({@code myonoNativeVoice}); il modulo del microfono di {@code app.js} prende quelle dove ci sono.
 *
 * <p>Come gira il ponte lo provano le prove del progetto mobile ({@code mobile/tests/native-voice.test.mjs}), con un pezzo
 * nativo finto. Qui i legami fra i file, che quelle non vedono: l'ordine in cui la pagina carica gli script, e chi usa
 * cosa.
 */
class TheAndroidAppTalksThroughThePhoneTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path BRIDGE = Path.of("src/main/resources/static/js/native-voice.js");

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

        int bridge = layout.indexOf("<script th:src=\"@{/js/native-voice.js}\" defer></script>");
        int app = layout.indexOf("<script th:src=\"@{/js/app.js}\" defer></script>");
        assertThat(bridge).as("native-voice.js è nella pagina, con defer come gli altri").isPositive();
        assertThat(app).as("e viene prima di app.js: defer tiene l'ordine del documento").isGreaterThan(bridge);
    }

    @Test
    @DisplayName("il modulo del microfono usa la voce del telefono dove c'è, e il browser dove non c'è: per ascoltare e per leggere")
    void theMicrophoneTakesThePhonesVoice() throws IOException {
        String module = microphone();

        assertThat(module).contains("const nativeVoice = window.myonoNativeVoice || null;")
                .contains("(nativeVoice && nativeVoice.Recognition) || window.SpeechRecognition")
                .contains("const synth = nativeVoice ? nativeVoice.synthesis : window.speechSynthesis;")
                .contains("const Utterance = nativeVoice ? nativeVoice.Utterance : window.SpeechSynthesisUtterance;");
        assertThat(module.indexOf("const nativeVoice =")).as("scelta prima di costruire il riconoscimento")
                .isLessThan(module.indexOf("const recognition = new SpeechRecognition();"));
    }

    /**
     * Luca, 29/11, su «Riorganizza la settimana»: <i>«aggiungi anche il microfono per parlare anziché scrivere»</i>. Il
     * microfono della casella c'era, ma chiedeva solo al browser: nell'app Android la WebView non trascrive, e il bottone
     * restava nascosto. Sceglie come la chat, prima il pezzo nativo.
     */
    @Test
    @DisplayName("il microfono di una casella (il pasto, Riorganizza) prende anche lui la voce del telefono")
    void theFieldMicrophoneTakesThePhonesVoice() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int listens = code.indexOf("const questo = ascolto = new Riconoscitore();");
        assertThat(listens).as("il modulo che detta in una casella").isPositive();
        String module = code.substring(code.lastIndexOf("(function () {", listens), listens);

        assertThat(module).contains("const nativeVoice = window.myonoNativeVoice || null;")
                .contains("const Riconoscitore = (nativeVoice && nativeVoice.Recognition) || window.SpeechRecognition");
    }

    @Test
    @DisplayName("nell'app Android la chat vocale c'è solo con il pezzo nativo: in un'app di prima il bottone resta nascosto")
    void anOlderAndroidAppKeepsTheButtonHidden() throws IOException {
        assertThat(ScriptSource.function(microphone(), "canSpeak"))
                .contains("capacitor.getPlatform() === 'android'")
                .contains("(!android || !!nativeVoice)");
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
        String send = ScriptSource.function(microphone(), "sendVoiceTurn");

        int reopens = send.indexOf("voiceChat.reopenTimer = window.setTimeout(() => listenAgain(true), VOICE_REOPEN_MS);");
        assertThat(reopens).as("un rumore scartato: la riapertura si prenota").isPositive()
                .as("prima di chiudere il microfono").isLessThan(send.indexOf("smetti();", reopens));
        assertThat(send.substring(0, reopens)).as("e non c'è una chiusura prima, nel ramo del rumore")
                .doesNotContain("smetti();");
        int thinking = send.indexOf("setVoiceState('thinking');");
        assertThat(thinking).as("una domanda mandata: lo stato cambia").isPositive()
                .as("prima di chiudere il microfono").isLessThan(send.indexOf("smetti();", thinking));
        assertThat(send.substring(reopens + 1, thinking)).as("fra il ramo del rumore e lo stato, una sola chiusura: la sua")
                .containsOnlyOnce("smetti();");
    }

    @Test
    @DisplayName("il ponte dà alla pagina i tre nomi che il modulo legge, e c'è solo se il telefono ha tutti i metodi")
    void theBridgeGivesWhatTheModuleReads() throws IOException {
        String bridge = ScriptSource.code(BRIDGE);

        assertThat(bridge).contains("return { Recognition: Recognition, Utterance: Utterance, synthesis: synthesis };")
                .contains("root.myonoNativeVoice = bridge ? create(bridge, root) : null;")
                .contains("var METHODS = ['voiceStart', 'voicePoll', 'voiceStop', 'speak', 'speakStop'];");
        assertThat(bridge).as("nessuna parola a schermo e nessuna richiesta di rete da qui: solo il pezzo nativo")
                .doesNotContain("fetch(").doesNotContain("XMLHttpRequest").doesNotContain("innerHTML");
    }
}
