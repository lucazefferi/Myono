package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.CatalogExercise;
import app.hybrx.dto.CatalogExercise.Equipment;
import app.hybrx.dto.CatalogExercise.Level;
import app.hybrx.dto.CatalogExercise.Pattern;

/**
 * <b>Il catalogo arriva nel database all'avvio</b> (04/10, `docs/lavoro/CATALOGO-ESERCIZI.md` §4.2): ogni id del file
 * ha la sua riga, un secondo avvio con lo stesso file non scrive niente, un nome corretto nel file si corregge, e un id
 * che manca dal file non si ritira.
 *
 * <p>Su PostgreSQL: il {@code ON CONFLICT ... WHERE ... IS DISTINCT FROM} e il conteggio delle righe scritte li ha solo
 * il database vero.
 */
@SpringBootTest
@RequiresDocker
class TheCatalogueReachesTheDatabaseIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ExerciseCatalog catalog;
    @Autowired private ExerciseCatalogLoader loader;
    @Autowired private PlatformTransactionManager transactions;

    private static CatalogExercise row(String id, String it, String en, boolean retired) {
        return new CatalogExercise(id, "hybrx", it, en, List.of(), List.of(), Pattern.CORE, Equipment.BODY_ONLY,
                Level.BEGINNER, retired);
    }

    @Test
    @DisplayName("dopo l'avvio ogni esercizio del file ha la sua riga, e un secondo caricamento non scrive niente")
    void everyExerciseHasItsRow() {
        assertThat(jdbc.queryForList("SELECT id FROM exercise_catalog", String.class))
                .containsAll(catalog.all().stream().map(CatalogExercise::id).toList());
        assertThat(loader.write()).as("lo stesso file, nessuna riga riscritta").isZero();
    }

    /**
     * Il conto delle righe scritte è quello vero anche per più righe insieme. Con {@code reWriteBatchedInserts} il
     * driver fonde un lotto di {@code INSERT} in istruzioni da più righe e risponde «riuscito, senza numero»: il primo
     * avvio diceva «1 rows written» per 167 righe, e «0» poteva voler dire tutto (04/10).
     */
    @Test
    @DisplayName("tre esercizi nuovi sono tre righe scritte, due nomi corretti sono due")
    void theCountIsTheRowsWritten() {
        List<String> ids = List.of("hybrx_it_count_a", "hybrx_it_count_b", "hybrx_it_count_c");
        try {
            ExerciseCatalogLoader three = new ExerciseCatalogLoader(ExerciseCatalog.of(List.of(
                    row(ids.get(0), "Uno", "One", false), row(ids.get(1), "Due", "Two", false),
                    row(ids.get(2), "Tre", "Three", false))), jdbc, transactions);
            assertThat(three.write()).isEqualTo(3);
            assertThat(three.write()).isZero();

            ExerciseCatalogLoader twoRenamed = new ExerciseCatalogLoader(ExerciseCatalog.of(List.of(
                    row(ids.get(0), "Uno bis", "One", false), row(ids.get(1), "Due", "Two bis", false),
                    row(ids.get(2), "Tre", "Three", false))), jdbc, transactions);
            assertThat(twoRenamed.write()).isEqualTo(2);
        } finally {
            jdbc.update("DELETE FROM exercise_catalog WHERE id IN (?, ?, ?)", ids.toArray());
        }
    }

    /**
     * Un nome corretto nel file si corregge al prossimo avvio, e solo quella riga si scrive. E un id che il file non ha
     * più resta com'era: un rollback a un'immagine vecchia non ritira gli esercizi nuovi.
     */
    @Test
    @DisplayName("un nome cambiato si riscrive, un id che manca dal file non si ritira")
    void aRenameIsWrittenAndAMissingIdStays() {
        String id = "hybrx_it_catalogue";
        try {
            ExerciseCatalogLoader first = new ExerciseCatalogLoader(ExerciseCatalog.of(List.of(
                    row(id, "Prova", "Test", false))), jdbc, transactions);
            assertThat(first.write()).isEqualTo(1);
            assertThat(first.write()).isZero();

            ExerciseCatalogLoader renamed = new ExerciseCatalogLoader(ExerciseCatalog.of(List.of(
                    row(id, "Prova corretta", "Test", false))), jdbc, transactions);
            assertThat(renamed.write()).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT name_it FROM exercise_catalog WHERE id = ?", String.class, id))
                    .isEqualTo("Prova corretta");

            ExerciseCatalogLoader older = new ExerciseCatalogLoader(ExerciseCatalog.of(List.of()), jdbc, transactions);
            assertThat(older.write()).isZero();
            assertThat(jdbc.queryForObject("SELECT retired FROM exercise_catalog WHERE id = ?", Boolean.class, id))
                    .as("manca dal file, ma non è ritirato").isFalse();

            ExerciseCatalogLoader retired = new ExerciseCatalogLoader(ExerciseCatalog.of(List.of(
                    row(id, "Prova corretta", "Test", true))), jdbc, transactions);
            assertThat(retired.write()).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT retired FROM exercise_catalog WHERE id = ?", Boolean.class, id))
                    .as("il ritiro si scrive nel file").isTrue();
        } finally {
            jdbc.update("DELETE FROM exercise_catalog WHERE id = ?", id);
        }
    }
}
