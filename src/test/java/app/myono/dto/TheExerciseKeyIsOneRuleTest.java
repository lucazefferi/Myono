package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Quale esercizio è si decide con una regola sola</b> (05/10): {@link ExerciseKey} in Java, e la stessa scritta in
 * SQL dai record ({@code GymRecordRepository.bestLifts}). Due copie della stessa regola sono due regole che si
 * allontanano: qui si tengono in passo, come {@code NoteAgeingTest} fa con le sue.
 */
class TheExerciseKeyIsOneRuleTest {

    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Test
    @DisplayName("del catalogo e' il suo id, comunque si chiami; scritto a mano e' il nome, senza maiuscole e spazi")
    void catalogueByIdFreeByName() {
        assertThat(ExerciseKey.ofLine(BENCH, "Panca piana con bilanciere", null))
                .isEqualTo(ExerciseKey.ofLine(BENCH, "Bench press", null))
                .isNotEqualTo(ExerciseKey.ofLine(null, "Panca piana con bilanciere", null));
        assertThat(ExerciseKey.ofLine(null, "  Panca PERSONAL ", null)).isEqualTo(ExerciseKey.ofLine(null, "panca personal", null))
                .isNotEqualTo(ExerciseKey.ofLine(null, "Panca personale", null));
        assertThat(ExerciseKey.ofLine(BENCH, "x", null).catalogId()).isEqualTo(BENCH);
        assertThat(ExerciseKey.ofLine(null, "Èrcole", null).name()).isEqualTo("èrcole");
    }

    @Test
    @DisplayName("i record scrivono la stessa regola in SQL")
    void theRecordsWriteTheSameRule() throws IOException {
        String records = Files.readString(Path.of("src/main/java/app/myono/repository/GymRecordRepository.java"),
                StandardCharsets.UTF_8);
        assertThat(records)
                .contains("coalesce('v:' || lower(n.variant) || '|', '')")
                .contains("CASE WHEN n.catalog_id IS NOT NULL")
                .doesNotContain("n.replaced_from")
                .contains("THEN 'c:' || n.catalog_id")
                .contains("ELSE 'n:' || lower(btrim(n.exercise_name)) END\"\"\";");
        assertThat(records.split("'c:' \\|\\| n.catalog_id", -1)).as("una copia sola, per i record e per il meglio delle serie")
                .hasSize(2);
    }
}
