package app.hybrx.view;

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
        return source.substring(start).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("l'icona si stringe del 20%, la scritta e il riquadro del 10%, con la proprieta' scale e non transform")
    void theBeatIsTwentyForIconsAndTenForTheRest() throws IOException {
        String css = css();
        int at = css.indexOf("@keyframes tap-beat {");
        assertThat(at).as("il battito dell'icona c'e'").isPositive();
        assertThat(css.substring(at, css.indexOf("\n}", at)))
                .containsPattern("0%,\\s*100%\\s*\\{\\s*scale:\\s*1;").containsPattern("40%\\s*\\{\\s*scale:\\s*\\.8;")
                .as("la proprieta' `scale`, indipendente: `transform` raddrizzerebbe il chevron delle pieghe")
                .doesNotContain("transform").doesNotContain("rotate");
        int soft = css.indexOf("@keyframes tap-beat-soft {");
        assertThat(soft).as("il battito piu' lieve c'e'").isPositive();
        assertThat(css.substring(soft, css.indexOf("\n}", soft))).containsPattern("40%\\s*\\{\\s*scale:\\s*\\.9;")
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
        assertThat(js).as("le voci del menu laterale non battono, e nemmeno il pannello che le contiene")
                .contains("var NEVER_MOVES = '.menu-panel';").contains("el.closest(NEVER_MOVES)");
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
        app.hybrx.dto.PlanExerciseView bench = new app.hybrx.dto.PlanExerciseView(java.util.UUID.randomUUID(),
                "Panca piana con bilanciere", null, java.util.List.of(GymPages.serie(1, "8", "60", 90)),
                "Barbell_Bench_Press_-_Medium_Grip");
        String card = TemplatePages.element(GymPages.planPage(new GymPages.Server().open(GymPages.scheda("Spinta", bench),
                null)), "plan-read-item");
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
        assertThat(doors).as("il trend e «Sostituisci»").isEqualTo(2);
    }
}
