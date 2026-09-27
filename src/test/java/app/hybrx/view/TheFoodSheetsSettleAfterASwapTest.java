package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Dopo uno scambio HTMX i fogli del cibo tornano a riposo, e la frase si vede</b> (taglio 6, critica della
 * pagina E1 ed E3; verifica delle prove, V18, V19 e V19b, 26/09).
 *
 * <p>Il blocco {@code htmx:afterSettle} di {@code app.js} fa tre cose che nessuna prova guardava: dopo un
 * rifiuto rimette il salva com'era (senza, «Salvataggio…» per sempre: il foglio non si scambia e nessuno
 * toglie {@code is-saving}); dopo un rifiuto per la foto la toglie (rimandarla sarebbe rifiutata, e pagata,
 * di nuovo); dopo uno scambio riuscito porta in vista la frase del coach sul pasto appena registrato.
 *
 * <p><b>È una guardia sul sorgente, e lo dice.</b> La suite non ha un motore che esegua lo script, quindi il
 * comportamento vero si guarda nel browser col dito (skill {@code controllo-ui}: il rifiuto con il modello
 * finto, il salva che torna «Registra», la foto tolta, la frase in vista - rifatto il 26/09 a 360 e 390); qui
 * si tiene che le righe che lo fanno ci siano, dentro al blocco giusto e senza i commenti. Con la prova della
 * guardia sulle tre stesure sbagliate.
 */
class TheFoodSheetsSettleAfterASwapTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    @Test
    @DisplayName("il salva torna a riposo, la foto rifiutata si toglie, la frase del coach si porta in vista")
    void theBlockDoesTheThreeThings() throws IOException {
        String block = block(Files.readString(JS, StandardCharsets.UTF_8));

        assertThat(problems(block)).as(block).isEmpty();
    }

    /** La guardia prova anche se stessa: ognuna delle tre righe tolta è un rosso. */
    @Test
    @DisplayName("la guardia vede ognuna delle tre righe mancare")
    void theGuardSeesEachMissingLine() throws IOException {
        String block = block(Files.readString(JS, StandardCharsets.UTF_8));
        for (String line : List.of("save.classList.remove('is-saving');", "if (clear) clear.click();",
                "inView(where.querySelector('.meal-advice[data-arrive-here], .card > .alert[data-arrive-here]'));")) {
            assertThat(block).contains(line);
            assertThat(problems(block.replace(line, ""))).as("senza «%s»", line).isNotEmpty();
        }
    }

    /** Quello che manca al blocco, detto con le parole della pagina; vuoto se c'è tutto. */
    static List<String> problems(String block) {
        List<String> missing = new java.util.ArrayList<>();
        if (!block.contains("document.body.addEventListener('htmx:afterSettle'")) {
            missing.add("l'ascolto di htmx:afterSettle");
        }
        // Dentro a un foglio, o dentro alla piega del pasto della home (27/09): lo stesso modulo, lo stesso posto
        // della frase. Senza la piega, una foto rifiutata dalla home restava scelta, e la si ripagava.
        if (!block.matches("(?s).*if \\(/-error\\$/\\.test\\(where\\.id\\) && where\\.closest\\('dialog, details\\.meal-log'\\)\\).*")) {
            missing.add("il ramo del rifiuto, sul posto della frase dentro a un foglio o alla piega del pasto");
        }
        if (!block.contains("form.querySelectorAll('[data-sheet-save].is-saving')")
                || !block.contains("save.classList.remove('is-saving');")
                || !block.contains("save.removeAttribute('aria-busy');")
                || !block.contains("word.textContent = save.dataset.idleLabel;")) {
            missing.add("il salva rimesso a riposo, con la sua parola");
        }
        if (!block.contains("where.querySelector('[data-photo-again]')") || !block.contains("if (clear) clear.click();")) {
            missing.add("la foto tolta dopo un rifiuto della foto");
        }
        if (!block.contains("if (where.id === 'nutrition') {")
                || !block.contains("inView(where.querySelector('.meal-advice[data-arrive-here], .card > .alert[data-arrive-here]'));")) {
            missing.add("la frase del coach in vista dopo lo scambio del contenitore");
        }
        return missing;
    }

    /** Il blocco del cibo dopo uno scambio, senza i commenti: dal suo titolo al blocco dopo. */
    static String block(String script) {
        int title = script.indexOf("Il cibo di oggi dopo uno scambio");
        assertThat(title).as("il blocco c'è").isPositive();
        int start = script.indexOf("*/", title) + 2;
        int end = script.indexOf("/* ------", script.indexOf("})();", start));
        return script.substring(start, end).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
    }
}
