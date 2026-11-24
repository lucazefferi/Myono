package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;

/**
 * Le foto degli esercizi (26/10): ogni esercizio di free-exercise-db ha le sue due, partenza e arrivo, in due misure -
 * la grande del foglio e la piccola della miniatura - e nessuna foto e' di un esercizio che non c'e'.
 *
 * <p>La pagina non guarda il disco: chiede {@link CatalogExercise#hasPhotos()}, che dice la sorgente. Quindi un
 * esercizio aggiunto al catalogo senza lanciare {@code tools/exercise-photos.py} avrebbe una miniatura che non si carica,
 * e una foto rimasta di un esercizio tolto sarebbe peso nel jar per niente: tutti e due sono rossi qui, con il nome.
 */
class EveryCatalogPhotoIsThereTest {

    private static final Path PHOTOS = Path.of("src/main/resources/static/img/esercizi");
    private static final List<Path> FOLDERS = List.of(PHOTOS, PHOTOS.resolve("mini"));

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    private static Set<String> files(Path folder) throws IOException {
        try (Stream<Path> each = Files.list(folder)) {
            return each.filter(Files::isRegularFile).map(path -> path.getFileName().toString())
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }

    private static Set<String> expected() {
        Set<String> names = new TreeSet<>();
        for (CatalogExercise exercise : CATALOG.all()) {
            if (exercise.hasPhotos()) {
                names.add(exercise.id() + "-0.webp");
                if (!exercise.onePose()) {
                    names.add(exercise.id() + "-1.webp");
                }
            }
        }
        return names;
    }

    @Test
    @DisplayName("ogni esercizio della sorgente ha le sue due foto in tutte e due le misure, e nessuna foto e' di nessuno")
    void everyPhotoIsThere() throws IOException {
        Set<String> expected = expected();
        assertThat(expected).as("gli esercizi di free-exercise-db").hasSizeGreaterThan(300);
        for (Path folder : FOLDERS) {
            Set<String> there = files(folder);
            assertThat(there).as("mancano in " + folder + ": rilancia tools/exercise-photos.py")
                    .containsAll(expected);
            assertThat(there).as("di nessun esercizio, in " + folder).isSubsetOf(expected);
        }
    }

    @Test
    @DisplayName("i nostri esercizi senza illustrazione non hanno foto, e il catalogo li dice senza")
    void oursWithoutADrawingHaveNone() {
        List<CatalogExercise> ours = CATALOG.all().stream()
                .filter(exercise -> !CatalogExercise.PHOTO_SOURCE.equals(exercise.source())).toList();
        List<CatalogExercise> bare = ours.stream().filter(exercise -> exercise.illustration() == null).toList();
        assertThat(bare).isNotEmpty().noneMatch(CatalogExercise::hasPhotos);
        assertThat(CATALOG.withPhotos(bare.get(0).id())).isNull();
        assertThat(CATALOG.withPhotos("Barbell_Squat")).isNotNull();
        assertThat(CATALOG.withPhotos(null)).isNull();
        assertThat(CATALOG.withPhotos("non-esiste")).isNull();
    }

    /**
     * Le illustrazioni di RepDB (24/11): sui nostri, e i CrossFit che le hanno ci sono tutti. Una tolta per sbaglio dal
     * catalogo tornerebbe al manubrio senza che niente lo dica, e la prova delle foto la scambierebbe per un file di
     * nessuno.
     */
    @Test
    @DisplayName("i nostri esercizi del CrossFit con un'illustrazione giusta in RepDB la hanno, e la sorgente non ne ha")
    void theCrossFitOnesHaveTheirDrawing() {
        assertThat(CATALOG.all()).filteredOn(exercise -> exercise.illustration() != null)
                .hasSizeGreaterThanOrEqualTo(16)
                .allMatch(exercise -> !CatalogExercise.PHOTO_SOURCE.equals(exercise.source()));
        for (String id : List.of("own_wall_ball", "own_burpee", "own_double_under", "own_thruster", "own_bar_muscle_up",
                "own_pistol_squat", "own_pike_push_up", "own_dumbbell_snatch", "own_skierg")) {
            assertThat(CATALOG.withPhotos(id)).as(id).isNotNull();
        }
        CatalogExercise squat = CATALOG.find("Barbell_Squat").orElseThrow();
        CatalogExercise drawn = new CatalogExercise(squat.id(), squat.source(), squat.nameIt(), squat.nameEn(),
                squat.aliases(), squat.searchWords(), squat.pattern(), squat.equipment(), squat.level(), squat.role(),
                squat.technique(), squat.unilateral(), squat.load(), squat.minPlace(), squat.serves(), squat.dose(),
                squat.cueIt(), squat.cueEn(), squat.primaryMuscles(), squat.secondaryMuscles(), false,
                new CatalogExercise.Illustration("barbell-squat", 2));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ExerciseCatalog.of(List.of(drawn)))
                .as("due immagini diverse per lo stesso esercizio").hasMessageContaining("illustrazione");
    }
}
