package app.hybrx.repository;

import app.hybrx.model.WorkoutSession;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * An athlete's logged workouts.
 *
 * <p>Every finder takes the tenant id — there is deliberately no way to fetch a session by its id
 * alone. Exercise logs and set logs have no repository at all: they are reached through the
 * session, which is what makes it impossible to load one without having proved who is asking
 * (spec §7.6).
 */
public interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, UUID> {

    Optional<WorkoutSession> findByIdAndUserId(UUID id, UUID userId);

    /** Newest first, so the coach can summarise recent training without seeing everyone's. */
    List<WorkoutSession> findByUserIdOrderByStartedAtDesc(UUID userId, Pageable pageable);

    /**
     * Oldest first — the only caller is the roll-off that retires the earliest workouts once an
     * athlete reaches the ceiling, so it asks for exactly as many as it needs to delete.
     */
    List<WorkoutSession> findByUserIdOrderByStartedAtAsc(UUID userId, Pageable pageable);

    /**
     * The most recent finished runs of one schedule, newest first — the load history the progression
     * analysis reads when a workout is finished.
     *
     * <p>Finished only: an abandoned session carries no verdict on whether the athlete is ready to go
     * heavier.
     *
     * <p><b>Paged, and it was not.</b> This first read every finished run of the schedule, ever, with
     * exercises and sets eagerly attached to each — a read that grew for as long as the athlete kept
     * using the schedule, on the synchronous path of finishing a workout. Somebody two years into a
     * weekly routine would have paid for a hundred sessions to be told whether to add 2.5 kg. The
     * caller asks for a bounded window instead; see {@code PROGRESSION_WINDOW}.
     *
     * <p>Newest first because that is the end that matters — the recent cadence, not the first month.
     * The caller reverses what comes back, since the analysis reads oldest to newest.
     */
    List<WorkoutSession> findByUserIdAndPlanIdAndFinishedAtIsNotNullOrderByStartedAtDesc(
            UUID userId, UUID planId, Pageable pageable);

    /**
     * The workouts this athlete started and has not finished, newest first.
     *
     * <p>What the home page's reminder is drawn from.
     *
     * <p>No horizon here, and that is the point: nothing in this application ever closes a session
     * by itself, so a workout the athlete opened and walked away from stays open for good. Hiding it
     * after a few hours would leave them exactly where Davide was — <i>"mi ritrovo una scheda aperta,
     * non chiusa, e non c'ho modo di richiuderla"</i>. The reminder gets quieter with age, and its
     * wording stops claiming the workout is under way, but it never disappears while there is
     * something to close. Whether it is still running is the caller's judgement, not the query's.
     *
     * <p>Paged to one by its caller. On the great majority of dashboard renders this matches nothing;
     * when it does match, the one session it loads is the one waiting to be dealt with.
     */
    List<WorkoutSession> findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(
            UUID userId, Pageable pageable);

    long countByUserId(UUID userId);

    /**
     * How many sets were actually ticked off in one session.
     *
     * <p>The first figure on the card for a gym workout, because it is the one an athlete asks about
     * a session in the weights room: not how far, not how fast — how many sets did I get through.
     *
     * <p>Counted rather than stored on the activity row. The sets are the truth and they can be
     * corrected after the fact from the session page, so a copy taken at the moment the workout was
     * finished would start disagreeing with the tracker the first time somebody fixed a typo.
     *
     * <p>Scoped by user as well as session, like every other finder here: sets are reached through
     * the session precisely so that nothing can load one without having proved who is asking.
     */
    /**
     * Il carico più alto di ogni seduta, per ogni esercizio di una scheda.
     *
     * <p>Una riga per esercizio e per seduta, il massimo calcolato dal database: la schermata
     * dell'allenamento disegna una miniatura sotto a ogni esercizio, e farlo con una lettura per
     * esercizio sarebbe la forma che arriva in produzione e muore alla ottava carta.
     *
     * <p>Solo le serie <b>spuntate</b> e solo gli esercizi che la scheda nomina: una riga aggiunta
     * in palestra non ha un prima con cui confrontarsi, ed è anche il modo in cui lo stesso
     * esercizio si riconosce da una seduta all'altra.
     *
     * <p>La finestra la mette il chiamante, e il più recente viene per primo: l'andamento che
     * interessa è quello delle ultime settimane, non del primo mese.
     */
    @Query("""
            SELECT new app.hybrx.dto.LoadPoint(e.planExerciseId, s.startedAt, max(l.weightKg))
            FROM WorkoutSetLog l
              JOIN l.exerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND s.planId = :planId
              AND s.finishedAt IS NOT NULL
              AND e.planExerciseId IS NOT NULL
              AND l.completed = true
              AND l.weightKg IS NOT NULL
            GROUP BY e.planExerciseId, s.startedAt
            ORDER BY s.startedAt DESC
            """)
    List<app.hybrx.dto.LoadPoint> loadTrendOfPlan(@Param("userId") UUID userId,
            @Param("planId") UUID planId, Pageable window);

    /**
     * Le serie spuntate di un solo esercizio, dalla più recente: il dettaglio del foglio.
     *
     * <p>Qui le ripetizioni servono, quindi non si può chiedere al database un {@code max} e basta:
     * la riga che conta è la serie più pesante <i>con le sue ripetizioni</i>, e quale sia lo decide
     * il servizio su queste righe. Sono poche e limitate dalla finestra.
     */
    @Query("""
            SELECT new app.hybrx.dto.LoadSet(s.id, s.startedAt, l.weightKg, l.reps)
            FROM WorkoutSetLog l
              JOIN l.exerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND e.planExerciseId = :planExerciseId
              AND s.finishedAt IS NOT NULL
              AND l.completed = true
              AND l.weightKg IS NOT NULL
            ORDER BY s.startedAt DESC
            """)
    List<app.hybrx.dto.LoadSet> loadHistoryOfExercise(@Param("userId") UUID userId,
            @Param("planExerciseId") UUID planExerciseId, Pageable window);

    @Query("""
            SELECT count(l) FROM WorkoutSetLog l
            WHERE l.exerciseLog.session.id = :sessionId
              AND l.exerciseLog.session.userId = :userId
              AND l.completed = true
            """)
    long countCompletedSets(@Param("sessionId") UUID sessionId, @Param("userId") UUID userId);

    /**
     * Il tonnellaggio di una seduta: la somma di ripetizioni x carico sulle serie spuntate.
     *
     * <p><i>«Deve mostrare il tonnellaggio calcolato in base ai carichi, rep e serie concluse e
     * spuntate... al posto di FC media: i palestrati se ne fregano della FC media, tanto è sempre
     * bassa.»</i> Ed è vero: un'ora di bilanciere sta quasi sempre in zona 1, quindi quel numero
     * non distingue una seduta pesante da una leggera — il tonnellaggio sì.
     *
     * <p><b>Solo le serie spuntate</b>, come il conteggio qui sopra: una riga scritta e non fatta è
     * un piano, non un carico sollevato.
     *
     * <p><b>Nativa e non JPQL, per via delle ripetizioni.</b> {@code reps} è un
     * {@code VARCHAR(20)}: l'atleta ci scrive «10», ma anche «8-10» o «max», e JPQL non sa
     * guardare una stringa prima di sommarla. Il filtro {@code ~ '^[0-9]{1,4}$'} tiene fuori tutto
     * quello che non è un numero — quella serie non entra nel totale invece di farlo esplodere — e
     * {@code CAST} invece di {@code ::int}, che in una query nativa Hibernate leggerebbe come un
     * parametro.
     *
     * <p>La proprietà è dentro la query: si passa dalla seduta e dal suo {@code user_id}.
     */
    @Query(value = """
            SELECT COALESCE(SUM(CAST(l.reps AS integer) * l.weight_kg), 0)
              FROM workout_set_logs l
              JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
              JOIN workout_sessions s ON s.id = n.session_id
             WHERE s.id = :sessionId
               AND s.user_id = :userId
               AND l.completed
               AND l.weight_kg IS NOT NULL
               AND l.reps ~ '^[0-9]{1,4}$'
            """, nativeQuery = true)
    java.math.BigDecimal volumeLifted(@Param("sessionId") UUID sessionId,
            @Param("userId") UUID userId);
}
