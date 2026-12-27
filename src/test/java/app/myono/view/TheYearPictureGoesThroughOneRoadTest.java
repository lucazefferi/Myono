package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The picture of «Il tuo 2026» leaves the phone through story.js and nothing else (27/12). Sharing from the app took three
 * rounds to work on both phones, and a second copy of that road would lose the next fix. The road itself is run in
 * {@code mobile/tests/run-native.test.mjs}; here, the facts of the two sources.
 */
class TheYearPictureGoesThroughOneRoadTest {

    private static final Path RECAP = Path.of("src/main/resources/static/js/year-recap.js");
    private static final Path STORY = Path.of("src/main/resources/static/js/story.js");

    @Test
    @DisplayName("l'immagine dell'anno esce da story.js, mai da una strada sua")
    void theRoadIsTheOneOfTheStory() throws IOException {
        String recap = ScriptSource.code(RECAP);
        assertThat(recap).contains("window.myonoImmagine").contains("way.share(share, picture)")
                .contains("way.save(share, picture)")
                .doesNotContain("shareImage").doesNotContain("navigator.share").doesNotContain("Capacitor")
                .doesNotContain("createObjectURL");
    }

    @Test
    @DisplayName("story.js dà la sua strada anche a una pagina senza cartolina: prima della guardia su #story-slot")
    void theRoadIsOpenWithoutTheSheet() throws IOException {
        String story = ScriptSource.code(STORY);
        int road = story.indexOf("window.myonoImmagine = {");
        int guard = story.indexOf("if (!slot || window.myonoStoria)");
        assertThat(guard).isPositive();
        assertThat(road).isPositive().isLessThan(guard);
    }

    @Test
    @DisplayName("senza il marchio l'immagine non si disegna")
    void withoutTheLogoThereIsNoPicture() throws IOException {
        String recap = ScriptSource.code(RECAP);
        assertThat(ScriptSource.function(recap, "logoReady")).contains("/img/myono-story.png")
                .contains("addEventListener(\"error\", reject)");
        String make = ScriptSource.function(recap, "makePicture");
        assertThat(make).as("si disegna dopo il marchio e i caratteri").contains("Promise.all([logoReady(), lettersReady()])");
        assertThat(make.indexOf("draw(")).isGreaterThan(make.indexOf("logoReady()"));
        assertThat(ScriptSource.function(recap, "draw")).contains("c.drawImage(logo");
        assertThat(Path.of("src/main/resources/static/img/myono-story.png")).exists();
    }

    @Test
    @DisplayName("è un JPEG 1080 per 1920, con il fondo pieno dipinto prima di tutto il resto")
    void theGroundIsPaintedFirst() throws IOException {
        String recap = ScriptSource.code(RECAP);
        assertThat(recap).contains("var W = 1080;").contains("var H = 1920;");
        assertThat(ScriptSource.function(recap, "makePicture")).contains("toBlob(").contains("\"image/jpeg\", 0.92");
        String draw = ScriptSource.function(recap, "draw");
        int ground = draw.indexOf("c.fillRect(0, 0, W, H)");
        assertThat(ground).isPositive().isLessThan(draw.indexOf("drawImage(")).isLessThan(draw.indexOf("write("))
                .isLessThan(draw.indexOf("drawTile("));
        assertThat(ScriptSource.function(recap, "palette")).contains("ground: token(\"--bg\")");
    }

    @Test
    @DisplayName("nell'immagine ci sono solo le cifre della storia che chiude, al più quattro")
    void onlyTheFiguresOfTheClosingStory() throws IOException {
        String recap = ScriptSource.code(RECAP);
        assertThat(recap).contains("var MOST_FIGURES = 4;");
        assertThat(ScriptSource.function(recap, "figures")).contains("\"[data-yr-figure]\"").contains("MOST_FIGURES");
        assertThat(ScriptSource.function(recap, "draw")).contains("figures()").doesNotContain("querySelector");
    }
}
