package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Eliminare una data dalla Home non ricarica la pagina e non sposta la vista (05/11, Luca: <i>«Eliminando un evento
 * programmato ricarica la pagina [...] con schermata nera lunga e poi scorre veloce fino alla schermata che vedi, no, non deve
 * ricaricare a vista e non deve spostarsi la vista»</i>). Col dito vero (CDP) a 390 e 360: senza, la pagina si ricaricava e la
 * vista saltava da 2328 a 2645 punti; con, nessun caricamento, la vista allo stesso punto, la riga tolta. Qui le regole che lo
 * tengono: la X della riga lo chiede, e lo script lo fa solo dopo la conferma e solo sulle tre pagine.
 */
class TheHomeStaysWhenADateGoesTest {

    @Test
    @DisplayName("la X di una data porta data-stay, e lo script la manda in sottofondo dopo la conferma")
    void theDateGoesWithoutAReload() throws IOException {
        String row = Files.readString(Path.of("src/main/resources/templates/fragments/week-strip.html"));
        assertThat(row).contains("<form class=\"record-erase\" method=\"post\" data-stay");

        String code = ScriptSource.code(ScriptSource.APP);
        int from = code.indexOf("function restaQui(form, premuto) {");
        assertThat(from).as("il modulo che resta qui").isPositive();
        String listener = code.substring(code.indexOf("document.addEventListener('submit', function (event) {", from));
        assertThat(listener.substring(0, listener.indexOf("});")))
                .as("dopo il dialogo di conferma, che ferma il primo invio, e solo sulle tre pagine")
                .contains("event.defaultPrevented").contains("form.hasAttribute('data-stay')").contains("!qui()")
                .contains("restaQui(form, event.submitter)");
        assertThat(ScriptSource.function(code, "restaQui")).contains("scambia(doc, window.location.href, false, true)")
                .as("un rimando altrove è la pagina intera").contains("arrivo.pathname !== window.location.pathname");
        String swap = ScriptSource.function(code, "scambia");
        assertThat(swap).as("ferma: la vista dov'era, senza l'animazione d'arrivo")
                .contains("var dovEra = window.scrollY;").contains("top: fermo ? dovEra : 0").contains("if (!fermo) {");
    }
}
