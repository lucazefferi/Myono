package app.hybrx.dto;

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
        assertThat(ExerciseKey.of(BENCH, "Panca piana con bilanciere", false))
                .isEqualTo(ExerciseKey.of(BENCH, "Bench press", false))
                .isNotEqualTo(ExerciseKey.of(null, "Panca piana con bilanciere", false));
        assertThat(ExerciseKey.ofLine(null, "  Panca PERSONAL ")).isEqualTo(ExerciseKey.ofLine(null, "panca personal"))
                .isNotEqualTo(ExerciseKey.ofLine(null, "Panca personale"));
        assertThat(ExerciseKey.ofLine(BENCH, "x").catalogId()).isEqualTo(BENCH);
        assertThat(ExerciseKey.ofLine(null, "Èrcole").name()).isEqualTo("èrcole");
    }

    @Test
    @DisplayName("una riga sostituita per oggi conta per il suo nome, non per l'esercizio di prima")
    void aRowReplacedForTodayIsItsName() {
        assertThat(ExerciseKey.of(BENCH, "Panca con manubri", true))
                .isEqualTo(ExerciseKey.ofLine(null, "panca con manubri"))
                .isNotEqualTo(ExerciseKey.ofLine(BENCH, "Panca piana con bilanciere"));
    }

    @Test
    @DisplayName("i record scrivono la stessa regola in SQL")
    void theRecordsWriteTheSameRule() throws IOException {
        String records = Files.readString(Path.of("src/main/java/app/hybrx/repository/GymRecordRepository.java"),
                StandardCharsets.UTF_8);
        assertThat(records)
                .contains("CASE WHEN n.catalog_id IS NOT NULL AND n.replaced_from IS NULL")
                .contains("THEN 'c:' || n.catalog_id")
                .contains("ELSE 'n:' || lower(btrim(n.exercise_name)) END AS key");
    }
}
