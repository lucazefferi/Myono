package app.hybrx.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Le righe scritte prima del catalogo, e il loro collegamento con i sinonimi (05/10, lotto 5): gli esercizi delle schede
 * e quelli delle sedute già fatte. Su tutti gli atleti, come le pulizie notturne: non legge niente di nessuno, scrive
 * solo un id del catalogo accanto a un nome che lo nomina già.
 *
 * <p><b>Mai quello che l'atleta ha deciso</b>: una scheda collegata da lui, o scollegata («nessuno di questi»), ha
 * {@code catalog_linked_by} e qui non entra, e nemmeno le sedute di una voce che lui ha scollegato. Una seduta
 * sostituita con un esercizio più leggero tiene l'id della scheda ma non è lui ({@code replaced_from}), e resta per il
 * suo nome.
 */
@Repository
public class CatalogBackfillRepository {

    private final JdbcTemplate jdbc;

    public CatalogBackfillRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** I nomi distinti degli esercizi delle schede che nessuno ha collegato. */
    public List<String> unlinkedCardNames() {
        return jdbc.queryForList(
                "SELECT DISTINCT name FROM training_plan_exercises WHERE catalog_linked_by IS NULL", String.class);
    }

    /** I nomi distinti degli esercizi delle sedute senza collegamento, sostituiti esclusi. */
    public List<String> unlinkedSessionNames() {
        return jdbc.queryForList("""
                SELECT DISTINCT exercise_name FROM workout_exercise_notes
                 WHERE catalog_id IS NULL AND replaced_from IS NULL
                """, String.class);
    }

    /**
     * Collega per sinonimo al più {@code most} esercizi delle schede con uno di questi nomi.
     *
     * @return quante righe ha scritto: una fetta piena vuol dire che ne restano
     */
    public int linkCards(String catalogId, Collection<String> names, int most) {
        return jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    UPDATE training_plan_exercises SET catalog_id = ?, catalog_linked_by = 'ALIAS'
                     WHERE id IN (SELECT id FROM training_plan_exercises
                                   WHERE catalog_linked_by IS NULL AND name = ANY(?) LIMIT ?)
                    """);
            statement.setString(1, catalogId);
            statement.setArray(2, connection.createArrayOf("varchar", names.toArray()));
            statement.setInt(3, most);
            return statement;
        });
    }

    /** Lo stesso per gli esercizi delle sedute già fatte. */
    public int linkSessions(String catalogId, Collection<String> names, int most) {
        return jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                    UPDATE workout_exercise_notes SET catalog_id = ?
                     WHERE id IN (SELECT n.id FROM workout_exercise_notes n
                                   WHERE n.catalog_id IS NULL AND n.replaced_from IS NULL
                                     AND n.exercise_name = ANY(?)
                                     AND NOT EXISTS (SELECT 1 FROM training_plan_exercises e
                                                      WHERE e.id = n.plan_exercise_id
                                                        AND e.catalog_linked_by = 'ATHLETE')
                                   LIMIT ?)
                    """);
            statement.setString(1, catalogId);
            statement.setArray(2, connection.createArrayOf("varchar", names.toArray()));
            statement.setInt(3, most);
            return statement;
        });
    }
}
