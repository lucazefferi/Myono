package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.service.WorkoutSessionService;

/**
 * <b>Il «+» delle serie nel foglio si ferma dove si ferma il salva.</b>
 *
 * <p>Verifica nel browser del taglio 4a (26/09, D2): un esercizio con una serie, il «+» toccato 21
 * volte, 22 righe scritte, «Aggiorna la scheda»: ne restavano 20, e la 21 e la 22 sparivano sotto
 * «Scheda salvata». Il «+» con lo script è una bozza nella pagina ({@code addDraftSet} in app.js) e
 * non aveva tetto. Adesso il numero lo scrive il server sulla lista ({@code data-set-most}, dalla
 * costante del salva), lo script non fa nascere la riga oltre e scopre la frase del tetto; il server,
 * se ne riceve di più, rifiuta invece di troncare ({@code ARefusedSaveWritesNothingTest}).
 *
 * <p>Il numero si prova sulla pagina resa; il gesto dello script sul sorgente, con la guardia che
 * prova anche se stessa, e il resto lo misura il browser.
 */
class TheDraftPlusStopsAtTheCeilingTest {

    private static final Path JS = Path.of("src/main/resources/static/js/app.js");

    @Test
    @DisplayName("la lista del foglio porta il tetto del server, e ogni esercizio la frase del tetto")
    void theSheetCarriesTheServersCeiling() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), "true"));
        String list = TemplatePages.element(page, "id=\"plan-exercise-list\"");
        assertThat(list).isNotEmpty();
        assertThat(list.substring(0, list.indexOf('>')))
                .contains("data-set-most=\"" + WorkoutSessionService.MAX_SETS_PER_EXERCISE + "\"");
        assertThat(list).containsPattern("<p[^>]*data-plan-set-full[^>]*\\shidden[^>]*>\\s*L&#39;esercizio è pieno");
    }

    @Test
    @DisplayName("lo script non fa nascere una serie oltre il tetto")
    void theScriptStopsAtTheCeiling() throws IOException {
        assertThat(stopsAtTheCeiling(Files.readString(JS, StandardCharsets.UTF_8))).isTrue();
    }

    /** La guardia prova anche se stessa: l'addDraftSet di prima, senza il controllo, non passa. */
    @Test
    @DisplayName("la guardia non passa sull'addDraftSet di prima")
    void theGuardSeesTheOldPlus() {
        String before = String.join("\n",
                "function mostSets() { return parseInt(root.dataset.setMost, 10); }",
                "function addDraftSet(exercise) {",
                "  var target = exercise.querySelector('.plan-sets');",
                "  target.appendChild(template.content.firstElementChild.cloneNode(true));",
                "  renumber();",
                "}");
        assertThat(stopsAtTheCeiling(before)).isFalse();
        String after = before.replace("  target.appendChild",
                "  if (setRows(exercise).length >= mostSets()) { full.hidden = false; return false; }\n  target.appendChild");
        assertThat(stopsAtTheCeiling(after)).isTrue();
    }

    private static boolean stopsAtTheCeiling(String js) {
        String code = js.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        int start = code.indexOf("function addDraftSet(");
        if (start < 0 || !code.contains("dataset.setMost")) {
            return false;
        }
        int check = code.indexOf("setRows(exercise).length >= mostSets()", start);
        int append = code.indexOf(".appendChild(", start);
        return check > start && append > check;
    }
}
