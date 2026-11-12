package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.CatalogExercise;
import app.myono.dto.CatalogExercise.Equipment;
import app.myono.dto.CatalogExercise.Level;
import app.myono.dto.CatalogExercise.Pattern;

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
        return CatalogRows.row(id, it, en, List.of(), List.of(), retired);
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
        List<String> ids = List.of("own_it_count_a", "own_it_count_b", "own_it_count_c");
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
        String id = "own_it_catalogue";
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

    /**
     * Quante righe degli atleti citano un esercizio ritirato: l'avvio lo scrive nel registro, perché è il solo posto
     * da cui si legge senza aprire il database (Luca, 12/11, sul conto dopo V225: <i>«Fallo tu»</i>). Una scheda e una
     * seduta su un id ritirato sono una e una; le stesse su un id in uso non contano.
     */
    @Test
    @DisplayName("l'avvio conta le righe di schede e sedute rimaste su un id ritirato, e solo quelle")
    void theRowsLeftOnARetiredIdAreCounted() {
        String gone = "own_it_retired_count";
        java.util.UUID athlete = app.myono.ItUsers.insert(jdbc, "retired-count");
        java.util.UUID card = java.util.UUID.randomUUID();
        try {
            ExerciseCatalogLoader.LeftBehind before = loader.leftOnARetiredId();
            jdbc.update("INSERT INTO exercise_catalog (id, name_it, name_en, retired) VALUES (?, 'Prova', 'Test', TRUE)",
                    gone);
            jdbc.update("INSERT INTO training_plans (id, user_id, name) VALUES (?, ?, 'Spinta')", card, athlete);
            java.util.UUID line = java.util.UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO training_plan_exercises (id, plan_id, position, name, catalog_id, catalog_linked_by)
                    VALUES (?, ?, 1, 'Prova', ?, 'CHOICE'), (?, ?, 2, 'Squat', 'Barbell_Squat', 'CHOICE')
                    """, line, card, gone, java.util.UUID.randomUUID(), card);
            java.util.UUID session = java.util.UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                    VALUES (?, ?, 'Spinta', now() - interval '2 hours', now() - interval '1 hour')
                    """, session, athlete);
            jdbc.update("""
                    INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, plan_exercise_id, catalog_id)
                    VALUES (?, ?, 1, 'Prova', ?, ?)
                    """, java.util.UUID.randomUUID(), session, line, gone);

            ExerciseCatalogLoader.LeftBehind after = loader.leftOnARetiredId();
            assertThat(after.cards() - before.cards()).isEqualTo(1);
            assertThat(after.sessions() - before.sessions()).isEqualTo(1);
        } finally {
            jdbc.update("DELETE FROM workout_sessions WHERE user_id = ?", athlete);
            jdbc.update("DELETE FROM training_plans WHERE id = ?", card);
            jdbc.update("DELETE FROM exercise_catalog WHERE id = ?", gone);
        }
    }
}
