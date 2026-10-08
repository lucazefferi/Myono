package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Toccare una casella dei numeri la seleziona tutta (Luca, 08/10, cambiando un carico a meta' allenamento: «cliccando il
 * box le cifre dentro devono essere automaticamente selezionate tutte, in modo che l'utente debba solo cliccare e scrivere
 * il nuovo valore»).
 *
 * <p>Visto in Chromium col dito vero (CDP): senza il modulo il tocco metteva il cursore in fondo e scrivere «80» sopra «75»
 * dava «7580»; con il modulo la casella e' selezionata da 0 a 2 e scrivere «80» la sostituisce. Un secondo tocco, dopo
 * mezzo secondo, mette il cursore dove si tocca. Sull'iPhone la selezione fatta durante il fuoco si perde, e per questo si
 * ripete al fotogramma dopo e al rilascio: non verificabile qui, da provare sul telefono. Le prove non hanno un motore
 * JavaScript, quindi qui si tengono le forme su cui il comportamento poggia.
 */
class ATouchedNumberBoxSelectsItselfTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");
    private static final Path TRACKER = Path.of("src/main/resources/templates/fragments/workout-tracker.html");

    private static String module() throws IOException {
        String js = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        int from = js.indexOf("function eUnaCasella(el)");
        assertThat(from).as("il modulo delle caselle c'e'").isPositive();
        return js.substring(js.lastIndexOf("(function () {", from));
    }

    @Test
    @DisplayName("ogni casella dei numeri si seleziona al fuoco, al fotogramma dopo e al rilascio")
    void itSelectsThreeTimes() throws IOException {
        String js = module();
        assertThat(js)
                .contains("el.matches('input.session-box')")
                .as("`focusin` risale e `focus` no: sul documento, in cattura, vale anche per le serie aggiunte dopo")
                .contains("document.addEventListener('focusin', function (event) {")
                .contains("casella.setSelectionRange(0, casella.value.length);")
                .contains("window.requestAnimationFrame(function () { tutto(casella); });")
                .contains("['mouseup', 'pointerup', 'touchend']");
    }

    @Test
    @DisplayName("solo per mezzo secondo da quando prende il fuoco: un secondo tocco mette il cursore dove si tocca")
    void aSecondTouchPlacesTheCaret() throws IOException {
        assertThat(module())
                .contains("var FINESTRA_MS = 600;")
                .contains("casella === ultima && performance.now() - daQuando < FINESTRA_MS");
    }

    @Test
    @DisplayName("le caselle del tracker hanno la classe che il modulo cerca")
    void theTrackerBoxesWearTheClass() throws IOException {
        String tracker = Files.readString(TRACKER, StandardCharsets.UTF_8);
        for (String campo : new String[] {"'reps-'", "'weight-'", "'rest-'"}) {
            int at = tracker.indexOf("th:name=\"" + campo);
            assertThat(at).as("campo %s", campo).isPositive();
            assertThat(tracker.substring(tracker.lastIndexOf("<input", at), at))
                    .as("la casella %s", campo).contains("class=\"session-box\"");
        }
    }
}
