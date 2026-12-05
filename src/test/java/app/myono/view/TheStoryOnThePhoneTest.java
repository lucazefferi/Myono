package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La cartolina da condividere sul telefono (01/11, Luca dall'iPhone): <i>«Salva immagine, non permette di salvare
 * l'immagine nel telefono, non la fa scaricare. Inoltre, le informazioni presenti nella maschera, quando selezionate per
 * spostarsi, vengono ridimensionate e nel momento in cui rilascio la selezione, fanno uno scarto in basso di alcuni
 * pixel»</i>; e <i>«Per ora nascondi la maschera con gli aloni colorati, rendila inaccessibile a tutti ma non eliminarla dal
 * codice»</i>.
 *
 * <p>Guardato in Chromium col dito vero (CDP) a 390: le cifre portate su di 200 punti stavano a 208 sotto al dito, grandi il
 * 4% in più, e lasciate scendevano di 8; ora 200 e 200, presa e lasciata. «Salva» con il navigatore di un iPhone apre il
 * foglio di condivisione con «myono.jpg», sul computer e su Android nel browser scarica (DECISIONI 2026-11-01 (4)). Qui le forme
 * su cui poggia, perché le prove non hanno un motore JavaScript; la misura della tela dalla cascata.
 */
class TheStoryOnThePhoneTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/story.js");

    private static String script() throws IOException {
        return Files.readString(SCRIPT, StandardCharsets.UTF_8);
    }

    private static String function(String script, String name) {
        int from = script.indexOf("function " + name + "(");
        assertThat(from).as("function %s", name).isPositive();
        int next = script.indexOf("\n  function ", from + 1);
        return script.substring(from, next < 0 ? script.length() : next);
    }

    @Test
    @DisplayName("la tela di un pezzo non ha la proprietà scale, presa, sopra al cestino o al suo posto")
    void aHeldPieceKeepsItsSizeAndPlace() throws IOException {
        Cascade css = Cascade.app();
        for (String state : new String[] {"", ".is-held", ".is-over-trash", ".is-settling"}) {
            List<Cascade.El> layer = Cascade.chain("html", "body", "dialog.story-dialog", "div.story-frame.is-dragging",
                    "canvas.story-layer" + state);
            Cascade.Winner scale = css.winner(layer, "scale", new Cascade.Context(390, true, false));
            assertThat(scale).as("canvas.story-layer%s: «%s» la scala attorno al suo posto di partenza", state,
                    scale == null ? null : scale.selector()).isNull();
        }
        String script = script();
        assertThat(script).as("niente alzata del pezzo preso").doesNotContain("is-held");
        assertThat(function(script, "posa")).as("sopra al cestino si stringe nel transform, dove sta")
                .contains("is-over-trash").contains("SOPRA_IL_CESTINO");
    }

    @Test
    @DisplayName("«Salva l'immagine»: nell'app il telefono, su iPhone nel browser il foglio, altrove lo scaricamento")
    void savingReachesThePhotos() throws IOException {
        String script = script();
        assertThat(function(script, "salva")).as("nell'app prima il comando del telefono (27/11), poi la strada del browser")
                .contains("if (nativeImage())").contains("shareFromThePhone(\"save\"").contains("saveFromTheBrowser(bottone)");
        // Il bottone viaggia fino in fondo dal 05/12: con un video sotto e' lui che dice «Preparo il video…».
        assertThat(function(script, "saveFromTheBrowser")).contains("if (salvaDalFoglio())")
                .contains("shareFromTheBrowser(button)").contains("a.download = nuovoFile(blob).name");
        assertThat(function(script, "nuovoFile")).contains("\"myono.jpg\"").contains("\"myono.mp4\"");
        assertThat(function(script, "salvaDalFoglio")).contains("iPhone|iPad|iPod").contains("isNativePlatform")
                .contains("navigator.canShare");
    }

    @Test
    @DisplayName("la maschera con gli aloni non si sceglie più, e il suo disegno resta")
    void theHaloMaskIsHiddenNotDeleted() throws IOException {
        String script = script();
        assertThat(script).contains("var MASCHERE = [\"trasparente\"];").contains("var maschera = MASCHERE[0];")
                .doesNotContain("maschera = \"aloni\"");
        assertThat(script).as("il disegno resta").contains("function aloni(").contains("if (maschera === \"aloni\")");
        assertThat(function(script, "tocco")).contains("has-one-mask").contains("if (MASCHERE.length < 2)");
    }
}
