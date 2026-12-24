package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.RecoveryFigure;
import app.myono.model.BodyArea;
import app.myono.model.BodyPlace;
import app.myono.service.MuscleRecovery;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The recovery silhouette in 3D (23/12, Luca: «il 2d è di default e voglio sopra un comando 3d per vedere questa e appare 2d
 * per tornare alla versione piatta»). The flat one is what the page draws; the body in 3D is a file asked for at the command,
 * and what it colours is decided by the server, as for the flat one.
 */
@DisplayName("La sagoma del recupero in 3D")
class TheRecoveryIn3dTest {

    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final Map<String, Object> VETRO = Map.of("style", "galassia");

    private static RecoveryFigure figure(boolean female) {
        return new RecoveryFigure(female, List.of(
                new RecoveryFigure.Load(Muscle.QUADRICEPS, .9, Instant.parse("2026-09-28T05:00:00Z"), false),
                new RecoveryFigure.Load(Muscle.GLUTES, .7, null, true)), List.of(
                new RecoveryFigure.Sore(BodyPlace.CALF, BodyArea.Side.RIGHT, 4, false),
                new RecoveryFigure.Sore(BodyPlace.LOWER_BACK, BodyArea.Side.NONE, 0, true)));
    }

    private static String card(boolean female) throws Exception {
        HomePages pages = new HomePages();
        MuscleRecovery recovery = mock(MuscleRecovery.class);
        pages.controller.setRecovery(recovery);
        when(recovery.of(eq(BodyPages.ATHLETE), anyBoolean(), any(), any(), any(), any())).thenReturn(figure(female));
        return TemplatePages.element(pages.render(VETRO), "class=\"recovery\"");
    }

    /** The header of a body file: the JSON after the four letters and its length. */
    private static JsonNode head(String name) throws Exception {
        byte[] file = Files.readAllBytes(RESOURCES.resolve("static/img/corpo/" + name));
        ByteBuffer read = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        assertThat(new String(file, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("MY3D");
        return new ObjectMapper().readTree(new String(file, 8, read.getInt(4), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("la sagoma piatta è quella che la pagina disegna, e sopra c'è il comando che dice 3D e poi 2D")
    void theFlatOneIsTheDefault() throws Exception {
        String card = card(false);

        assertThat(card).as("niente dice 3D finché non lo chiede l'atleta").startsWith("<div class=\"recovery\">")
                .doesNotContain("data-view");
        String command = TemplatePages.element(card, "data-recovery-3d");
        assertThat(command).startsWith("<button type=\"button\"").contains("aria-pressed=\"false\"")
                .contains("aria-label=\"Corpo in 3D\"").contains(">3D</span>").contains("is-flat\">2D</span>");
        assertThat(card.indexOf("recovery-figures")).as("la sagoma piatta resta").isPositive();
    }

    /** Luca, 23/12: «Bottoni muscoli e 2d/3d sono troppo grande e grezzi», and «Muscoli non parla solo di muscoli». */
    @Test
    @DisplayName("i due comandi sono pastiglie piccole sulla stessa riga, e l'elenco si apre da «Dettagli»")
    void theTwoCommandsAreSmallChips() throws Exception {
        String list = TemplatePages.element(card(false), "class=\"recovery-button\"");
        assertThat(list).contains(">Dettagli</span>").contains("is-close\">Chiudi</span>").as("la parola sola, senza icona")
                .doesNotContain("<svg");

        String css = Files.readString(RESOURCES.resolve("static/css/app.css"), StandardCharsets.UTF_8);
        String listChip = rule(css, "\n.recovery-button {");
        String turnChip = rule(css, "\n.recovery button.recovery-turn {");
        for (String chip : List.of(listChip, turnChip)) {
            assertThat(chip).contains("top: 16px;").contains("line-height: 26px;").contains("font-size: 13px;")
                    .contains("border: 1px solid var(--glass-rim);").doesNotContain("gradient");
        }
        assertThat(listChip).as("a sinistra del 3D, che è largo 36 con 8 di passo").contains("right: 60px;");
        assertThat(turnChip).contains("right: 16px;").contains("width: 36px;");
    }

    private static String rule(String css, String opening) {
        int start = css.indexOf(opening);
        assertThat(start).as(opening).isPositive();
        return css.substring(start, css.indexOf("\n}", start));
    }

    @Test
    @DisplayName("il corpo in 3D riceve dal server il carico, i DOMS, le zone a righe e i pallini")
    void theServerSaysWhatIsColoured() throws Exception {
        String stage = TemplatePages.element(card(false), "class=\"recovery-3d\"");

        assertThat(stage).contains("data-body=\"/img/corpo/corpo-3d-maschio-1.1.0.bin\"").contains("data-recovery-open")
                .contains("data-tappable");
        assertThat(stage).as("the same scale as the flat silhouette: how much of the accent is in the colour")
                .contains("data-muscle=\"QUADRICEPS\" data-accent=\"100\" data-doms=\"false\"")
                .contains("data-muscle=\"GLUTES\" data-accent=\"80\" data-doms=\"true\"");
        assertThat(stage).contains("data-hatch=\"CALVES\" data-side=\"RIGHT\"").contains("data-hatch=\"LOWER_BACK\" data-side=\"NONE\"");
        assertThat(stage).contains("data-spot=\"CALF\" data-side=\"RIGHT\" data-injury=\"false\"")
                .contains("data-spot=\"LOWER_BACK\" data-side=\"NONE\" data-injury=\"true\"");
        assertThat(card(true)).contains("data-body=\"/img/corpo/corpo-3d-femmina-1.1.0.bin\"");
    }

    @Test
    @DisplayName("i due corpi hanno ogni muscolo sui due lati e ogni posto sulle facce della sagoma piatta")
    void theBodiesKnowEveryMuscleAndPlace() throws Exception {
        for (String name : List.of("corpo-3d-maschio-1.1.0.bin", "corpo-3d-femmina-1.1.0.bin")) {
            JsonNode head = head(name);
            for (Muscle muscle : Muscle.values()) {
                JsonNode cells = head.path("muscles").path(muscle.name());
                assertThat(cells.path("right").size()).as(name + ", " + muscle + " a destra").isPositive();
                assertThat(cells.path("left").size()).as(name + ", " + muscle + " a sinistra").isPositive();
            }
            for (BodyPlace place : BodyPlace.values()) {
                if (place == BodyPlace.NOWHERE) {
                    continue;
                }
                RecoveryFigure flat = new RecoveryFigure(false, List.of(),
                        List.of(new RecoveryFigure.Sore(place, BodyArea.Side.RIGHT, 3, false)));
                JsonNode points = head.path("places").path(place.name()).path("right");
                assertThat(faces(points, 1)).as(name + ", " + place + " davanti").isEqualTo(!flat.spots("front").isEmpty());
                assertThat(faces(points, -1)).as(name + ", " + place + " dietro").isEqualTo(!flat.spots("back").isEmpty());
                assertThat(head.path("places").path(place.name()).path("left").size()).isEqualTo(points.size());
            }
            assertThat(Files.size(RESOURCES.resolve("static/img/corpo/" + name))).as("un file da telefono").isLessThan(700_000L);
        }
    }

    private static boolean faces(JsonNode points, int face) {
        for (JsonNode point : points) {
            if (point.get(3).asInt() == face) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("il credito del modello è nel file e nel piede, nelle due lingue")
    void theModelIsCredited() throws Exception {
        assertThat(head("corpo-3d-maschio-1.1.0.bin").path("attribution").asString()).contains("Robin Neubauer")
                .contains("CC BY 4.0").contains("BodyParts3D");
        for (String bundle : List.of("messages_it.properties", "messages.properties")) {
            Properties words = new Properties();
            try (var in = Files.newBufferedReader(RESOURCES.resolve(bundle), StandardCharsets.UTF_8)) {
                words.load(in);
            }
            assertThat(words.getProperty("footer.bodyModel")).as(bundle).contains("human-muscle-rig").contains("Robin Neubauer")
                    .contains("CC BY 4.0").contains("https://creativecommons.org/licenses/by/4.0/").contains("BodyParts3D");
        }
        assertThat(Files.readString(RESOURCES.resolve("templates/layout.html"), StandardCharsets.UTF_8))
                .contains("#{footer.bodyModel}").contains("@{/js/recovery-3d.js}");
    }

    @Test
    @DisplayName("lo script disegna e basta: nessun muscolo scritto dentro, nessuna libreria, e senza WebGL resta la sagoma piatta")
    void theScriptOnlyDraws() throws Exception {
        String script = ScriptSource.code(RESOURCES.resolve("static/js/recovery-3d.js"));

        assertThat(Arrays.stream(Muscle.values()).map(Enum::name).filter(script::contains)).as("l'anatomia sta nel file del corpo")
                .isEmpty();
        assertThat(script).doesNotContain("import ").doesNotContain("innerHTML").doesNotContain(".style.");
        String fall = ScriptSource.function(script, "fall");
        assertThat(fall).as("dove il 3D non si disegna il comando se ne va").contains("removeAttribute('data-view')")
                .contains("command.hidden = true");
        assertThat(script).contains("getContext('webgl2'").contains(".catch(function () {");
    }

    /**
     * Luca's recording of v1.33.7 on the iPhone (23/12): the body turned for the time of the press beat and let go. «Una volta
     * che l'utente inizia a trascinare la silhouette deve poterla trascinare fin tanto che non stacca il dito», «nel momento
     * che stacco il dito si ferma», and of the beat «quell'animazione va tolta».
     */
    @Test
    @DisplayName("il corpo segue il dito finché non si stacca e si ferma con lui, senza il battito del tocco")
    void theBodyFollowsTheFingerUntilItLifts() throws Exception {
        String script = Files.readString(RESOURCES.resolve("static/js/recovery-3d.js"), StandardCharsets.UTF_8);
        assertThat(script).as("the finger is followed with touch events, and the page is held still under a turn")
                .contains("canvas.addEventListener('touchmove'").contains("{ passive: false }")
                .contains("if (event.cancelable) event.preventDefault();")
                .contains("if (event.pointerType === 'touch') return;");
        assertThat(script).as("no push kept after the lift").doesNotContain("speed");

        String css = Files.readString(RESOURCES.resolve("static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(css).contains("\n.recovery-3d canvas { touch-action: pan-y; }");
        assertThat(Files.readString(RESOURCES.resolve("static/js/app.js"), StandardCharsets.UTF_8))
                .as("the tap still ticks, the body does not shrink").containsPattern("var NEVER_MOVES = '[^']*\\.recovery-3d'");
    }

    /**
     * The two signs and their radar are the flat silhouette's (23/12, Luca: «i pallini degli infortuni rossi su certe palette
     * spariscono», «stile radar e o pulsazione sui punti dei dolori e degli infortuni»): an injury keeps its white edge, and the
     * radar has one length for the two drawings.
     */
    @Test
    @DisplayName("i pallini del 3D sono quelli della sagoma piatta: l'infortunio col bordo bianco, e lo stesso radar")
    void theSpotsAreTheFlatOnes() throws Exception {
        String script = Files.readString(RESOURCES.resolve("static/js/recovery-3d.js"), StandardCharsets.UTF_8);
        String css = Files.readString(RESOURCES.resolve("static/css/app.css"), StandardCharsets.UTF_8);

        assertThat(script).as("an injury is red with a white edge, a pain white with a red rim")
                .contains("vec3 c = v_injury > .5 ? (d > .72 ? vec3(1.) : u_danger) : (d > .625 ? u_danger : vec3(1.));");
        java.util.regex.Matcher sweep = java.util.regex.Pattern.compile("var SWEEP = (\\d+);").matcher(script);
        assertThat(sweep.find()).isTrue();
        assertThat(css).as("one length for the flat radar and for the one in 3D")
                .contains("animation: recovery-radar " + Integer.parseInt(sweep.group(1)) / 1000.0 + "s ");
        assertThat(script).as("no radar where motion is reduced, and none while the flat one is shown or the body is off the screen")
                .contains("if (still || !marked.length || scene.sweeping) return;")
                .contains("if (scene.stopped || !scene.seen || !card || card.getAttribute('data-view') !== '3d') return;")
                .contains("gl.uniform1f(gl.getUniformLocation(marks, 'u_sweep'), scene.sweep);");
    }

    @Test
    @DisplayName("il 3D prende il posto della sagoma piatta solo quando è acceso, e non sposta la carta")
    void theStageTakesTheFlatOnesPlace() throws Exception {
        String css = Files.readString(RESOURCES.resolve("static/css/app.css"), StandardCharsets.UTF_8);

        assertThat(css).contains(".recovery-3d { display: none; height: 300px; touch-action: pan-y;")
                .contains(".recovery[data-view=\"3d\"] .recovery-3d { display: block; }")
                .contains(".recovery[data-view=\"3d\"] .recovery-figures,\n.recovery[data-view=\"3d\"] .recovery-pager { display: none; }");
    }
}
