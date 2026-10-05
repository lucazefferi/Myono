package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un testo lungo in una scatola dei numeri si legge intero, invece di tagliarsi.
 *
 * <p>Luca, 05/10: «30-45″» - un plank - nella scatola delle ripetizioni, a 360 punti, si leggeva tagliato, nella
 * scheda come nel tracker. La scatola prende {@code is-long} quando il testo esce (lo misura {@code app.js}) e
 * scende a 16, piu' leggera e con le lettere un poco piu' strette: a 16 e nel peso delle altre scatole il testo
 * chiedeva 51,5 punti e ne aveva 48 a 360, e restava tagliato. E lo script misurava una volta sola, prima che
 * arrivasse il Jost: col carattere di riserva, piu' stretto, la scatola risultava giusta, e «30-45″» restava
 * tagliato al caricamento del tracker e della scheda, finche' non ci si scriveva dentro.
 *
 * <p>Misurato in Chromium sulle tre pagine, a 360 e 390, al caricamento e scrivendo; qui si tiene quello che,
 * tolto, lo rompe.
 */
class ALongTextFitsItsBoxTest {

    /** La scatola con il testo lungo, nelle tre pagine che la disegnano, con la catena vera. */
    private static final Map<String, List<Cascade.El>> BOXES = Map.of(
            "il tracker", Cascade.chain("html", "body", "main.app-shell", "div#workout-tracker",
                    "details.card.session-exercise", "form.session-exercise-form", "div.session-grid.session-grid-kg",
                    "span.session-cell", "input.session-box.is-long"),
            "la scheda", Cascade.chain("html", "body", "main.app-shell", "div#plan-builder",
                    "section#plan-read.plan-read", "ol.plan-read-list", "li.card.plan-read-item", "form.plan-line",
                    "div.session-grid.session-grid-kg", "input.session-box.is-long"),
            "la creazione guidata", Cascade.chain("html", "body", "main.app-shell", "section.card.plan-create",
                    "form.plan-create-wizard", "div#plan-create-steps", "fieldset.plan-create-step",
                    "div.plan-create-exercise-list", "details.plan-create-exercise-card", "div.plan-create-exercise-body",
                    "div.plan-create-set-block", "div.plan-create-set-list",
                    "div.session-grid.session-grid-kg.plan-create-set-row", "input.session-box.is-long"));

    @Test
    @DisplayName("la scatola con il testo lungo scende a 16, piu' leggera e piu' stretta, e non sotto")
    void theLongBoxShrinksButNotBelowSixteen() throws IOException {
        Cascade sheet = Cascade.app();
        for (Map.Entry<String, List<Cascade.El>> box : BOXES.entrySet()) {
            Cascade.Winner size = sheet.winner(box.getValue(), "font-size", Cascade.Context.PHONE);
            assertThat(size).as(box.getKey() + ": la misura").isNotNull();
            assertThat(size.value()).as("%s: vince «%s» - sotto i 16 Safari su iPhone ingrandisce la pagina",
                    box.getKey(), size.selector()).isEqualTo("16px");
            Cascade.Winner weight = sheet.winner(box.getValue(), "font-weight", Cascade.Context.PHONE);
            assertThat(weight.value()).as("%s: vince «%s» - nel peso delle altre a 16 non ci sta",
                    box.getKey(), weight.selector()).isEqualTo("500");
            Cascade.Winner spacing = sheet.winner(box.getValue(), "letter-spacing", Cascade.Context.PHONE);
            assertThat(spacing).as(box.getKey() + ": la spaziatura").isNotNull();
            assertThat(spacing.value()).as("%s: vince «%s»", box.getKey(), spacing.selector()).startsWith("-");
        }
    }

    @Test
    @DisplayName("lo script toglie la classe a tutte prima di leggere, e rimisura quando arrivano i caratteri")
    void theScriptMeasuresWhenTheFontsArrive() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String measure = ScriptSource.function(code, "misuraLeScatole");
        assertThat(measure).as("misura col testo nella sua misura piena")
                .contains("classList.remove('is-long')")
                .contains("box.scrollWidth > box.clientWidth")
                .contains("classList.add('is-long')");
        assertThat(measure.indexOf("classList.remove('is-long')"))
                .as("prima si tolgono le classi, poi si legge").isLessThan(measure.indexOf("scrollWidth"));

        int start = code.indexOf("function misuraLeScatole");
        String module = code.substring(start, code.indexOf("})();", start));
        assertThat(ScriptSource.function(module, "misuraTutte")).contains("osserva.observe(box)");
        assertThat(module)
                .as("quando arriva il carattere: misurata prima, col carattere di riserva, la scatola sembra giusta")
                .containsPattern("document\\.fonts\\.ready\\.then\\(function \\(\\) \\{ misuraTutte\\(document\\); \\}\\)")
                .containsPattern("addEventListener\\('loadingdone', function \\(\\) \\{ misuraTutte\\(document\\); \\}\\)");
        assertThat(ScriptSource.handler(module, "input", "misuraLeScatole")).as("scrivendo").isNotEmpty();
        assertThat(ScriptSource.handler(module, "htmx:afterSwap", "misuraTutte")).as("dopo uno scambio").isNotEmpty();
    }
}
