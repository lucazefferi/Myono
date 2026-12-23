package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.MuscleMap;

/**
 * <b>La mappa dei muscoli è il disegno di Luca</b> (13/12): sulla carta la figura piatta, a tinta piena fra le linee bianche,
 * dal verde salvia al rosso (Luca: <i>«c'è poca differenza tra meno e più allenati»</i>, poi <i>«il verde risalta troppo»</i>);
 * toccandola, la vista grande con il disegno striato, fronte e retro in un carosello, e il muscolo toccato detto sotto.
 */
class TheMuscleMapIsLucasDrawingTest {

    private static final Path IMAGES = Path.of("src/main/resources/static");

    private static MuscleMap map() {
        return new MuscleMap(false, 7192, List.of(
                new MuscleMap.Group(Muscle.SHOULDERS, 1500, 21, MuscleMap.colour(21, 21)),
                new MuscleMap.Group(Muscle.TRICEPS, 738, 10, MuscleMap.colour(10, 21)),
                new MuscleMap.Group(Muscle.FOREARMS, 300, 4, MuscleMap.colour(4, 21))));
    }

    private static Map<String, Object> model() {
        Map<String, Object> model = new HashMap<>();
        model.put("muscleMap", map());
        model.put("workout", null);
        return model;
    }

    @Test
    @DisplayName("la scala va dal salvia al rosso senza mai passare dal grigio")
    void theScaleNeverGoesGrey() {
        assertThat(MuscleMap.colour(0, 10)).isEqualTo("#96b88c");
        assertThat(MuscleMap.colour(10, 10)).isEqualTo("#e81c24");
        for (int i = 0; i <= 100; i++) {
            int[] rgb = rgb(MuscleMap.colour(i, 100));
            int max = Math.max(rgb[0], Math.max(rgb[1], rgb[2]));
            int min = Math.min(rgb[0], Math.min(rgb[1], rgb[2]));
            assertThat((max - min) / (double) max).as("la saturazione a %d%%", i).isGreaterThan(0.2);
        }
    }

    @Test
    @DisplayName("la barra «meno - più» ha gli stessi colori dei muscoli")
    void theBarIsTheScale() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        Matcher bar = Pattern.compile("\\.muscle-map-bar \\{[^}]*linear-gradient\\(90deg, ([^)]*)\\)").matcher(css);
        assertThat(bar.find()).isTrue();
        List<String> stops = new ArrayList<>();
        for (String stop : bar.group(1).split(",")) {
            stops.add(stop.trim().split(" ")[0]);
        }
        List<String> scale = new ArrayList<>();
        for (int i = 0; i <= 10; i++) {
            scale.add(MuscleMap.colour(i, 10));
        }
        assertThat(stops).isEqualTo(scale);
    }

    @Test
    @DisplayName("tricipiti e avambracci sono due gruppi, e trapezi e polpacci si vedono davanti e dietro")
    void theGroupsAreLucas() {
        for (boolean female : new boolean[] {false, true}) {
            MuscleMap map = new MuscleMap(female, 1, everyGroup());
            for (String view : List.of("front", "back")) {
                List<Muscle> drawn = map.shapes(view, false).stream().map(s -> s.muscle()).toList();
                assertThat(drawn).as("%s %s", female ? "donna" : "uomo", view).contains(Muscle.TRAPS, Muscle.CALVES);
            }
            for (boolean striped : new boolean[] {false, true}) {
                double[] calves = edges(map, Muscle.CALVES, striped);
                double[] band = edges(map, Muscle.TIBIALIS, striped);
                assertThat(calves).as("i polpacci di fronte arrivano al bordo esterno delle gambe (Luca, 23/12)")
                        .containsExactly(band, org.assertj.core.data.Offset.offset(1.0));
            }
            List<String> back = map.shapes("back", false).stream()
                    .filter(s -> s.muscle() == Muscle.TRICEPS || s.muscle() == Muscle.FOREARMS).map(s -> s.path()).toList();
            assertThat(back).hasSize(2).doesNotHaveDuplicates();
        }
    }

    @Test
    @DisplayName("ogni disegno ha la misura della sua immagine, piatta e striata")
    void theDrawingsAreTheirImages() throws IOException {
        for (boolean female : new boolean[] {false, true}) {
            MuscleMap map = new MuscleMap(female, 1, everyGroup());
            for (String view : List.of("front", "back")) {
                for (boolean striped : new boolean[] {false, true}) {
                    BufferedImage image = ImageIO.read(IMAGES.resolve(map.image(view, striped).substring(1)).toFile());
                    assertThat(image.getWidth()).isEqualTo(map.width(view, striped));
                    assertThat(image.getHeight()).isEqualTo(map.height(view, striped));
                }
                BufferedImage fibres = ImageIO.read(IMAGES.resolve(map.fibres(view).substring(1)).toFile());
                assertThat(fibres.getWidth()).isEqualTo(map.width(view, true));
            }
        }
    }

    @Test
    @DisplayName("le figure piatte non hanno il nome delle sagome bianche di prima, che il telefono tiene in cache un anno")
    void theFlatFiguresHaveNewNames() {
        // 13/12, v1.31.2: «La silhouette del piatto è diversa» - the phone kept the old white body under the new muscles.
        List<String> before = List.of("/img/corpo/maschio-fronte.png", "/img/corpo/maschio-retro.png",
                "/img/corpo/femmina-fronte.png", "/img/corpo/femmina-retro.png");
        for (boolean female : new boolean[] {false, true}) {
            MuscleMap map = new MuscleMap(female, 1, everyGroup());
            for (String view : List.of("front", "back")) {
                assertThat(before).doesNotContain(map.image(view, false));
            }
        }
        for (String old : before) {
            assertThat(IMAGES.resolve(old.substring(1))).as("il nome vecchio non torna").doesNotExist();
        }
    }

    @Test
    @DisplayName("la carta apre la vista grande: striata, in un carosello, e il muscolo più allenato bordato e detto")
    void theCardOpensTheLargeView() {
        String card = TemplatePages.view("fragments/muscle-map :: card(map=${muscleMap})", model());
        assertThat(card).contains("data-sheet-open=\"muscoli\"").contains("href=\"?mappa#muscoli\"")
                .contains("maschio-fronte-piatta.png").contains("id=\"muscoli\"");
        String sheet = TemplatePages.element(card, "id=\"muscoli\"");
        assertThat(sheet).contains("data-carousel").contains("maschio-retro-striato.png").contains("maschio-fronte-fibre.png")
                .contains("/js/carousel.js").contains("/js/muscle-map.js");
        assertThat(sheet).containsPattern("<path data-tappable [^>]*data-muscle=\"TRICEPS\"[^>]*data-percent=\"10%\"");
        assertThat(sheet).containsPattern("class=\"muscle-sheet-mark is-on\"[^>]*data-mark=\"SHOULDERS\"")
                .doesNotContainPattern("class=\"muscle-sheet-mark is-on\"[^>]*data-mark=\"TRICEPS\"");
        assertThat(sheet).doesNotContain(" open=");
    }

    @Test
    @DisplayName("?mappa manda la vista grande aperta, e solo se la mappa c'è")
    void mappaOpensIt() {
        ExtendedModelMap model = new ExtendedModelMap();
        app.myono.controller.WorkoutSessionControllerAccess.openMuscleMap(model, "");
        assertThat(model.getAttribute("openSheet")).isNull();
        model.addAttribute("muscleMap", map());
        app.myono.controller.WorkoutSessionControllerAccess.openMuscleMap(model, null);
        assertThat(model.getAttribute("openSheet")).isNull();
        app.myono.controller.WorkoutSessionControllerAccess.openMuscleMap(model, "");
        assertThat(model.getAttribute("openSheet")).isEqualTo("muscoli");

        Map<String, Object> open = model();
        open.put("openSheet", "muscoli");
        String sheet = TemplatePages.element(TemplatePages.view("fragments/muscle-map :: card(map=${muscleMap})", open),
                "id=\"muscoli\"");
        assertThat(sheet).contains(" open=\"open\"").contains("data-sheet-autoopen-drop=\"mappa\"");
    }

    /** The leftmost and the rightmost point of a group, from the front. */
    private static double[] edges(MuscleMap map, Muscle muscle, boolean striped) {
        String path = map.shapes("front", striped).stream().filter(s -> s.muscle() == muscle).findFirst().orElseThrow().path();
        java.util.DoubleSummaryStatistics x = Pattern.compile("[ML]\\s*([\\d.]+)").matcher(path).results()
                .mapToDouble(point -> Double.parseDouble(point.group(1))).summaryStatistics();
        return new double[] {x.getMin(), x.getMax()};
    }

    private static List<MuscleMap.Group> everyGroup() {
        List<MuscleMap.Group> all = new ArrayList<>();
        for (Muscle muscle : Muscle.values()) {
            all.add(new MuscleMap.Group(muscle, 1, 1, "#000000"));
        }
        return all;
    }

    private static int[] rgb(String hex) {
        int v = Integer.parseInt(hex.substring(1), 16);
        return new int[] {v >> 16 & 255, v >> 8 & 255, v & 255};
    }
}
