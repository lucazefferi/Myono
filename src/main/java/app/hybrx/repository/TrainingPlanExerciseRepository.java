package app.hybrx.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import app.hybrx.model.TrainingPlanExercise;

/**
 * Gli esercizi delle schede presi uno per uno, senza la scheda intorno: serve alla lettura del
 * carico, che riguarda un esercizio e non la scheda ({@code ExerciseReader}).
 *
 * <p>La proprietà è nella query, come ovunque: {@code p.userId = :userId}.
 */
public interface TrainingPlanExerciseRepository extends JpaRepository<TrainingPlanExercise, UUID> {

    /**
     * Gli esercizi dell'atleta da leggere: mai letti, o rinominati da quando lo sono stati.
     *
     * <p>È questa condizione, e non chi ha scritto cosa, a far rileggere <b>solo l'esercizio
     * cambiato</b>: uno con {@code readName = name}, maiuscole a parte, è letto, qualunque cosa sia successa alle
     * sue serie o al resto della scheda. La correzione dell'atleta non si rilegge mai, e il segnaposto
     * di una carta appena creata nemmeno - non è ancora un esercizio, è un nome da cambiare.
     *
     * <p>Dal 04/11 (V200) anche un nome libero letto prima che la lettura dicesse le zone ({@code loadedZones} nullo):
     * una volta per esercizio, poi la colonna non è più nulla. La stessa regola di
     * {@link TrainingPlanExercise#needsZones}.
     */
    @Query("""
            SELECT e FROM TrainingPlanExercise e JOIN e.plan p
            WHERE p.userId = :userId
              AND e.loadSetByAthlete = false
              AND (e.muscleLoad IS NULL OR e.readName IS NULL OR LOWER(e.readName) <> LOWER(e.name)
                   OR (e.catalogId IS NULL AND e.loadedZones IS NULL))
              AND e.name <> :placeholder
            ORDER BY p.updatedAt DESC, e.position ASC
            """)
    List<TrainingPlanExercise> toRead(@Param("userId") UUID userId,
            @Param("placeholder") String placeholder, Pageable window);

    /** Questi esercizi, se sono dell'atleta; gli altri id non trovano niente. */
    @Query("""
            SELECT e FROM TrainingPlanExercise e JOIN e.plan p
            WHERE p.userId = :userId AND e.id IN :ids
            """)
    List<TrainingPlanExercise> findOwned(@Param("userId") UUID userId,
            @Param("ids") Collection<UUID> ids);

    /**
     * I nomi degli esercizi dell'atleta che non sono del catalogo, i piu' recenti prima (09/10): il menu a tendina li
     * offre dopo quelli del catalogo (Luca: «se scrivo Pip ... deve comparire il nome pescato dal catalogo custom dello
     * user»). Dalle sue schede e dai suoi allenamenti - anche un esercizio aggiunto in seduta senza «Memorizza per
     * prossime sedute», o messo a mano con «Sostituisci per oggi» (Luca: «Si», alla domanda se proporre anche quelli).
     * Solo suoi, nella query; il segnaposto di una carta appena creata non e' un esercizio. Una volta per nome scritto
     * uguale: chi li unisce per chiave e' {@code CatalogLink.ownNames}.
     *
     * @param most quanti al piu': una difesa contro una storia enorme, non la finestra del menu
     */
    @Query(value = """
            SELECT name FROM (
                SELECT e.name AS name, p.updated_at AS used_at
                FROM training_plan_exercises e JOIN training_plans p ON p.id = e.plan_id
                WHERE p.user_id = :userId AND e.catalog_id IS NULL AND e.name <> :placeholder
                UNION ALL
                SELECT l.exercise_name, s.started_at
                FROM workout_exercise_notes l JOIN workout_sessions s ON s.id = l.session_id
                WHERE s.user_id = :userId AND l.catalog_id IS NULL AND l.exercise_name <> :placeholder
            ) AS written
            GROUP BY name
            ORDER BY MAX(used_at) DESC, name ASC
            LIMIT :most
            """, nativeQuery = true)
    List<String> ownNames(@Param("userId") UUID userId, @Param("placeholder") String placeholder,
            @Param("most") int most);

    /** Gli esercizi di queste schede, per sapere quali caricano le gambe. */
    @Query("""
            SELECT e FROM TrainingPlanExercise e JOIN e.plan p
            WHERE p.userId = :userId AND p.id IN :planIds
            ORDER BY e.position ASC
            """)
    List<TrainingPlanExercise> inPlans(@Param("userId") UUID userId,
            @Param("planIds") Collection<UUID> planIds);

    /**
     * Gli esercizi di queste schede con le loro serie, in una query sola (31/10, {@code SessionLoads}): contare le serie di
     * ogni esercizio con la collezione pigra era una query per esercizio, e la home ne contava cinque in più.
     */
    @Query("""
            SELECT DISTINCT e FROM TrainingPlanExercise e JOIN e.plan p LEFT JOIN FETCH e.sets
            WHERE p.userId = :userId AND p.id IN :planIds
            """)
    List<TrainingPlanExercise> inPlansWithSets(@Param("userId") UUID userId,
            @Param("planIds") Collection<UUID> planIds);
}
