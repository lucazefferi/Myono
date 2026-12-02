package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Le barre di avanzamento sono onde fin dove sono cariche</b> (Luca, 01/12, con il lettore della musica in auto: «le barre
 * falle così», poi «portiamolo a 7 e 7»). Il colore di una barra sta in {@code --bar} sulla scatola che si riempie, e lo prende
 * l'onda; una scatola che rimette il suo colore in {@code background} torna una barra piena e piatta, senza che niente si
 * rompa. Chiesto alla cascata, sulle catene vere delle barre.
 */
class TheBarsAreWavesTest {

    @Test
    @DisplayName("ogni barra di avanzamento dice il suo colore in --bar, e la scatola non ha un fondo suo")
    void everyBarIsAWave() throws IOException {
        Cascade css = Cascade.app();
        List<List<Cascade.El>> fills = List.of(
                Cascade.chain("html", "body", "main.app-shell", "div.nutrition-progress", "span.nutrition-progress-track",
                        "span.macro-fill.fill-50"),
                Cascade.chain("html", "body", "main.app-shell", "div.condition-numbers", "span.macro-track.tile-bar",
                        "span.macro-fill.fill-50"),
                Cascade.chain("html", "body", "main.app-shell", "span.week-cycle-bar", "span.macro-fill.fill-50"),
                Cascade.chain("html", "body", "main.app-shell", "span.ai-left-track", "span.ai-left-fill.fill-50"),
                Cascade.chain("html", "body", "main.app-shell", "span.ai-left-track",
                        "span.ai-left-fill.ai-left-fill--spent.fill-50"));
        for (List<Cascade.El> fill : fills) {
            assertThat(css.winner(fill, "--bar", Cascade.Context.PHONE)).as("%s: il colore dell'onda", fill).isNotNull();
            assertThat(css.winner(fill, "background", Cascade.Context.PHONE).value()).as("%s: niente fondo suo", fill)
                    .isEqualTo("none");
            assertThat(css.winner(fill, "--f", Cascade.Context.PHONE).value()).as("la percentuale per la pista").isEqualTo("50");
        }
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        assertThat(sheet).as("sette gobbe su una barra piena: un periodo da 46, alto 14 dal 02/12 (lo spessore degli anelli)").contains("width='46' height='14'")
                .contains("mask: var(--wave) left center / 46px 14px repeat-x;");
    }

    /** Piena, la barra è dritta: l'onda è di una barra che si sta caricando (Luca, 01/12). */
    @Test
    @DisplayName("al 100% la barra è dritta: niente maschera a onda")
    void aFullBarIsStraight() throws IOException {
        // Una regola di uno pseudo-elemento: la cascata delle prove non li valuta, quindi si guarda la regola.
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        assertThat(sheet).contains(".macro-fill.fill-100::before,\n.ai-left-fill.fill-100::before {")
                .containsPattern("(?s)\\.ai-left-fill\\.fill-100::before \\{[^}]*mask: none;");
    }

    /**
     * L'onda si scopre, la scatola non si allarga (Luca, 02/12: «ora le gobbe sono le stesse e semplicemente è come se fosse
     * compressa e si allungasse, invece deve essere come una barra unica già curvata che si riempie gradualmente»). Un
     * {@code scaleX} su {@code .macro-fill} stira l'onda che sta dentro: l'animazione è un ritaglio sul solo {@code ::before}.
     */
    @Test
    @DisplayName("all'ingresso l'onda ferma si scopre da sinistra; nessuna barra si allarga da zero")
    void theWaveIsUncoveredNotStretched() throws IOException {
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(sheet)
                .contains(".nutrition-progress.is-visible .macro-fill::before { animation: wave-fill")
                .contains(".tile-week.is-visible .macro-fill::before { animation: wave-fill")
                .contains("@keyframes wave-fill { from { clip-path: inset(0 100% 0 0); }")
                .as("e la pista parte dalla punta: si muove con l'onda, la sua fine ferma")
                .contains(".nutrition-progress.is-visible .macro-fill::after { animation: wave-rail")
                .contains(".tile-week.is-visible .macro-fill::after { animation: wave-rail")
                .contains("@keyframes wave-rail { from { left: 0; width: calc(100% * 100 / var(--f, 100)); } }")
                .as("nessuna animazione sulla scatola dell'onda")
                .doesNotContainPattern("\\.macro-fill \\{ animation:")
                .doesNotContain("@keyframes macro-grow");
    }
}
