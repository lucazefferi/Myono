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
     */
    @Query("""
            SELECT e FROM TrainingPlanExercise e JOIN e.plan p
            WHERE p.userId = :userId
              AND e.loadSetByAthlete = false
              AND (e.muscleLoad IS NULL OR e.readName IS NULL OR LOWER(e.readName) <> LOWER(e.name))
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

    /** Gli esercizi di queste schede, per sapere quali caricano le gambe. */
    @Query("""
            SELECT e FROM TrainingPlanExercise e JOIN e.plan p
            WHERE p.userId = :userId AND p.id IN :planIds
            ORDER BY e.position ASC
            """)
    List<TrainingPlanExercise> inPlans(@Param("userId") UUID userId,
            @Param("planIds") Collection<UUID> planIds);
}
