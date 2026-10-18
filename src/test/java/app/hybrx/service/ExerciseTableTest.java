package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.ObjectMapper;

import app.hybrx.dto.CatalogExercise;
import app.hybrx.model.ExerciseLoad;

/**
 * I nomi comuni si leggono senza il modello, e si leggono giusti.
 *
 * <p>Un corpus di nomi come si scrivono davvero in una scheda, in italiano e in inglese, con le
 * maiuscole e i trattini che capitano. L'ordine delle regole è la cosa fragile: «leg curl» non è un
 * curl di bicipiti, «goblet squat» è l'alternativa leggera e non uno squat pesante, «leg raise» è
 * addome.
 */
class ExerciseTableTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "Squat, HEAVY_LEGS",
            "Back squat con bilanciere, HEAVY_LEGS",
            "Front Squat, HEAVY_LEGS",
            "Stacco da terra, HEAVY_LEGS",
            "Stacchi rumeni, HEAVY_LEGS",
            "RDL, HEAVY_LEGS",
            "Affondi con manubri, HEAVY_LEGS",
            "Bulgarian split squat, HEAVY_LEGS",
            "Step-up, HEAVY_LEGS",
            "Leg press 45°, HEAVY_LEGS",
            "Pressa, HEAVY_LEGS",
            "Sled push, HEAVY_LEGS",
            "Wall balls, HEAVY_LEGS",
            "Hip thrust, HEAVY_LEGS",
            "Power clean, HEAVY_LEGS",
            "Goblet squat, LIGHT_LEGS",
            "Leg extension, LIGHT_LEGS",
            "Leg curl sdraiato, LIGHT_LEGS",
            "Calf raise, LIGHT_LEGS",
            "Polpacci alla macchina, LIGHT_LEGS",
            "Panca piana, UPPER",
            "Bench press, UPPER",
            "Trazioni, UPPER",
            "Lat machine, UPPER",
            "Curl con manubri, UPPER",
            "Military press, UPPER",
            "Alzate laterali, UPPER",
            "Plank, CORE",
            "Hanging leg raise, CORE",
            "Crunch, CORE",
            "SkiErg, CONDITIONING",
            "Burpees, CONDITIONING",
            "Farmer carry, CONDITIONING",
            // I nomi del catalogo del 10/10 (Hyrox e CrossFit): «press» e «shoulder» non devono vincere.
            "Devil press, HEAVY_LEGS",
            "Sandbag to shoulder, HEAVY_LEGS",
            "Push jerk, HEAVY_LEGS",
            "Jerk in divaricata, HEAVY_LEGS",
            "Salto in lungo da fermo, HEAVY_LEGS",
            "Standing long jump, HEAVY_LEGS",
            "Burpee broad jump, CONDITIONING",
            "Step-down, LIGHT_LEGS",
            "Toes to bar, CORE",
            "Muscle-up alla sbarra, UPPER",
            "Ring muscle-up, UPPER",
            "Camminata in verticale, UPPER",
            "Handstand walk, UPPER",
            "Wall walk, UPPER",
            "Battle ropes, CONDITIONING",
    })
    void aCommonNameIsReadWithoutTheModel(String name, ExerciseLoad expected) {
        assertThat(ExerciseTable.read(name)).map(ExerciseTable.Reading::load).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Kettlebell swing", "Row", "Lateral raise", "Turkish get up", ""})
    @DisplayName("un nome ambiguo o sconosciuto non si indovina: lo legge il modello")
    void anAmbiguousNameIsLeftToTheModel(String name) {
        assertThat(ExerciseTable.read(name)).isEmpty();
    }

    @Test
    @DisplayName("ogni gamba pesante ha un'alternativa, e nessuna alternativa è a sua volta pesante")
    void theAlternativesAreLighter() {
        for (String name : new String[] {"Squat", "Stacco", "Affondi", "Leg press", "Sled push",
                "Box jump", "Thruster", "Wall ball", "Devil press", "Push jerk", "Sandbag alla spalla",
                "Salto in lungo da fermo"}) {
            Optional<ExerciseTable.Reading> reading = ExerciseTable.read(name);
            assertThat(reading).as(name).isPresent();
            String lighter = reading.get().lighterAlternative();
            assertThat(lighter).as(name).isNotBlank();
            assertThat(ExerciseTable.read(lighter)).as(lighter)
                    .map(ExerciseTable.Reading::load).isPresent()
                    .get().isNotEqualTo(ExerciseLoad.HEAVY_LEGS);
        }
    }

    /** Dal 10/10 un esercizio del catalogo si legge dalla sua voce: il carico è quello scritto, mai indovinato dal nome. */
    @Test
    @DisplayName("ogni voce del catalogo si legge dal catalogo, e ogni gamba pesante ha un'alternativa leggera")
    void everyCatalogueEntryIsRead() {
        for (CatalogExercise exercise : new ExerciseCatalog(app.hybrx.TestJson.mapper()).all()) {
            ExerciseTable.Reading reading = ExerciseTable.read(exercise);
            assertThat(reading.load()).as(exercise.id()).isEqualTo(exercise.load());
            if (exercise.load() == ExerciseLoad.HEAVY_LEGS) {
                assertThat(reading.lighterAlternative()).as(exercise.id()).isNotBlank();
                assertThat(ExerciseTable.read(reading.lighterAlternative())).as(exercise.id())
                        .map(ExerciseTable.Reading::load).get().isNotEqualTo(ExerciseLoad.HEAVY_LEGS);
            } else {
                assertThat(reading.lighterAlternative()).as(exercise.id()).isNull();
            }
        }
    }

    @Test
    @DisplayName("il CHECK di V107 e l'enum dicono gli stessi carichi")
    void theColumnAndTheEnumAgree() throws IOException {
        String migration = Files.readString(Path.of(
                "src/main/resources/db/migration/V107__what_an_exercise_loads.sql"),
                StandardCharsets.UTF_8);
        String check = migration.substring(migration.indexOf("muscle_load IN ("));
        check = check.substring(0, check.indexOf("))"));
        String[] inTheCheck = Arrays.stream(check.substring(check.indexOf('(') + 1).split(","))
                .map(value -> value.strip().replace("'", "")).toArray(String[]::new);
        assertThat(inTheCheck).containsExactlyInAnyOrder(
                Arrays.stream(ExerciseLoad.values()).map(Enum::name).toArray(String[]::new));
        for (ExerciseLoad load : ExerciseLoad.values()) {
            assertThat(load.name().length()).as("VARCHAR(16)").isLessThanOrEqualTo(16);
        }
    }
}
