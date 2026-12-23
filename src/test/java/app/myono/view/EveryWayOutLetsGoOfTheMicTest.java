package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Ogni uscita da una dettatura lascia il microfono</b> (02/11, Luca, dall'app su iPhone, due volte lo stesso giorno).
 * <i>«Se io trascino il dito sul microfono e poi lo sposto fuori [...] il microfono rimane attivato, quindi la musica si
 * spegne e non posso riattivarla dal tasto rapido delle cuffiette»</i>; e dalla casella del pasto: <i>«Se io schiaccio il
 * tasto invia, viene inviata la trascrizione di ciò che ho detto, ma il microfono rimane attivo e rimane l'icona di
 * microfono attivo»</i>.
 *
 * <p>Una causa sola: la dettatura si chiudeva soltanto dal suo microfono (ripremuto, o il dito alzato o spostato nel
 * gesto sulla stessa pagina). Le altre uscite non la raggiungevano: la freccia che manda il pasto o il messaggio, l'app
 * che va dietro, e il dito tenuto fuori da Home, Calendario e Chat, che ricaricava la chat con {@code ?detta=1} e la
 * faceva ascoltare da sola, staccata dal dito. Finché il riconoscimento è aperto il telefono tiene il microfono, e la
 * musica delle altre app resta ferma.
 *
 * <p>Visto nel browser col dito di Chromium e un riconoscimento finto che tiene il conto del microfono acceso: sul codice
 * di prima cinque uscite su nove lo lasciavano acceso (il pasto mandato, il messaggio mandato con la freccia del modulo,
 * la pagina dietro due volte, il dito tenuto dal profilo), dopo nessuna. Qui i pezzi che lo fanno.
 *
 * <p>E lo stesso giorno, dopo: <i>«il microfono toccato deve sempre avviare trascrizione ovunque, ritoccato smettere di
 * registrare, se dimenticato acceso dopo 5 secondi si disattiva da solo»</i>. Fuori da Home, Calendario e Chat il tocco
 * portava alla chat ricaricando, e la chat nuova accendeva il microfono senza un dito: su iPhone non partiva. Ora il tocco
 * (e il dito tenuto) ascolta nella pagina dove sta e la chat arriva senza ricaricare, da ogni pagina; e cinque secondi
 * senza una parola capita fermano il microfono, tranne col dito tenuto. Il comportamento si è visto sul banco (DECISIONI
 * 2026-11-02 (33)), rosso sul codice di prima.
 *
 * <p>E la regola finale, ancora il 02/11: <i>«il microfono deve funzionare esattamente come funziona in questa chat. Se io
 * tengo premuto, quando mollo parte in automatico l'invio della trascrizione. Se io schiaccio una volta parte la cattura e
 * dopo 5 secondi di silenzio totale parte e viene trascritta e attende l'invio. Oppure nel momento che lo schiaccio di
 * nuovo smette di ascoltare e devo mandare io l'invio. Monitor nutrizionale deve funzionare allo stesso identico modo»</i>.
 * Il secondo tocco mandava (la freccia del 23/10), e il microfono del pasto non si teneva premuto: una regola del dito per
 * i due microfoni ({@code myonoDito}), e il silenzio e il secondo tocco fermano con {@code stop}, che tiene le ultime parole
 * e non manda (DECISIONI 2026-11-02 (37)).
 */
class EveryWayOutLetsGoOfTheMicTest {

    /** Il modulo della casella che si detta (il pasto), dalla sua prima riga alla sua chiusura. */
    private static String casella() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int from = code.indexOf("const Riconoscitore = (nativeVoice && nativeVoice.Recognition) || window.SpeechRecognition");
        assertThat(from).as("il modulo della casella che si detta").isPositive();
        return code.substring(from, code.indexOf("})();", from));
    }

    /** Il modulo del microfono della chat, dalla sua prima riga alla sua chiusura. */
    private static String chat() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int from = code.indexOf("const recognition = new SpeechRecognition();");
        assertThat(from).as("il modulo del microfono della chat").isPositive();
        return code.substring(from, code.indexOf("})();", from));
    }

    @Test
    @DisplayName("il pasto mandato mentre si detta chiude l'ascolto, prima che htmx lo mandi")
    void sendingTheMealLetsGo() throws IOException {
        String modulo = casella();
        assertThat(ScriptSource.function(modulo, "chiudi")).contains("ascolto.abort();").contains("spegni();");
        String invio = ScriptSource.handler(modulo, "submit", "chiudi();");
        assertThat(invio).as("un ascolto di submit che chiude").isNotEmpty()
                .contains("campo.form === evento.target");
        assertThat(modulo.substring(modulo.indexOf("addEventListener('submit'")))
                .as("in cattura: prima di htmx, che manda il modulo dal suo ascolto")
                .contains("}, true);");
    }

    @Test
    @DisplayName("il messaggio mandato con la freccia del modulo chiude l'ascolto della chat")
    void sendingTheMessageLetsGo() throws IOException {
        String modulo = chat();
        assertThat(ScriptSource.function(modulo, "smetti")).contains("dettando = false;").contains("recognition.abort();");
        String invio = ScriptSource.handler(modulo, "submit", "smetti();");
        assertThat(invio).as("un ascolto di submit che smette").isNotEmpty()
                .contains("dove.form === event.target");
        assertThat(modulo.substring(modulo.indexOf("addEventListener('submit'"))).contains("}, true);");
    }

    @Test
    @DisplayName("annullare spostando il dito, cambiare pagina e andare dietro passano dalla stessa chiusura")
    void everyOtherWayOutLetsGo() throws IOException {
        String modulo = chat();
        int lascia = modulo.indexOf("lascia: function ()");
        assertThat(ScriptSource.block(modulo, modulo.indexOf('{', lascia))).contains("smetti();");
        assertThat(ScriptSource.handler(modulo, "visibilitychange", "smetti();"))
                .contains("document.visibilityState === 'hidden'");
        assertThat(ScriptSource.handler(casella(), "visibilitychange", "chiudi();"))
                .contains("document.visibilityState === 'hidden'");
        assertThat(casella()).contains("window.myonoPagina.quando(chiudi);");
    }

    @Test
    @DisplayName("nessuna chat comincia ad ascoltare da sola: il tocco e il dito tenuto ascoltano da ogni pagina, senza ricaricare")
    void everyPageListensInTheTouch() throws IOException {
        String modulo = chat();
        assertThat(modulo).as("la chat ricaricata con ?detta=1 accendeva il microfono senza un dito").doesNotContain("detta=1");
        int parla = modulo.indexOf("parla: function ()");
        assertThat(ScriptSource.block(modulo, modulo.indexOf('{', parla))).contains("avvia(true);");
        assertThat(ScriptSource.function(modulo, "avvia"))
                .contains("window.myonoVersoLaChat()").contains("ascolta(null, conIlDito);");
        String app = ScriptSource.code(ScriptSource.APP);
        int strada = app.indexOf("window.myonoVersoLaChat = function ()");
        assertThat(ScriptSource.block(app, app.indexOf('{', strada)))
                .as("da ogni pagina con il guscio, non solo da Home, Calendario e Chat")
                .contains("vai(").doesNotContain("suaPagina(");
    }

    @Test
    @DisplayName("un microfono dimenticato si ferma da solo dopo cinque secondi senza parole, con il testo e senza mandare")
    void aForgottenMicLetsGo() throws IOException {
        String app = ScriptSource.code(ScriptSource.APP);
        int silenzio = app.indexOf("window.myonoSilenzio = (function ()");
        assertThat(silenzio).as("una sola regola del silenzio, per i due moduli").isPositive();
        assertThat(ScriptSource.block(app, app.indexOf('{', silenzio))).contains("var SILENZIO_MS = 5000;");

        String casella = casella();
        assertThat(casella).contains("window.myonoSilenzio(ferma)");
        assertThat(ScriptSource.function(casella, "ferma"))
                .as("stop e non abort: le ultime parole arrivano nella casella (02/11, (37))")
                .contains("ascolto.stop();").doesNotContain("abort(").doesNotContain("requestSubmit");
        assertThat(ScriptSource.block(casella, casella.indexOf('{', casella.indexOf("questo.onstart = () =>"))))
                .contains("!tenuto").contains("silenzio.ancora();");
        assertThat(ScriptSource.block(casella, casella.indexOf('{', casella.indexOf("questo.onresult = (e) =>"))))
                .contains("if (!tenuto) {").contains("silenzio.ancora();");
        assertThat(ScriptSource.function(casella, "spegni")).contains("silenzio.basta();");

        String modulo = chat();
        assertThat(modulo).contains("window.myonoSilenzio(ferma)");
        assertThat(ScriptSource.function(modulo, "ferma"))
                .contains("inviare = false;").contains("recognition.stop();").doesNotContain("abort(");
        assertThat(ScriptSource.handler(modulo, "result", "scrivi(provvisorio);"))
                .as("ogni parola capita ricomincia il conto").contains("silenzio.ancora();");
        assertThat(ScriptSource.handler(modulo, "start", "schermo(true);"))
                .as("dalla prima partenza, non dalle ripartenze di Safari, e mai col dito tenuto; e non in chat vocale, "
                        + "che ha il suo silenzio, più lungo")
                .contains("if (riprese === 0 && !tenuto && !voiceChat) {");
        assertThat(ScriptSource.handler(modulo, "end", "schermo(false);")).contains("silenzio.basta();");
        assertThat(ScriptSource.handler(modulo, "error", "schermo(false);")).contains("silenzio.basta();");
    }

    /** 23/12: a request for three gym cards, 394 characters dictated into a box of 300, reached the coach cut in half. */
    @Test
    @DisplayName("una dettatura più lunga della casella si ferma al limite, a parole intere, e lo dice sotto alla casella")
    void aDictationThatDoesNotFitSaysSo() throws IOException {
        String casella = casella();
        assertThat(ScriptSource.block(casella, casella.indexOf('{', casella.indexOf("questo.onresult = (e) =>"))))
                .contains("scrivi(dove, ");
        assertThat(ScriptSource.function(casella, "scrivi")).contains("const tetto = dove.maxLength;")
                .contains("parole.lastIndexOf(' ', tetto)").contains("ferma();").contains("dataset.dictationFull")
                .contains("window.myonoShowInvalid(dove);");
        assertThat(ScriptSource.function(ScriptSource.code(ScriptSource.APP), "show"))
                .as("sotto alla casella con il suo microfono, o la frase gli finisce sopra")
                .contains("field.closest('.has-dictate')").contains("(spoken !== field.form && spoken)");
        assertThat(Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8))
                .as("nella tessera del pasto, piena nell'accento, il rosso non si legge")
                .contains(".nutrition-actions > .meal-log .field-error { color: var(--ink); }");
    }

    @Test
    @DisplayName("i due microfoni: toccato ascolta, ritoccato smette senza mandare, tenuto e alzato manda, spostato via lascia")
    void aTapWaitsAHoldSends() throws IOException {
        String app = ScriptSource.code(ScriptSource.APP);
        int dito = app.indexOf("window.myonoDito = (function ()");
        assertThat(dito).as("una sola regola del dito, per i due microfoni").isPositive();
        String regola = ScriptSource.block(app, app.indexOf('{', dito));
        assertThat(regola).contains("var TIENI_MS = 500;")
                .contains("fa.tocco(d.bottone);").contains("fa.tenuto(d.bottone);").contains("fa.via(d.bottone);")
                .as("il click dopo il dito si mangia, e si disarma da solo")
                .contains("evento.stopImmediatePropagation();").contains("mangia = 0;");

        String modulo = chat();
        assertThat(modulo).contains("window.myonoDito('#mic-button', {");
        String voci = ScriptSource.block(modulo, modulo.indexOf('{', modulo.indexOf("window.myonoDito('#mic-button'")));
        assertThat(ScriptSource.block(voci, voci.indexOf('{', voci.indexOf("tocco: () =>"))))
                .as("ritoccato smette e aspetta la freccia").contains("ferma();").doesNotContain("manda");
        assertThat(ScriptSource.block(voci, voci.indexOf('{', voci.indexOf("tenuto: () =>"))))
                .as("tenuto e alzato manda").contains("window.myonoMicrofono.manda();");
        assertThat(ScriptSource.block(voci, voci.indexOf('{', voci.indexOf("via: () =>"))))
                .contains("window.myonoMicrofono.lascia();");
        assertThat(ScriptSource.handler(modulo, "click", "avvia(false);"))
                .as("il click senza dito e' un tocco: non manda").contains("ferma();").doesNotContain("inviare = true");

        String casella = casella();
        assertThat(casella).contains("window.myonoDito('button[data-dictate]', {");
        String suo = ScriptSource.block(casella, casella.indexOf('{', casella.indexOf("window.myonoDito('button[data-dictate]'")));
        assertThat(ScriptSource.block(suo, suo.indexOf('{', suo.indexOf("tenuto: () =>"))))
                .as("tenuto e alzato manda il pasto, quando arrivano le ultime parole").contains("mandaAllaFine = true;");
        assertThat(ScriptSource.block(casella, casella.indexOf('{', casella.indexOf("questo.onend = () =>"))))
                .contains("dove.form.requestSubmit();");
        assertThat(ScriptSource.block(suo, suo.indexOf('{', suo.indexOf("tocco: () =>"))))
                .contains("ferma();").doesNotContain("mandaAllaFine");
    }

    @Test
    @DisplayName("un microfono che comincia ad ascoltare apre la barra delle azioni, così si vede")
    void aListeningMicIsInView() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int box = code.indexOf("const casella = document.getElementById('actions-toggle');");
        int observer = code.indexOf("new MutationObserver(", box);
        String guarda = ScriptSource.block(code, code.indexOf('{', observer));
        assertThat(guarda).contains("if (!eraInAscolto && ora) {").contains("metti(true);");
    }

    /**
     * La chat vocale (25/11, in prova) tiene il microfono per minuti, non per una frase: le uscite sono le stesse della
     * dettatura, e in più deve tacere la voce. Il comportamento si è visto sul banco con un riconoscimento e una sintesi
     * finti; qui i pezzi che lo fanno.
     */
    @Test
    @DisplayName("la chat vocale si chiude da ogni uscita, voce e microfono insieme: Termina, la pagina dietro, la pagina che cambia")
    void theVoiceChatLetsGoFromEveryWayOut() throws IOException {
        String modulo = chat();
        assertThat(ScriptSource.function(modulo, "closeVoiceChat"))
                .as("la voce tace, il microfono si libera, lo schermo torna a spegnersi, il segno voice si spegne")
                .contains("synth.cancel();").contains("smetti();").contains("schermo(false);")
                .contains("flag.disabled = true;");
        assertThat(ScriptSource.handler(modulo, "visibilitychange", "smetti();")).contains("closeVoiceChat(null);");
        int pagina = modulo.indexOf("window.myonoPagina.quando(function ()");
        assertThat(ScriptSource.block(modulo, modulo.indexOf('{', pagina))).contains("closeVoiceChat(null);");
        assertThat(ScriptSource.handler(modulo, "click", "openVoiceChat();"))
                .as("i tre comandi della barra, e «Termina» chiude").contains("closeVoiceChat(null);");
        assertThat(ScriptSource.function(modulo, "voiceChatError"))
                .as("un errore che non è un silenzio la chiude, o chiede un tocco: mai un ascolto che resta aperto")
                .contains("closeVoiceChat('endedFailed');").contains("setVoiceState('tap');");
    }

    @Test
    @DisplayName("in chat vocale il telefono non risponde a se stesso, e non riprova da solo")
    void theVoiceChatDoesNotAnswerItself() throws IOException {
        String modulo = chat();
        String manda = ScriptSource.function(modulo, "sendVoiceTurn");
        assertThat(manda).as("il microfono si chiude prima che la domanda parta, e resta chiuso mentre il coach parla")
                .contains("smetti();").contains("voiceChat.lastSpoken.indexOf(words) !== -1")
                .contains("words.split(' ').length < 2");
        assertThat(manda.lastIndexOf("smetti();")).isPositive().isLessThan(manda.indexOf("requestSubmit"));
        assertThat(ScriptSource.function(modulo, "speakTheReply")).as("chi legge non ascolta")
                .doesNotContain("ascolta(").doesNotContain("recognition.start");
        assertThat(ScriptSource.function(modulo, "afterTheReply"))
                .as("quello che dice il server: chiudere, aspettare un tocco, o riascoltare dopo una pausa")
                .contains("closeVoiceChat(null);").contains("setVoiceState('waiting');")
                .contains("window.setTimeout(listenAgain, VOICE_REOPEN_MS);")
                .contains("voiceChat.turns >= VOICE_TURNS");
        assertThat(modulo).as("i numeri della chat vocale, uno per regola")
                .contains("const VOICE_SILENCE_MS = 20000;").contains("const VOICE_MAX_MS = 600000;")
                .contains("const VOICE_TURNS = 8;");
        assertThat(ScriptSource.function(modulo, "ferma")).as("il microfono della barra non comanda la chat vocale")
                .contains("if (!dettando || voiceChat) {");
        assertThat(ScriptSource.function(modulo, "avvia")).contains("if (voiceChat) {");
    }

    /**
     * Dalla revisione indipendente del 25/11, sul codice prima del merge: ogni riapertura del microfono rimetteva a venti
     * secondi il conto del silenzio, e dove il telefono dice «niente da sentire» ogni cinque-otto secondi il conto non
     * scattava mai - una stanza zitta teneva la chat vocale aperta, con lo schermo acceso, fino ai dieci minuti. E il conto
     * restava armato su «Tocca per parlare», che si chiudeva da solo.
     */
    @Test
    @DisplayName("il silenzio lungo conta davvero: riaprire il microfono senza una parola non lo azzera, e fuori dall'ascolto non conta")
    void theLongSilenceReallyCounts() throws IOException {
        String modulo = chat();
        assertThat(ScriptSource.function(modulo, "voiceChatError"))
                .as("«niente da sentire»: si riascolta tenendo il conto").contains("listenAgain(true)")
                .doesNotContain("window.setTimeout(listenAgain,");
        assertThat(ScriptSource.function(modulo, "sendVoiceTurn"))
                .as("un rumore o un'eco scartati: lo stesso").contains("listenAgain(true)");
        assertThat(ScriptSource.function(modulo, "listenAgain"))
                .contains("if (keepSilenceCount !== true || !voiceChat.silenceTimer) {");
        assertThat(ScriptSource.function(modulo, "setVoiceState"))
                .as("su «Tocca per parlare», mentre pensa e mentre parla, il silenzio e la pausa non contano")
                .contains("if (name !== 'listening') {").contains("window.clearTimeout(voiceChat.silenceTimer);")
                .contains("window.clearTimeout(voiceChat.pauseTimer);");
    }

    /** Dalla stessa revisione: una foto scelta prima di aprire la chat vocale partiva con la prima domanda detta. */
    @Test
    @DisplayName("in chat vocale una foto già scelta non parte e una bozza non si perde: tornano tutte e due alla chiusura")
    void aPhotoAndADraftWaitForTheVoiceChatToEnd() throws IOException {
        String modulo = chat();
        assertThat(ScriptSource.function(modulo, "openVoiceChat"))
                .contains("draft: field.value").contains("photo.disabled = true;").contains("voiceChat.photo = photo;");
        assertThat(ScriptSource.function(modulo, "closeVoiceChat"))
                .contains("was.photo.disabled = false;").contains("field.value = was.draft;");
        assertThat(ScriptSource.function(modulo, "speakTheReply"))
                .as("la guardia fa tacere la voce prima di riaprire il microfono").contains("synth.cancel();");
    }

    @Test
    @DisplayName("la chiusura chiesta non si legge come un errore del microfono")
    void anAbortIsNotAnError() throws IOException {
        String errore = ScriptSource.handler(chat(), "error", "errorSuffix(");
        assertThat(errore).contains("event.error === 'aborted'");
    }
}
