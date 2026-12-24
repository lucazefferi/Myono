package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni comando che si preme fa un piccolo battito: un'icona si stringe del 20% (toccata lei, lei sola), una scritta del 10%;
 * **mai un riquadro** (Luca, 29/09: <i>«sostituisci la rotazione degli elementi cliccabili con un piccolo battito tipo
 * contrazione»</i>, poi <i>«togliere dai box e lasciale solo su icone singole e scritte»</i>); e dove il telefono lo sa
 * fare c'e' una vibrazione leggerissima. Una regola per tutta l'applicazione: un ascolto solo sul documento, e un
 * foglio di stile solo.
 *
 * <p>Non si puo' provare qui che il telefono vibri, ne' che il battito «si veda»: si provano le cose che, tolte, spengono
 * la regola senza rompere niente - la classe che nessuno mette, il battito scritto su {@code transform} (raddrizzerebbe il
 * chevron delle pieghe), l'animazione con «riduci movimento», la barra in basso o il menu che battono, la rotazione che
 * ricompare.
 */
class EveryTapIsFeltTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    private static String js() throws IOException {
        String source = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        int start = source.indexOf("Il tocco si sente e si vede");
        assertThat(start).as("il blocco del tocco in app.js").isPositive();
        // Fino al modulo dopo, e non alla fine del file: il dito sui grafici (22/11) sta in fondo e mette il fumetto dove va.
        int end = source.indexOf("\n/* ------", start);
        return source.substring(start, end > 0 ? end : source.length()).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("l'icona si stringe del 25%, la scritta del 15% (10/12: cinque punti in piu'), con scale e non transform")
    void theBeatIsTwentyForIconsAndTenForTheRest() throws IOException {
        String css = css();
        int at = css.indexOf("@keyframes tap-beat {");
        assertThat(at).as("il battito dell'icona c'e'").isPositive();
        assertThat(css.substring(at, css.indexOf("\n}", at)))
                .containsPattern("0%,\\s*100%\\s*\\{\\s*scale:\\s*1;").containsPattern("40%\\s*\\{\\s*scale:\\s*\\.75;")
                .as("la proprieta' `scale`, indipendente: `transform` raddrizzerebbe il chevron delle pieghe")
                .doesNotContain("transform").doesNotContain("rotate");
        int soft = css.indexOf("@keyframes tap-beat-soft {");
        assertThat(soft).as("il battito piu' lieve c'e'").isPositive();
        assertThat(css.substring(soft, css.indexOf("\n}", soft))).containsPattern("40%\\s*\\{\\s*scale:\\s*\\.85;")
                .doesNotContain("transform");
        assertThat(css).as("la rotazione non c'e' piu'").doesNotContain("tap-rotate").doesNotContain("is-tapped-soft")
                .doesNotContain("is-tapped-static");
    }

    @Test
    @DisplayName("si anima solo se l'atleta non ha chiesto di ridurre il movimento: l'icona, il comando e il riquadro")
    void reducedMotionIsRespected() throws IOException {
        String css = css();
        int guard = css.indexOf("@media (prefers-reduced-motion: no-preference) {\n  .is-tapped-icon {");
        assertThat(guard).as("l'animazione sta dentro alla guardia").isPositive();
        String block = css.substring(guard, css.indexOf("\n}", guard));
        assertThat(block).contains(".is-tapped-icon { animation: tap-beat ")
                .contains(".is-tapped { animation: tap-beat-soft ");
        assertThat(css).as("mai un riquadro: la classe del riquadro non c'e' piu'").doesNotContain("is-tapped-box");
        assertThat(css.replaceAll("(?s)@media \\(prefers-reduced-motion: no-preference\\) \\{.*?\\n\\}", ""))
                .as("fuori dalla guardia nessuno anima niente").doesNotContain("animation: tap-beat");
    }

    @Test
    @DisplayName("lo script mette le classi al pointerdown, le toglie a fine animazione e vibra sul click")
    void theScriptDoesItOnce() throws IOException {
        String js = js();
        assertThat(js).contains("addEventListener('pointerdown'").contains("'is-tapped'")
                .contains("event.animationName === 'tap-beat'").contains("event.animationName === 'tap-beat-soft'")
                .contains("addEventListener('click'");
        assertThat(js).as("toccata l'icona si stringe lei sola, del 20%: non la scritta accanto ne' il riquadro")
                .contains("var ICON = 'svg, .ico,").contains("restart(icon, 'is-tapped-icon');")
                .contains("if (icon && el.contains(icon))").contains("if (isIconControl(el))")
                .contains("function isIconControl(el)");
        assertThat(js).as("niente resta a meta': un timer di sicurezza e la pagina che torna dalla cache")
                .contains("var SAFETY_MS = 800;").contains("addEventListener('pageshow'");
        // E le icone della barra in basso, dal 04/11 (Luca: «le icone devono rimanere immobili col tocco normale»).
        assertThat(js).as("le voci del menu laterale non battono, e nemmeno il pannello che le contiene; le icone della barra ferme")
                .contains("var NEVER_MOVES = '.menu-panel, .bottom-bar > .bar-icon, .actions-scrim, .recovery-3d';").contains("el.closest(NEVER_MOVES)");
        assertThat(js).as("mai un riquadro: ne' la carta ne' la tessera che contiene il comando")
                .doesNotContain("boxAround").doesNotContain("is-tapped-box").doesNotContain("MAX_BOX_HEIGHT")
                .doesNotContain("NOT_A_BOX");
        assertThat(js).as("in ordine: Android, iPhone (il plugin di Capacitor l'app nativa non lo porta)")
                .contains("navigator.vibrate(8)").contains("iosTick()");
        assertThat(js).as("l'interruttore del tick: un'etichetta nascosta con dentro `switch`, nella testata")
                .contains("input.setAttribute('switch', '')").contains("tickLabel.hidden = true")
                .contains("document.head.appendChild(tickLabel)").contains("tickLabel.click()");
        assertThat(js).as("la CSP blocca lo stile in linea").doesNotContain(".style");
        assertThat(js).as("un ascolto per bottone si perderebbe a ogni scambio HTMX")
                .doesNotContain("querySelectorAll('button");
    }

    /**
     * Le vibrazioni che dicono qualcosa (lotto 1b dei moduli in esecuzione, 10/10): una a PAUSA, due a RIPRENDI, tre al
     * bersaglio della corsa dal vivo - Luca: «un tocco in tasca ferma il tempo in silenzio». PAUSA e RIPRENDI vibrano da
     * se', dal cambio di stato, e il tic di casa li salta: su iPhone i due si sommavano, e un tocco nei 400 ms di quiete
     * della corsa avrebbe vibrato senza che succedesse niente. La pagina resa, e i due script.
     */
    @Test
    @DisplayName("PAUSA e RIPRENDI vibrano da se', una e due volte, il bersaglio tre, e il tic di casa li salta")
    void theRunSaysWhatHappenedWithAVibration() throws IOException {
        java.util.Map<String, Object> model = new java.util.HashMap<>();
        model.put("fullScreen", true);
        model.put("draftOwner", "0123456789abcdef0123456789abcdef");
        model.put("runSport", app.myono.model.SportType.RUNNING);
        String page = TemplatePages.main("training/live-run", model);
        assertThat(TemplatePages.element(page, "data-run-pause")).contains("data-haptic-own");
        assertThat(TemplatePages.element(page, "data-run-resume")).contains("data-haptic-own");
        assertThat(TemplatePages.element(page, "data-run-start")).doesNotContain("data-haptic-own");

        String js = js();
        int click = js.indexOf("document.addEventListener('click'");
        assertThat(js.substring(click, js.indexOf("}, true);", click))).contains("el.closest('[data-haptic-own]')");
        assertThat(js).contains("window.myonoVibra = function (times)")
                .contains("var PATTERNS = { 1: [220], 2: [70, 120, 70], 3: [70, 100, 70, 100, 70] };")
                .contains("app.haptic({ style: STYLES[times] })");

        String run = Files.readString(Path.of("src/main/resources/static/js/run.js"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(run.substring(run.indexOf("function pause()"), run.indexOf("function resumeRun()")))
                .contains("vibrate(1);");
        assertThat(run.substring(run.indexOf("function resumeRun()"), run.indexOf("function stop()")))
                .contains("vibrate(2);");
        assertThat(run).contains("vibrate(3);").doesNotContain("navigator.vibrate");
    }

    /**
     * Nell'app le vibrazioni passano dal pezzo nativo (02/11, Luca: «implementa tutte le vibrazioni nelle app che avevamo
     * messo (ora non va)»): su iPhone il tic passava dal trucco dell'interruttore, che in WKWebView non vibra, e su Android
     * da navigator.vibrate(8). Il tic chiede "tap" al comando haptic prima di tutto, e i ritmi pure; il browser viene dopo.
     * E la fine del recupero vibra per la stessa strada, non con navigator.vibrate.
     */
    @Test
    @DisplayName("nell'app il tic e i ritmi passano dal comando nativo, prima del browser; la fine del recupero anche")
    void inTheAppTheVibrationIsNative() throws IOException {
        String js = js();
        String tick = js.substring(js.indexOf("function tick()"), js.indexOf("window.myonoTic"));
        assertThat(tick.indexOf("app.haptic({ style: 'tap' })")).as("prima il comando nativo").isPositive()
                .isLessThan(tick.indexOf("browserTick()"));
        String vibra = js.substring(js.indexOf("window.myonoVibra = function (times)"));
        vibra = vibra.substring(0, vibra.indexOf("document.addEventListener('click'"));
        assertThat(vibra.indexOf("app.haptic(")).isPositive().isLessThan(vibra.indexOf("navigator.vibrate(PATTERNS[times]);\n        return;"));
        // Senza i commenti di riga anche: quello accanto dice perche' navigator.vibrate non c'e' piu'.
        String all = ScriptSource.code(ScriptSource.APP);
        String rest = all.substring(all.indexOf("var pillola = document.querySelector('[data-rest-timer]');"));
        rest = rest.substring(0, rest.indexOf("function parti("));
        assertThat(rest).contains("window.myonoVibra(1);").doesNotContain("navigator.vibrate");
    }

    @Test
    @DisplayName("sono comandi: i bottoni, i segni, le frecce, le pieghe, i fogli e le righe che aprono qualcosa")
    void whatCountsAsAButton() throws IOException {
        String js = js();
        int from = js.indexOf("var TAPPABLE");
        String selector = js.substring(from, js.indexOf(';', from));
        assertThat(selector).contains("button,").contains(".btn").contains("summary").contains(".orb-x")
                .contains(".page-top-sign").contains(".week-nav").contains(".mic-fab").contains(".bottom-bar a")
                .contains("[data-sheet-open]").contains("[data-sheet-close]")
                .contains("a.record-open").as("i campi non sono comandi").doesNotContain("input");
        // Dal 04/11 ogni collegamento (Luca: «deve farlo qualsiasi elemento interagibile dell'app»).
        assertThat(selector).contains("a[href]");
    }

    /**
     * Una riga che si tocca batte intera, cornice e comandi compresi, e una carta grande batte del 4% (04/11, Luca: «Card Test
     * dei 5 km se toccata si comprime e sposta assieme anche l'icona di modifica»: batteva il collegamento dentro alla
     * tessera, penna compresa, con la cornice e la X ferme).
     */
    @Test
    @DisplayName("una riga batte intera, e una carta grande batte piano")
    void aRowBeatsWhole() throws IOException {
        String js = js();
        int from = js.indexOf("function beating(el)");
        String beating = js.substring(from, js.indexOf("\n  }\n", from));
        assertThat(beating).contains("el.matches('.record-open') && el.parentElement && el.parentElement.matches('.record-tile')")
                .contains("return el.parentElement;");
        assertThat(js).contains("'is-tapped-card'").contains("box.width > CARD_WIDTH || box.height > CARD_HEIGHT");
        String css = new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of("src/main/resources/static/css/app.css")),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(css).contains(".is-tapped-card { animation: tap-beat-card ").contains("40% { scale: .91; }");
    }

    /**
     * Le righe sotto un esercizio della scheda che aprono un foglio battono tutte: «Trend carichi» è un bottone, e
     * «Sostituisci» è un collegamento (senza script porta al foglio aperto dal server), e fuori dall'elenco non batteva -
     * Luca, 05/10: <i>«anche sostituisci deve avere lo stesso effetto di carico trend»</i>. Sulla pagina resa: ogni
     * elemento con {@code hx-get} della carta è preso da un pezzo dell'elenco.
     */
    @Test
    @DisplayName("ogni riga della carta che apre un foglio batte, bottone o collegamento")
    void everySheetDoorOfTheCardBeats() throws IOException {
        String js = js();
        int from = js.indexOf("var TAPPABLE");
        java.util.List<String> pieces = java.util.Arrays.stream(js.substring(from, js.indexOf(';', from))
                .replaceAll("var TAPPABLE\\s*=|'|\\+|\\s+", " ").split(","))
                .map(String::strip).toList();
        app.myono.dto.PlanExerciseView bench = new app.myono.dto.PlanExerciseView(java.util.UUID.randomUUID(),
                "Panca piana con bilanciere", null, java.util.List.of(GymPages.serie(1, "8", "60", 90)),
                "Barbell_Bench_Press_-_Medium_Grip");
        // Dal 04/12 (DA-FARE §120) la carta della bozza: «Sostituisci» è il catalogo della carta, che non è un hx-get.
        String card = TemplatePages.element(GymPages.planPage(new GymPages.Server().open(GymPages.scheda("Spinta", bench),
                null)), "class=\"plan-create-exercise-card\"");
        java.util.regex.Matcher door = java.util.regex.Pattern.compile("<(a|button)\\s[^>]*hx-get[^>]*>").matcher(card);
        int doors = 0;
        while (door.find()) {
            doors++;
            String tag = door.group(1);
            java.util.regex.Matcher cls = java.util.regex.Pattern.compile("class=\"([^\"]*)\"").matcher(door.group());
            java.util.List<String> classes = cls.find() ? java.util.List.of(cls.group(1).split("\\s+")) : java.util.List.of();
            boolean taken = pieces.contains(tag) || classes.stream().anyMatch(c -> pieces.contains(tag + "." + c)
                    || pieces.contains("." + c));
            assertThat(taken).as("batte: " + door.group()).isTrue();
        }
        assertThat(doors).as("il trend").isEqualTo(1);
    }

    /**
     * 10/12, Davide, sulle pastiglie del box dell'alimentazione che aprivano lo storico senza muoversi: <i>«tutti gli
     * elementi interagibili in app devono averlo sempre, nuova regola obbligatoria»</i>. Un elemento che si tocca senza essere
     * un bottone o un collegamento batte con {@code data-tappable}, o con un attributo già in {@code TAPPABLE}; e ogni
     * elemento dei template che apre lo storico porta quell'attributo.
     */
    @Test
    @DisplayName("un elemento che si tocca senza essere un bottone batte: data-tappable e data-opens-history")
    void everyTouchableElementBeats() throws IOException {
        String js = js();
        int from = js.indexOf("var TAPPABLE");
        String tappable = js.substring(from, js.indexOf(";", from));
        assertThat(tappable).contains("[data-tappable]").contains("[data-opens-history]");
        String card = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Path.of("src/main/resources/templates/fragments/nutrition-card.html")),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(card).as("la testata delle calorie e ogni pastiglia dei macro").containsPattern(
                "class=\"nutrition-head\"[^>]*data-opens-history");
        int rings = card.indexOf("class=\"macro-ring\"");
        assertThat(card.substring(rings, card.indexOf(">", rings))).contains("data-opens-history");
    }
}
