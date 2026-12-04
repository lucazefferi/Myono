package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;

/**
 * Le immagini degli esercizi: le foto di free-exercise-db (26/10) e, dal 24/11, i disegni di RepDB al loro posto, per uno
 * stile solo. Ogni esercizio ha la sua immagine, sempre (24/11: «Ogni esercizio deve avere un immagine correlata
 * SEMPRE»), in due misure - la grande del foglio e la piccola della miniatura - nella cartella che il catalogo gli dà, e
 * nessuna immagine e' di un esercizio che non c'e'.
 *
 * <p>La pagina non guarda il disco: chiede al catalogo il percorso ({@link CatalogExercise#picture(int)},
 * {@link CatalogExercise#thumbnail(int)}). Quindi un esercizio aggiunto senza lanciare {@code tools/exercise-photos.py}
 * avrebbe una miniatura che non si carica, uno senza disegno ne' foto tornerebbe al manubrio, e un'immagine rimasta di
 * un esercizio tolto - o la foto di uno che ora ha il disegno - sarebbe peso nel jar per niente: tutti rossi qui, con il
 * nome.
 */
class EveryCatalogPhotoIsThereTest {

    private static final Path STATIC = Path.of("src/main/resources/static");
    private static final List<Path> FOLDERS = List.of(Path.of("img/esercizi"), Path.of("img/esercizi/mini"),
            Path.of("img/esercizi/disegni"), Path.of("img/esercizi/disegni/mini"));

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    private static Set<String> files(Path folder) throws IOException {
        try (Stream<Path> each = Files.list(STATIC.resolve(folder))) {
            return each.filter(Files::isRegularFile).map(path -> path.getFileName().toString())
                    .collect(Collectors.toCollection(TreeSet::new));
        }
    }

    /** I file che il catalogo chiede, cartella per cartella, dai percorsi che la pagina scrive. */
    private static Map<Path, Set<String>> expected() {
        Map<Path, Set<String>> names = new TreeMap<>();
        FOLDERS.forEach(folder -> names.put(folder, new TreeSet<>()));
        for (CatalogExercise exercise : CATALOG.all()) {
            int poses = exercise.onePose() ? 1 : 2;
            for (int pose = 0; pose < poses; pose++) {
                for (String path : List.of(exercise.picture(pose), exercise.thumbnail(pose))) {
                    Path file = Path.of(path.substring(1));
                    names.get(file.getParent()).add(file.getFileName().toString());
                }
            }
        }
        return names;
    }

    @Test
    @DisplayName("ogni esercizio del catalogo ha la sua immagine, sempre: il disegno, o la foto dove il disegno non c'è")
    void everyExerciseHasItsPicture() {
        assertThat(CATALOG.all()).as("il manubrio resta per i nomi scritti a mano, non per il catalogo")
                .allMatch(CatalogExercise::hasPhotos);
        for (CatalogExercise exercise : CATALOG.all()) {
            assertThat(CATALOG.withPhotos(exercise.id())).as(exercise.id()).isSameAs(exercise);
        }
        assertThat(CATALOG.withPhotos(null)).isNull();
        assertThat(CATALOG.withPhotos("non-esiste")).isNull();
    }

    @Test
    @DisplayName("ogni immagine c'è in tutte e due le misure nella cartella giusta, e nessuna è di nessuno")
    void everyFileIsThere() throws IOException {
        Map<Path, Set<String>> expected = expected();
        assertThat(expected.get(Path.of("img/esercizi/disegni"))).as("i disegni").hasSizeGreaterThan(300);
        for (Path folder : FOLDERS) {
            Set<String> there = files(folder);
            assertThat(there).as("mancano in " + folder + ": rilancia tools/exercise-photos.py")
                    .containsAll(expected.get(folder));
            assertThat(there).as("di nessun esercizio, in " + folder + ": va tolto").isSubsetOf(expected.get(folder));
        }
    }

    /**
     * Uno stile solo (24/11, «Sostituisci tutte le immagini realistiche per avere un solo stile»): il disegno vince sulla
     * foto, sta in una cartella sua - le immagini restano in cache un anno, e con lo stesso nome il telefono avrebbe
     * tenuto la foto - e la foto resta solo dove RepDB non ha un equivalente. I CrossFit che erano col manubrio hanno il
     * loro disegno.
     */
    @Test
    @DisplayName("il disegno vince sulla foto, in una cartella sua; la foto resta solo dove il disegno non c'è")
    void theDrawingWinsOverThePhoto() {
        CatalogExercise squat = CATALOG.find("Barbell_Squat").orElseThrow();
        assertThat(squat.source()).isEqualTo(CatalogExercise.PHOTO_SOURCE);
        assertThat(squat.illustration()).isNotNull();
        assertThat(squat.picture(0)).isEqualTo(CatalogExercise.DRAWINGS + "Barbell_Squat-0.webp");
        assertThat(squat.thumbnail(1)).isEqualTo(CatalogExercise.DRAWINGS + "mini/Barbell_Squat-1.webp");

        List<CatalogExercise> photos = CATALOG.all().stream().filter(exercise -> exercise.illustration() == null).toList();
        assertThat(photos).as("i quindici senza un disegno (sedici fino al 04/12)").isNotEmpty()
                .allMatch(exercise -> CatalogExercise.PHOTO_SOURCE.equals(exercise.source()))
                .allMatch(exercise -> exercise.picture(0).equals(CatalogExercise.PHOTOS + exercise.id() + "-0.webp"));
        assertThat(CatalogExercise.DRAWINGS).startsWith(CatalogExercise.PHOTOS).isNotEqualTo(CatalogExercise.PHOTOS);

        for (String id : List.of("own_wall_ball", "own_burpee", "own_double_under", "own_thruster", "own_bar_muscle_up",
                "own_pistol_squat", "own_pike_push_up", "own_dumbbell_snatch", "own_skierg", "own_toes_to_bar",
                "own_kipping_pull_up", "own_devil_press")) {
            assertThat(CATALOG.find(id).orElseThrow().illustration()).as(id).isNotNull();
        }
    }
}
