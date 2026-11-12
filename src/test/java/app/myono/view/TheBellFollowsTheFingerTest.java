package app.myono.view;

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
    @DisplayName("il gesto della barra muove la campana; sul «+» e sulle tessere sta centrata sotto il «+»")
    void theGestureMovesTheBell() throws IOException {
        String g = gesture(code());
        String follow = ScriptSource.function(g, "segui");
        assertThat(follow).contains("campana(event, qui)");
        String bell = ScriptSource.function(g, "campana");
        assertThat(bell).contains("window.hybrxOnda.dito(event.clientX, qui.icona || null)")
                // 05/11, Luca: «Quando scorro il dito sul + attivando icone secondarie la barra deve sempre centrarsi bene su
                // icona +». Sul «+» e sulle tessere aperte la campana sta sotto il centro del «+», non sotto la x del dito.
                .as("sul «+» e sulle tessere aperte, centrata sul «+»")
                .contains("if (qui.piu || (casella.checked && (qui.tessera || qui.sopra))) {\n        window.hybrxOnda.sotto(piu);");
        String w = wave(code());
        assertThat(w).contains("sotto: function (elemento)");
        assertThat(ScriptSource.function(w, "insegui")).as("il centro si rimisura mentre la barra si allarga")
                .contains("if (a.sotto) {").contains("a.sotto.getBoundingClientRect()");
        assertThat(ScriptSource.function(g, "fine")).contains("window.hybrxOnda.lascia()");
        // La logica del «+» e delle tessere non cambia.
        assertThat(follow).contains("metti(true);").contains("(qui.icona || !qui.sopra)");
    }

    /**
     * Aperte le tessere, la campana resta sotto il «+», anche aperte con un tocco e a dito alzato (06/11, Davide: «La
     * campana deve spostarsi sul + e rimanerci centrata anche quando apro le icone secondarie con tocco»). Fino ad allora ci
     * stava solo col dito giu': al tocco tornava sotto la pagina con le tessere ancora aperte. Col dito vero a 390 il centro
     * della campana e quello del «+» coincidono, e chiusa la barra torna sotto la pagina.
     */
    @Test
    @DisplayName("con la seconda barra aperta la campana sta sotto il «+», e chiusa torna sotto la pagina")
    void theBellStaysUnderThePlusWhileTheBarIsOpen() throws IOException {
        String code = code();
        String w = wave(code);
        assertThat(ScriptSource.function(w, "bersaglio")).contains("var piu = centroDelPiu();")
                .contains("cx: piu === null ? riposo.cx : piu");
        assertThat(ScriptSource.function(w, "centroDelPiu")).contains("getElementById('actions-toggle')")
                .contains("!casella.checked").contains("querySelector('.actions-fab')");
        assertThat(w).contains("barra: function () {");
        // Ogni apertura e chiusura lo dice alla campana: lo script da metti, il tocco sulla <label> dal change.
        int from = code.indexOf("  const casella = document.getElementById('actions-toggle');");
        String bar = code.substring(from, code.indexOf("})();", from));
        assertThat(ScriptSource.function(bar, "metti")).contains("casella.checked = aperta;").contains("avvisaLaCampana();");
        assertThat(bar).contains("casella.addEventListener('change', avvisaLaCampana);")
                .as("nessuna apertura o chiusura che la campana non sa").doesNotContainPattern("casella\\.checked = (?!aperta;)");
    }

    /**
     * La campana elastico (04/11, Luca, con il mock approvato: «la base della campana non si muove [...] il vertice della
     * campana si muove in linea retta puntando a dove sta toccando il dito», e «quando stacco il dito torna normale e se torno
     * nella barra col dito riprende a comportarsi come prima»). Col dito vero a 390: sulla chat la cima a 254, fuori in alto a
     * sinistra a 213, a destra a 287, di nuovo sulla chat a 254.
     */
    @Test
    @DisplayName("col dito fuori dalla barra la cima punta il dito; sulla barra e al dito alzato torna dritta")
    void theBellIsAnElastic() throws IOException {
        String code = code();
        String w = wave(code);
        assertThat(w).contains("function tracciato(cx, h, k, a)");
        assertThat(ScriptSource.function(w, "tracciato")).as("la cima ruota attorno alla base, alla stessa distanza")
                .contains("var cimaX = cx + seno * h;")
                .contains("var cimaY = giu - coseno * h;");
        assertThat(w).contains("var ELASTICO_MAX = 55 * Math.PI / 180;").contains("tira: function (x, y)");
        assertThat(ScriptSource.function(w, "insegui")).as("una molla verso l'angolo del dito")
                .contains("Math.atan2(tiro.x - baseX, baseY - tiro.y)").contains("* MOLLA) * ATTRITO");
        int dito = w.indexOf("dito: function (x, icona)");
        assertThat(w.substring(dito, w.indexOf("lascia: function ()", dito))).as("tornato sulla barra: dritta")
                .contains("tiro = null;");
        assertThat(w.substring(w.indexOf("lascia: function ()"))).as("dito alzato: dritta").contains("tiro = null;");
        String g = gesture(code);
        assertThat(ScriptSource.function(g, "campana")).as("solo partito da un'icona e con le tessere chiuse")
                .contains("!gesto.daPiu && !casella.checked").contains("fuoriDallaBarra(event)")
                .contains("window.hybrxOnda.tira(event.clientX, event.clientY)");
    }

    /**
     * Il tocco veloce lascia ferme le icone, e il ritorno e' a gelatina (04/11, Luca: «le icone devono rimanere immobili col
     * tocco normale. Devono alzarsi solo quando le evidenzio col tocco prolungato», e «fa un po' come una gelatina, fa qualche
     * fluttuazione, qualche rimbalzo e poi torna normale»).
     */
    @Test
    @DisplayName("un'icona sale solo col dito tenuto; tornando giu' la campana fa la gelatina")
    void aQuickTapLeavesTheIconStillAndTheBellWobblesBack() throws IOException {
        String code = code();
        String g = gesture(code);
        assertThat(g).as("al dito giu' su un'icona, l'icona e la campana aspettano TOCCO_MS")
                .contains("gesto.alza = window.setTimeout(() => {").contains("}, TOCCO_MS);");
        assertThat(ScriptSource.function(g, "segui")).as("fermo sulla sua icona prima del tocco prolungato: niente sale")
                .contains("if (dove(event).icona === gesto.partenza) {");
        String w = wave(code);
        assertThat(w).contains("var GELATINA_MS = 500;").contains("1 - Math.exp(-4.2 * p) * Math.cos(4.4 * Math.PI * p)");
        assertThat(ScriptSource.function(w, "scorri")).as("da alzata scende a gelatina").contains("var e = scende ? gelatina(p) : liscia;");
    }

    /**
     * La campana va al doppio della velocità (07/11, Luca: «raddoppia la velocità delle animazioni della linea sulla barra, sia
     * di rimbalzo che di tutto, di quando torna a posto»): la corsa da un'icona all'altra in 210 ms invece di 420, la gelatina
     * in 500 invece di 1000, e l'inseguimento del dito e la molla dell'elastico fanno due passi per fotogramma invece di uno -
     * la stessa curva, in metà del tempo.
     */
    @Test
    @DisplayName("la campana va al doppio della velocità: corsa, gelatina, inseguimento ed elastico")
    void theBellIsTwiceAsFast() throws IOException {
        String w = wave(code());
        assertThat(w).contains("var DURATA = 210;").contains("var GELATINA_MS = 500;").contains("var PASSI = 2;");
        assertThat(ScriptSource.function(w, "insegui")).as("due passi della molla e dell'inseguimento per fotogramma")
                .contains("for (var passo = 0; passo < PASSI; passo++) {");
    }
}

