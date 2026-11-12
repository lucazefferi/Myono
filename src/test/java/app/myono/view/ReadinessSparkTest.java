package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The ring draws itself, and a spark goes round it when it lands.
 *
 * <p>Asked for by Davide with a screenshot of the ring and six red strokes drawn over it: "fai una
 * specie di esplosione di stelline quando arriva alla fine, ovviamente coerente con lo stile, nulla
 * di troppo bambinesco". Then, on the first version: "scintilla deve essere a 360 gradi non solo
 * sopra", and "ovviamente la scintilla non solo quando arriva a 100".
 *
 * <p>Two of those three are the ones a later change could quietly undo.
 *
 * <p><b>All the way round.</b> The first version sat on the head of the arc, which is the one point
 * of the ring that moves from one day to the next — so the spark appeared somewhere different every
 * morning, and on a low score it landed across the number instead of on the rim. Round the whole
 * ring is the ring lighting up, which is what has just finished being drawn.
 *
 * <p><b>At every score.</b> It fires when the arc stops drawing, whatever it reached: there is no
 * condition on the value anywhere, and there must never be one. A celebration reserved for 100 is a
 * celebration almost nobody ever sees.
 */
class ReadinessSparkTest {

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("the spark surrounds the ring, at any score, and only after the arc has drawn")
    void theSparkGoesRoundAndFiresAtEveryScore() throws IOException {
        String hero = Files.readString(HERO, StandardCharsets.UTF_8);
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        // Dodici raggi tutt'intorno e sei punte: a 360 gradi, non su un lato.
        assertThat(hero.split("class=\"gauge-ray\"", -1).length - 1).isEqualTo(12);
        // "gauge-star " con lo spazio: senza, il gruppo .gauge-stars che le contiene fa sette.
        assertThat(hero.split("class=\"gauge-star ", -1).length - 1).isEqualTo(6);
        for (int degrees = 0; degrees < 360; degrees += 30) {
            assertThat(hero)
                    .as("a ray at " + degrees + " degrees")
                    .contains("<g transform=\"rotate(" + degrees + " 70 70)\">");
        }

        // Il gruppo non e' dentro a nessuna condizione sul punteggio: quella che lo racchiude e' la
        // stessa che disegna l'anello, cioe' "esiste una lettura".
        int spark = hero.indexOf("<g class=\"gauge-spark\">");
        assertThat(spark).isGreaterThan(0);
        assertThat(hero.substring(hero.indexOf("<div class=\"readiness\""), spark))
                .as("nothing between the ring's own condition and the spark tests the number")
                .doesNotContain("readiness() ==")
                .doesNotContain("readiness() >=")
                .doesNotContain("100");

        // Prima l'arco si disegna, poi scocca: senza il disegno non esisterebbe nessun momento in
        // cui "arriva alla fine", perche' il valore lo scrive il server nell'attributo.
        assertThat(css).contains("  .gauge-hero.is-visible .gauge-arc { animation: gauge-draw 2.5s");
        assertThat(css)
                .as("the arc animates up to the value the server wrote, which only a from-only "
                        + "keyframe can do - the stylesheet does not know the score")
                .contains("@keyframes gauge-draw { from { stroke-dashoffset: 389.6; } }");
        assertThat(css).contains(".gauge-hero.is-visible .gauge-ray { animation: gauge-ray .9s");
        // La scintilla scocca quando l'arco si ferma, non a meta' disegno: se il ritardo non
        // seguisse la durata, allungare l'anello la lascerebbe indietro - e il battito partirebbe
        // sopra un anello ancora in movimento.
        assertThat(css).contains("cubic-bezier(.12, .7, .25, 1) 2.45s;");

        // ---------- il colpo dell'anello, e le scintille che gli stanno fuori ----------
        //
        // "Quando finisce di caricare cerchio, contestualmente all'apparizione delle scintille,
        // cerchio deve fare come una sorta di battito." Stesso istante dei raggi - 2,45 - perche' e'
        // l'anello che li spinge fuori: se partisse dopo sarebbero due animazioni sulla stessa
        // figura invece di una sola cosa che scoppia.
        assertThat(css).contains(
                ".gauge-hero.is-visible .gauge-ring { animation: gauge-beat .6s cubic-bezier(.2, .8, .3, 1) 2.45s; }");
        assertThat(css)
                .as("il raggio torna a quello di prima: e' un colpo, non una taglia nuova")
                .contains("@keyframes gauge-beat {")
                .contains("30% { transform: scale(1.06); }");
        assertThat(css)
                .as("e tutto il gruppo delle scintille si allontana dal centro, che e' cio' che le "
                        + "tiene fuori dall'anello mentre si gonfia")
                .contains(".gauge-hero.is-visible .gauge-spark { animation: gauge-burst")
                .contains("100% { transform: scale(1.16); }");
        assertThat(hero)
                .as("e partono da 142, non da 139: al colmo del colpo il bordo esterno arriva a 140,8")
                .contains("class=\"gauge-ray\" x=\"142\"")
                .doesNotContain("class=\"gauge-ray\" x=\"139\"");

        // Spento a riposo e fermo per chi ha chiesto meno movimento.
        assertThat(css).contains(".gauge-ray, .gauge-star { fill: var(--accent); opacity: 0; }");
        int movimento = css.indexOf("@media (prefers-reduced-motion: no-preference) {\n"
                + "  .gauge-hero.is-visible .gauge-spark { animation: gauge-burst");
        assertThat(movimento).as("the spark only runs where movement is welcome").isGreaterThan(0);
    }
}
