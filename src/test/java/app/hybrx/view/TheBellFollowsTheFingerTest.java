package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>La campana della barra in basso segue il dito, e su un'icona si ferma e si allarga con lei</b> (Luca, 04/11: «La
 * campana sulla barra home deve sempre seguire dove sta toccando il dito [...] E quando si attiva un'icona, la campana si
 * ferma su quell'icona e si espande insieme a lei»; e «ovviamente deve ancora funzionare la logica del + e delle icone
 * secondarie»; il mock approvato, sei momenti più il «+» e le tessere).
 *
 * <p>Provata col dito vero (CDP) nel browser, misurando la cima della campana contro il dito; qui le regole che la tengono:
 * il modulo della campana sa inseguire e lasciare, e il gesto della barra glielo chiede senza toccare il «+» e le tessere.
 */
class TheBellFollowsTheFingerTest {

    private static String code() throws IOException {
        return ScriptSource.code(ScriptSource.APP);
    }

    private static String wave(String code) {
        int from = code.indexOf("var CHIAVE = 'hybrxBarWave';");
        assertThat(from).as("il modulo della campana").isPositive();
        return code.substring(from, code.indexOf("})();", from));
    }

    private static String gesture(String code) {
        int from = code.indexOf("const piu = document.querySelector('label.actions-fab');");
        assertThat(from).as("il gesto sul «+»").isPositive();
        return code.substring(from, code.indexOf("})();", from));
    }

    @Test
    @DisplayName("la campana sa inseguire il dito, fermarsi allargata su un'icona e tornare alla pagina")
    void theBellCanFollowAndLetGo() throws IOException {
        String w = wave(code());
        assertThat(w).contains("dito: function (x, icona)").contains("lascia: function ()");
        // Allargata insieme all'icona: piu' larga e piu' alta, e la larghezza entra nel tracciato.
        assertThat(w).contains("var ALLARGATA = 1.5;");
        // Sopra il dito (04/11 sera): la campana sale fin sopra l'icona alzata.
        assertThat(ScriptSource.function(w, "misuraIcona")).contains("getPropertyValue('--icona-alzata')");
        assertThat(ScriptSource.function(w, "tracciato")).contains("larghezzaCampana() / 2 * (k || 1)");
        // Un inseguimento morbido, un fotogramma alla volta; con «riduci movimento» va subito al suo posto.
        assertThat(ScriptSource.function(w, "insegui")).contains("requestAnimationFrame(insegui)");
    }

    /**
     * Al dito alzato la campana torna sotto l'icona A RIPOSO (04/11 sera, Luca: «la campana rimane dilatata in alto»): l'icona
     * scelta e' ancora 34 punti sopra la barra quando il dito si alza, e misurando il disegno com'era la campana restava fuori
     * dalla barra - col dito vero a 390, cima a -10 invece che a 10.
     */
    @Test
    @DisplayName("tornando, la campana misura l'icona a riposo, e torna larga come sempre")
    void theBellComesBackToTheIconAtRest() throws IOException {
        String bersaglio = ScriptSource.function(wave(code()), "bersaglio");
        assertThat(bersaglio).contains("misuraIcona(attiva)").contains("k: 1")
                .as("non il disegno com'e' adesso, che puo' essere ancora alzato").doesNotContain("getBoundingClientRect");
    }

    @Test
    @DisplayName("l'icona scelta sale sopra il dito, a 1,5 come le tessere")
    void theChosenIconRisesAboveTheFinger() throws IOException {
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        assertThat(css).contains("  --icona-alzata: 34px;")
                .contains(".bottom-bar > .bar-icon.is-chosen > svg { scale: 1.5; translate: 0 calc(-1 * var(--icona-alzata)); }");
    }

    @Test
    @DisplayName("il gesto della barra muove la campana; sopra le tessere resta sotto il «+»")
    void theGestureMovesTheBell() throws IOException {
        String g = gesture(code());
        String follow = ScriptSource.function(g, "segui");
        assertThat(follow).contains("campana(event, qui)");
        String bell = ScriptSource.function(g, "campana");
        assertThat(bell).contains("window.hybrxOnda.dito(event.clientX, qui.icona || null)")
                .as("salendo verso le tessere la campana resta dov'era").contains("if (qui.tessera || qui.sopra)");
        assertThat(ScriptSource.function(g, "fine")).contains("window.hybrxOnda.lascia()");
        // La logica del «+» e delle tessere non cambia.
        assertThat(follow).contains("casella.checked = true;").contains("(qui.icona || !qui.sopra)");
    }
}
