package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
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
        assertThat(recap).contains("window.myonoImmagine").contains("way.share(share, make)")
                .contains("way.save(share, make)")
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
        assertThat(ScriptSource.function(recap, "logoReady")).contains("/img/myono-story.png");
        assertThat(ScriptSource.function(recap, "loaded")).contains("addEventListener(\"error\", reject)");
        String make = ScriptSource.function(recap, "makePicture");
        assertThat(make).as("si disegna dopo il marchio e i caratteri").contains("Promise.all([logoReady(), lettersReady(), sceneOf(story)])");
        assertThat(make.indexOf("draw(")).isGreaterThan(make.indexOf("logoReady()"));
        assertThat(ScriptSource.function(recap, "draw")).as("in alto a destra").contains("c.drawImage(logo, W - MARGIN - LOGO_W, TOP");
        assertThat(ScriptSource.function(recap, "logoReady")).as("bianco, su ogni foto").contains("tint(logo, \"255, 255, 255\")");
        assertThat(Path.of("src/main/resources/static/img/myono-story.png")).exists();
    }

    @Test
    @DisplayName("è un JPEG 1080 per 1920, con il fondo pieno dipinto prima di tutto il resto")
    void theGroundIsPaintedFirst() throws IOException {
        String recap = ScriptSource.code(RECAP);
        assertThat(recap).contains("var W = 1080;").contains("var H = 1920;");
        assertThat(ScriptSource.function(recap, "makePicture")).contains("toBlob(").contains("\"image/jpeg\", 0.95");
        String draw = ScriptSource.function(recap, "draw");
        int ground = draw.indexOf("c.fillRect(0, 0, W, H)");
        assertThat(ground).isPositive().isLessThan(draw.indexOf("drawScene(")).isLessThan(draw.indexOf("drawImage("))
                .isLessThan(draw.indexOf("drawPart("));
        assertThat(ScriptSource.function(recap, "palette")).contains("ground: token(\"--bg\")");
    }

    /** 27/12, Luca: every screen is shared as it is. What is only for the screen, the hint and the commands, stays out. */
    @Test
    @DisplayName("l'immagine è la schermata: le sue parole, i suoi disegni, senza comandi e senza quello che è solo per lo schermo")
    void thePictureIsTheStory() throws IOException {
        String recap = ScriptSource.code(RECAP);
        assertThat(ScriptSource.function(recap, "makePicture")).contains("\".yr-body\"").contains("\".yr-top\"")
                .doesNotContain("yr-commands");
        assertThat(ScriptSource.function(recap, "measured")).contains("sr-only").contains("data-yr-out");
        assertThat(Files.readString(Path.of("src/main/resources/templates/recap/year.html")))
                .contains("class=\"yr-hint\" data-yr-out");
    }
}
