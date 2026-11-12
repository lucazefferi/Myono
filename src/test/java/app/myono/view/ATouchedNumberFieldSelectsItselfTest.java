package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Toccare un campo di numeri lo seleziona tutto (Luca, 08/10, cambiando un carico a meta' allenamento: «cliccando il box le
 * cifre dentro devono essere automaticamente selezionate tutte, in modo che l'utente debba solo cliccare e scrivere il nuovo
 * valore»; e dopo: «stessa logica in tutti i campi in cui si puo' inserire valori. Anche se era vuoto, inserisco un valore e
 * dopo voglio modificarlo»).
 *
 * <p>Visto in Chromium col dito vero (CDP): senza il modulo il tocco metteva il cursore in fondo e scrivere «80» sopra «75»
 * dava «7580»; con il modulo il campo e' selezionato da 0 a 2, anche al secondo tocco, anche per un {@code type="number"}, e
 * anche un campo vuoto riempito con «15» e toccato di nuovo si seleziona da 0 a 2. Un campo di testo lungo (un nome) tiene il
 * cursore dove si tocca. Sull'iPhone la selezione fatta durante il fuoco si perde, e per questo si ripete: non verificabile
 * qui, da provare sul telefono. Le prove non hanno un motore JavaScript, quindi qui si tengono le forme su cui poggia.
 */
class ATouchedNumberFieldSelectsItselfTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");
    private static final Path TRACKER = Path.of("src/main/resources/templates/fragments/workout-tracker.html");

    private static String module() throws IOException {
        String js = Files.readString(SCRIPT, StandardCharsets.UTF_8);
        int from = js.indexOf("function eUnCampo(el)");
        assertThat(from).as("il modulo dei campi di numeri c'e'").isPositive();
        return js.substring(js.lastIndexOf("(function () {", from));
    }

    @Test
    @DisplayName("i campi di valori: inputmode decimale o numerico e type=number; i testi e le note no")
    void whichFields() throws IOException {
        String js = module();
        assertThat(js).contains(
                "var CAMPI = 'input[inputmode=\"decimal\"], input[inputmode=\"numeric\"], input[type=\"number\"], input.session-box';");
        String selettore = js.substring(js.indexOf("var CAMPI"), js.indexOf(";", js.indexOf("var CAMPI")));
        assertThat(selettore).as("un nome o una nota: li' un tocco serve a mettere il cursore")
                .doesNotContain("textarea").doesNotContain("type=\"text\"").doesNotContain("input,");
    }

    @Test
    @DisplayName("si seleziona al fuoco e a ogni tocco, e si riprova dopo il rilascio finche' il valore e' quello del tocco")
    void itSelectsOnEveryTouch() throws IOException {
        String js = module();
        assertThat(js)
                .as("`focusin` risale e `focus` no: sul documento, in cattura, vale anche per i campi che arrivano dopo")
                .contains("document.addEventListener('focusin', function (event) {")
                .contains("['mouseup', 'pointerup', 'touchend']")
                .as("anche un campo svuotato, riempito e toccato di nuovo; e un type=number, che non ha un cursore da leggere")
                .contains("campo.selectionStart === null || campo.selectionStart === campo.selectionEnd")
                .contains("campo.select();")
                .as("chi ha gia' cominciato a scrivere non si riseleziona: la seconda cifra andrebbe persa")
                .contains("campo.value === valore && senzaSceltaDellAtleta(campo)")
                .contains("window.requestAnimationFrame(riprova);")
                .contains("window.setTimeout(riprova, 60);")
                .contains("window.setTimeout(riprova, 160);");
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
