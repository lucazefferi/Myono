package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The ring draws itself and, when it stops, beats once; the spark that went round it is gone.
 *
 * <p>Until 12/11 this was {@code ReadinessSparkTest}: Davide had asked for «una specie di esplosione di stelline quando
 * arriva alla fine», twelve rays and six stars all the way round, at every score. Luca, 12/11, approving the Galassia mocks:
 * <i>«mantieni l'animazione del cerchio che cresce come ora, col battito finale, togli le scintille da tutte le versioni»</i>.
 * So the two halves the old test guarded stay - the arc animates up to the value the server wrote, and the beat starts when
 * it stops - and the spark is guarded the other way: not in the fragment, not in the sheet.
 */
class ReadinessRingDrawsAndBeatsTest {

    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    @Test
    @DisplayName("the arc draws up to the server's value, and the ring beats when it stops")
    void theRingDrawsAndBeats() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);

        assertThat(css).contains("  .gauge-hero.is-visible .gauge-arc { animation: gauge-draw 2.5s");
        assertThat(css)
                .as("the arc animates up to the value the server wrote, which only a from-only "
                        + "keyframe can do - the stylesheet does not know the score")
                .contains("@keyframes gauge-draw { from { stroke-dashoffset: 389.6; } }");
        // Il colpo quando l'arco si ferma: a 2,45, un soffio prima dei 2,5 del disegno. Se il ritardo non seguisse la durata,
        // allungare il disegno lascerebbe il battito sopra un anello ancora in movimento.
        assertThat(css).contains(
                ".gauge-hero.is-visible .gauge-ring { animation: gauge-beat .6s cubic-bezier(.2, .8, .3, 1) 2.45s; }");
        assertThat(css)
                .as("il raggio torna a quello di prima: e' un colpo, non una taglia nuova")
                .contains("@keyframes gauge-beat {")
                .contains("30% { transform: scale(1.06); }");
        int movimento = css.indexOf("@media (prefers-reduced-motion: no-preference) {\n"
                + "  .gauge-hero.is-visible .gauge-ring { animation: gauge-beat");
        assertThat(movimento).as("the beat only runs where movement is welcome").isGreaterThan(0);
    }

    @Test
    @DisplayName("no spark: not in the fragment, not in the sheet")
    void theSparkIsGone() throws IOException {
        String hero = Files.readString(HERO, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        String css = Files.readString(CSS, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(hero).doesNotContain("gauge-spark").doesNotContain("gauge-ray").doesNotContain("gauge-star");
        assertThat(css).doesNotContain(".gauge-spark").doesNotContain(".gauge-ray").doesNotContain(".gauge-star")
                .doesNotContain("@keyframes gauge-burst");
    }
}
