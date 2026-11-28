package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Pattern;

/**
 * <b>L'elenco degli esercizi sopra la testa è scritto a mano, e qui si tiene al passo con il catalogo</b>
 * ({@link GymCatalogue#OVERHEAD}: quello che il filtro toglie a chi ha una spalla che fa male, prima che il coach
 * progetti la scheda).
 *
 * <p>Fino al 28/11 queste tre prove stavano con quelle dello scheletro di Java, che non c'è più; l'elenco è rimasto, ed
 * è ancora la sola cosa fra un esercizio dimenticato e la scheda di una spalla operata.
 */
class AnExerciseNamedOverheadIsKeptFromASoreShoulderTest {

    private static final ExerciseCatalog CATALOG = new ExerciseCatalog(app.myono.TestJson.mapper());

    @Test
    @DisplayName("ogni esercizio che va sopra la testa, nominato a mano, esiste nel catalogo")
    void theOverheadListNamesRealExercises() {
        assertThat(GymCatalogue.OVERHEAD).allMatch(id -> CATALOG.find(id).isPresent());
    }

    /**
     * Le parole di un nome inglese che dicono «sopra la testa» o «appeso»: lo strappo (non la sua tirata), lo slancio,
     * i trasporti e le estensioni overhead, il thruster, la wall ball, lo slam, il get-up, il windmill, l'halo, le
     * sospensioni, una spinta dopo una girata o un affondo.
     */
    private static final java.util.regex.Pattern SAYS_OVERHEAD = java.util.regex.Pattern.compile(
            "\\b(?:overhead|jerk|windmill|halo|dead hang|hanging|thruster|wall ball|devil press|get up|skierg|slam"
                    + "|toes to bar|american)\\b|\\bsnatch\\b(?! pull)|\\b(?:and|lunge) press\\b");

    /**
     * Un esercizio dimenticato nell'elenco finiva nella scheda di chi ha una spalla da proteggere senza che niente
     * diventasse rosso (24/11: l'affondo con la spinta sopra la testa, nel confronto delle schede prima e dopo i 78
     * esercizi di RepDB). Un nome che lo dice è una spinta o una tirata verticale, che si tolgono da sole, o sta
     * nell'elenco.
     */
    @Test
    @DisplayName("un esercizio che nel nome va sopra la testa si toglie a chi ha una spalla da proteggere")
    void anExerciseNamedOverheadIsKeptFromAShoulderToProtect() {
        List<String> forgotten = new ArrayList<>();
        for (CatalogExercise exercise : CATALOG.all()) {
            if (!exercise.retired() && SAYS_OVERHEAD.matcher(ExerciseCatalog.normalize(exercise.nameEn())).find()
                    && exercise.pattern() != Pattern.VERTICAL_PUSH && exercise.pattern() != Pattern.VERTICAL_PULL
                    && !GymCatalogue.OVERHEAD.contains(exercise.id())) {
                forgotten.add(exercise.id());
            }
        }
        assertThat(forgotten).as("da aggiungere a GymCatalogue.OVERHEAD").isEmpty();
    }

    /** La guardia sopra prova anche il suo pattern: ogni forma che promette di vedere, e quelle che deve lasciare. */
    @Test
    @DisplayName("il pattern dei nomi sopra la testa vede ogni forma, e lascia la tirata, la girata e le distensioni")
    void theOverheadWordsSeeEverySpelling() {
        for (String name : List.of("Overhead squat", "Split jerk", "Kettlebell windmill", "Kettlebell halo", "Dead hang",
                "Hanging leg raise", "Barbell thruster", "Wall ball", "Devil press", "Turkish get-up", "SkiErg",
                "Medicine ball slam", "Toes to bar", "American kettlebell swing", "Power snatch",
                "Double kettlebell swing snatch", "Clean and press", "Kettlebell lunge press")) {
            assertThat(SAYS_OVERHEAD.matcher(ExerciseCatalog.normalize(name)).find()).as(name).isTrue();
        }
        for (String name : List.of("Snatch pull", "Hang clean", "Barbell bench press", "Kettlebell floor press",
                "Kettlebell Svend press", "Pallof press", "Kettlebell swing", "Face pull")) {
            assertThat(SAYS_OVERHEAD.matcher(ExerciseCatalog.normalize(name)).find()).as(name).isFalse();
        }
    }
}
