package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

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
 */
class EveryWayOutLetsGoOfTheMicTest {

    /** Il modulo della casella che si detta (il pasto), dalla sua prima riga alla sua chiusura. */
    private static String casella() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int from = code.indexOf("const Riconoscitore = window.SpeechRecognition || window.webkitSpeechRecognition;");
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
        assertThat(casella()).contains("window.hybrxPagina.quando(chiudi);");
    }

    @Test
    @DisplayName("il dito tenuto fuori dalle tre pagine porta alla chat, e non la fa ascoltare da sola")
    void aHoldThatReloadsDoesNotListen() throws IOException {
        String modulo = chat();
        int parla = modulo.indexOf("parla: function ()");
        String corpo = ScriptSource.block(modulo, modulo.indexOf('{', parla));
        assertThat(corpo).contains("window.location.href = button.getAttribute('href');").doesNotContain("detta=1");
    }

    @Test
    @DisplayName("un microfono che comincia ad ascoltare apre la barra delle azioni, così si vede")
    void aListeningMicIsInView() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int box = code.indexOf("const casella = document.getElementById('actions-toggle');");
        int observer = code.indexOf("new MutationObserver(", box);
        String guarda = ScriptSource.block(code, code.indexOf('{', observer));
        assertThat(guarda).contains("if (!eraInAscolto && ora) {").contains("casella.checked = true;");
    }

    @Test
    @DisplayName("la chiusura chiesta non si legge come un errore del microfono")
    void anAbortIsNotAnError() throws IOException {
        String errore = ScriptSource.handler(chat(), "error", "errorSuffix(");
        assertThat(errore).contains("event.error === 'aborted'");
    }
}
