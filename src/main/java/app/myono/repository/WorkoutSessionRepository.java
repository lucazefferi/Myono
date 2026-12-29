package app.myono.repository;

import app.myono.model.WorkoutSession;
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

    /**
     * Which rows are one of the asked exercises, for every query of the history: without a variant by catalogue id, or by
     * name when written by hand; with a variant by its whole key, written here like {@link app.myono.dto.ExerciseKey}
     * writes it ({@code v:<variant>|c:<id>}). {@code :names} holds both the names and the keys of the variants
     * ({@code ExerciseHistory}): a variant is never read with its exercise (23/12).
     */
    String ASKED_EXERCISE = """
            ((e.variant IS NULL
              AND (e.catalogId IN :catalogIds
                   OR (e.catalogId IS NULL AND lower(trim(e.exerciseName)) IN :names)))
             OR (e.variant IS NOT NULL
                 AND concat('v:', lower(e.variant), '|',
                            CASE WHEN e.catalogId IS NOT NULL THEN concat('c:', e.catalogId)
                                 ELSE concat('n:', lower(trim(e.exerciseName))) END) IN :names))""";

    Optional<WorkoutSession> findByIdAndUserId(UUID id, UUID userId);

    /**
     * The variants this athlete gave to exercises, the most recent first, each with its exercise (23/12): the chips of
     * «Imposta una variante». Grouped by the database; the window is the cap.
     */
    @Query("""
            SELECT new app.myono.dto.UsedVariant(e.catalogId, e.exerciseName, e.variant, MAX(s.startedAt))
            FROM WorkoutExerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND e.variant IS NOT NULL
            GROUP BY e.catalogId, e.exerciseName, e.variant
            ORDER BY MAX(s.startedAt) DESC, e.variant
            """)
    List<app.myono.dto.UsedVariant> variantsUsed(@Param("userId") UUID userId, Pageable window);

    /** Several workouts of one athlete at once, for the home's muscle previews: exercises and sets come by @BatchSize. */
    List<WorkoutSession> findByUserIdAndIdIn(UUID userId, java.util.Collection<UUID> ids);

    /**
     * Una «Palestra libera» diventa la prima seduta della scheda scritta da lei (14/11, «Salva come scheda»): la scheda e il
     * suo nome, solo su una seduta di questo atleta, ancora senza scheda e ancora aperta.
     *
     * <p>Un {@code UPDATE} suo e non l'entità: {@code plan_id} e {@code plan_name} non si scrivono dal resto della seduta
     * ({@code updatable = false}), perché ogni altro salvataggio - la nota, la durata, «Quando si è svolto», «Termina», la
     * spazzata - riscrive la riga com'era quando l'ha letta, e rimetteva la scheda a nullo, o una scheda appena cancellata
     * (la regola dei due gesti sulla stessa riga, {@code src/main/java/CLAUDE.md}; {@code AFreeGymBecomesItsScheduleIT}).
     * Le condizioni nella query fanno di un doppio invio una sola adozione.
     *
     * @return 1 quando la seduta è diventata della scheda, 0 quando non era libera, aperta o sua
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("""
            UPDATE WorkoutSession s SET s.planId = :planId, s.planName = :planName
            WHERE s.id = :id AND s.userId = :userId AND s.planId IS NULL AND s.finishedAt IS NULL""")
    int adoptPlan(@Param("id") UUID id, @Param("userId") UUID userId, @Param("planId") UUID planId,
            @Param("planName") String planName);

    /**
     * La seduta dal vivo gia' salvata con questa chiave del telefono (V158): un doppio «Salva», o un secondo invio dopo una
     * rete caduta, la ritrova invece di scriverne un'altra. Sull'indice unico {@code (user_id, client_key)}.
     */
    Optional<WorkoutSession> findByUserIdAndClientKey(UUID userId, UUID clientKey);

    /**
     * Se oggi, per questo atleta, c'è da fare una seduta di questa scheda in una settimana di scarico di un piano
     * ({@code planned_sessions.lighter}, V195): la domanda di «Esegui», che parte da una scheda e non da una seduta in
     * programma. La stessa scheda, lo stesso giorno, ancora da fare - la seduta che l'allenamento chiuderà.
     *
     * <p>Qui e non nel repository delle sedute in programma perché è una domanda di chi fa partire un allenamento, e
     * {@code WorkoutSessionService} la fa con il repository che ha già: una query, sull'indice per atleta e giorno.
     */
    @Query("""
            SELECT COUNT(p) > 0 FROM PlannedSession p
            WHERE p.userId = :userId AND p.planId = :planId AND p.plannedOn = :day
              AND p.status = app.myono.model.PlannedStatus.PLANNED AND p.lighter = true
            """)
    boolean lighterToday(@Param("userId") UUID userId, @Param("planId") UUID planId,
            @Param("day") java.time.LocalDate day);

    /**
     * Newest first, so the coach can summarise recent training without seeing everyone's - of one sport: the gym's
     * readers ask for STRENGTH, and a block workout done here (V154) is not a gym session to them.
     */
    List<WorkoutSession> findByUserIdAndSportOrderByStartedAtDesc(UUID userId, app.myono.model.SportType sport,
            Pageable pageable);

    /**
     * Le sedute finite dell'atleta in cui c'è almeno uno di questi esercizi, dalla più recente, da ogni scheda: la storia
     * che legge il consiglio di salire di carico alla fine di un allenamento ({@code LoadProgression}).
     *
     * <p>Da ogni scheda e non da quella appena fatta (02/11): Luca, <i>«deve guardare gli incrementi passati»</i>, e gli
     * incrementi della panca sono quelli della panca, in qualunque scheda sia stata fatta. Lo stesso esercizio dei record
     * ({@link #loadHistoryOfExercises}); quali righe contano lo decide Java ({@code WorkoutExerciseLog.countsForThePlan}),
     * sulle sedute intere, che si caricano con i loro esercizi e le loro serie a lotti.
     *
     * <p><b>A pagine</b>: è sul percorso di «Termina», e una lettura senza tetto cresceva con gli anni di allenamento
     * (lo era quella di prima, per scheda: un atleta da due anni con la stessa scheda pagava cento sedute per sapere se
     * aggiungere due chili e mezzo). Chi chiama passa una finestra piccola.
     */
    @Query("""
            SELECT s FROM WorkoutSession s
            WHERE s.userId = :userId
              AND s.finishedAt IS NOT NULL
              AND EXISTS (SELECT 1 FROM WorkoutExerciseLog e
                          WHERE e.session = s
                            AND """ + ASKED_EXERCISE + """
                         )
            ORDER BY s.startedAt DESC, s.id
            """)
    List<WorkoutSession> finishedWithExercises(@Param("userId") UUID userId,
            @Param("catalogIds") java.util.Collection<String> catalogIds,
            @Param("names") java.util.Collection<String> names, Pageable window);

    /**
     * Quando ogni scheda dell'atleta e' stata fatta l'ultima volta («Scegli la scheda», 23/10): l'inizio della seduta finita
     * piu' recente, una riga per scheda che ne ha almeno una. Calcolato dal database, una query per tutta la pagina e non
     * una per scheda; una seduta aperta non conta, come per i carichi. L'atleta e' nella query.
     */
    @Query("""
            SELECT new app.myono.dto.PlanLastDone(s.planId, max(s.startedAt))
            FROM WorkoutSession s
            WHERE s.userId = :userId
              AND s.planId IS NOT NULL
              AND s.finishedAt IS NOT NULL
            GROUP BY s.planId
            """)
    List<app.myono.dto.PlanLastDone> lastDoneByPlan(@Param("userId") UUID userId);

    /**
     * Le sedute finite dell'atleta cominciate fra due istanti, la prima prima: quelle di un giorno, per «un giorno letto da
     * dentro» del coach e per le alzate di un test di forza (07/11), con i loro esercizi e le loro serie.
     */
    List<WorkoutSession> findByUserIdAndFinishedAtIsNotNullAndStartedAtBetweenOrderByStartedAtAsc(UUID userId,
            java.time.Instant from, java.time.Instant to);

    /**
     * The workouts this athlete started and has not finished, newest first.
     *
     * <p>What the home page's reminder is drawn from.
     *
     * <p>No horizon here, and that is the point: the one thing that closes a session on the
     * athlete's behalf is the sweep of {@code WorkoutSessionService.closeForgottenWorkouts}, two hours
     * after the last set ([v4.10]), and until then a workout the athlete opened and walked away from
     * stays open. Hiding it after a few hours would leave them exactly where Davide was — <i>"mi ritrovo una scheda aperta,
     * non chiusa, e non c'ho modo di richiuderla"</i>. The reminder gets quieter with age, and its
     * wording stops claiming the workout is under way, but it never disappears while there is
     * something to close. Whether it is still running is the caller's judgement, not the query's.
     *
     * <p>Paged to one by its caller. On the great majority of dashboard renders this matches nothing;
     * when it does match, the one session it loads is the one waiting to be dealt with.
     */
    List<WorkoutSession> findByUserIdAndFinishedAtIsNullOrderByStartedAtDesc(
            UUID userId, Pageable pageable);

    /**
     * Open workouts with no set ticked since {@code idleSince}, of every athlete, oldest first.
     *
     * <p>For the sweep that closes a forgotten workout (S-080), and the only read here without an
     * athlete: it returns ids and owners, and every one is reloaded by {@code findByIdAndUserId}.
     * Idle means the last ticked set - or the start, when none is ticked - is older than the cutoff.
     * Served by the partial index on open sessions (V118): at any moment they are a handful.
     * On a block workout (V154) the ticks are the repeats': a session has sets or repeats, never both.
     */
    @Query("""
            SELECT new app.myono.dto.ForgottenWorkout(w.id, w.userId)
              FROM WorkoutSession w
              LEFT JOIN w.exercises e
              LEFT JOIN e.sets s ON s.completed = true
              LEFT JOIN w.blocks b
              LEFT JOIN b.reps r ON r.completed = true
             WHERE w.finishedAt IS NULL
               AND w.startedAt < :idleSince
             GROUP BY w.id, w.userId, w.startedAt
            HAVING COALESCE(MAX(s.completedAt), MAX(r.completedAt), w.startedAt) < :idleSince
             ORDER BY w.startedAt
            """)
    List<app.myono.dto.ForgottenWorkout> findForgotten(@Param("idleSince") java.time.Instant idleSince,
            Pageable page);

    /**
     * Il carico più alto di ogni seduta, per ogni voce di una scheda: «l'ultima volta» che il coach confronta con oggi.
     *
     * <p>Una riga per voce, esercizio e seduta, il massimo calcolato dal database. La riga porta l'esercizio
     * ({@link app.myono.dto.ExerciseLoadPoint#key()}) perché una voce non è un esercizio: dopo «Sostituisci» la voce
     * della panca inclinata ha alle spalle le sedute della piana, e il coach le confrontava con oggi (05/10). Chi
     * legge tiene solo quelle dello stesso esercizio.
     *
     * <p>Solo le serie <b>spuntate</b>, e non le alternative scelte per oggi né gli esercizi alleggeriti per un dolore
     * (06/10): «l'ultima volta» di una voce è l'ultima volta che si è fatta per com'è. La finestra la mette il chiamante,
     * e il più recente viene per primo.
     */
    @Query("""
            SELECT new app.myono.dto.ExerciseLoadPoint(e.planExerciseId, e.catalogId, e.exerciseName, e.variant,
                   s.startedAt, max(l.weightKg))
            FROM WorkoutSetLog l
              JOIN l.exerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND s.planId = :planId
              AND s.finishedAt IS NOT NULL
              AND e.planExerciseId IS NOT NULL
              AND e.replacedFrom IS NULL
              AND (e.painEased IS NULL OR e.painEased = false)
              AND l.completed = true
              AND l.weightKg IS NOT NULL
            GROUP BY e.planExerciseId, e.catalogId, e.exerciseName, e.variant, s.startedAt
            ORDER BY s.startedAt DESC
            """)
    List<app.myono.dto.ExerciseLoadPoint> loadTrendOfPlan(@Param("userId") UUID userId,
            @Param("planId") UUID planId, Pageable window);

    /**
     * Le serie degli esercizi che, in sedute finite di questa scheda, hanno preso il posto di una di queste voci
     * ({@code replaced_from}): la sostituzione dell'ultima volta, da riproporre (19/10). Dalla seduta più recente, e dentro una
     * seduta per riga e per serie; spuntate o no, e con o senza carico - lo decide chi legge. La finestra la mette il
     * chiamante: le prime righe sono quelle che contano.
     */
    @Query("""
            SELECT new app.myono.dto.PastSwapSet(e.planExerciseId, e.exerciseName, e.catalogId, s.id, s.startedAt,
                   e.id, l.position, l.reps, l.weightKg, l.restSeconds, l.completed)
            FROM WorkoutSetLog l
              JOIN l.exerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND s.planId = :planId
              AND s.finishedAt IS NOT NULL
              AND e.planExerciseId IN :planExerciseIds
              AND e.replacedFrom IS NOT NULL
            ORDER BY s.startedAt DESC, s.id DESC, e.id, l.position
            """)
    List<app.myono.dto.PastSwapSet> pastSwapsOfPlan(@Param("userId") UUID userId, @Param("planId") UUID planId,
            @Param("planExerciseIds") java.util.Collection<UUID> planExerciseIds, Pageable window);

    /**
     * Le serie spuntate di questi esercizi, da ogni scheda, dalla più recente: il dettaglio del foglio del trend.
     *
     * <p>Qui le ripetizioni servono, quindi non si può chiedere al database un {@code max} e basta: la riga che conta è
     * la serie più pesante <i>con le sue ripetizioni</i>, e quale sia lo decide il servizio su queste righe.
     *
     * <p>Un esercizio è il suo id del catalogo, o il suo nome senza maiuscole e senza spazi ai bordi se è scritto a
     * mano ({@link app.myono.dto.ExerciseKey}). Un'alternativa scelta per oggi ({@code replaced_from}) è l'esercizio che ha
     * preso il posto, con il suo id o il suo nome: entra nel suo storico (Luca, 08/10: <i>«deve metterlo a storico e tenerlo a
     * memoria se in futuro l'utente lo rifacesse»</i>) e mai in quello dell'esercizio che ha sostituito, di cui non porta più né
     * l'id né il nome. Fino al 05/10
     * un esercizio libero si cercava per voce di scheda, e dopo «Sostituisci» la panca inclinata leggeva le sedute
     * della piana. Elenchi mai vuoti: chi chiama mette {@code [""]} ({@code ExerciseHistory}).
     */
    @Query("""
            SELECT new app.myono.dto.LoadSet(s.id, s.startedAt, l.weightKg, l.reps)
            FROM WorkoutSetLog l
              JOIN l.exerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND s.finishedAt IS NOT NULL
              AND l.completed = true
              AND l.weightKg IS NOT NULL
              AND """ + ASKED_EXERCISE + """
            ORDER BY s.startedAt DESC
            """)
    List<app.myono.dto.LoadSet> loadHistoryOfExercises(@Param("userId") UUID userId,
            @Param("catalogIds") java.util.Collection<String> catalogIds,
            @Param("names") java.util.Collection<String> names, Pageable window);

    /**
     * Ogni serie di questi esercizi nelle sedute finite, dalla più recente, con le note scritte sotto l'esercizio: l'andamento
     * che legge il coach (31/10, {@code ExerciseTrends}). Lo stesso esercizio dei record ({@link #loadHistoryOfExercises}),
     * anche le serie non spuntate - una serie lasciata a metà è un fatto dell'andamento - e senza gli esercizi lasciati fuori
     * né quelli alleggeriti per un dolore ({@code pain_eased}), che abbasserebbero un andamento che non è sceso.
     */
    @Query("""
            SELECT new app.myono.dto.TrendSet(s.id, s.startedAt, e.id, e.catalogId, e.exerciseName, e.variant, e.note,
                   l.weightKg,
                   l.reps, l.completed, l.restSeconds, l.plannedRestSeconds)
            FROM WorkoutSetLog l
              JOIN l.exerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND s.finishedAt IS NOT NULL
              AND e.leftOut = false
              AND (e.painEased IS NULL OR e.painEased = false)
              AND """ + ASKED_EXERCISE + """
            ORDER BY s.startedAt DESC, e.id ASC, l.position ASC
            """)
    List<app.myono.dto.TrendSet> trendOfExercises(@Param("userId") UUID userId,
            @Param("catalogIds") java.util.Collection<String> catalogIds,
            @Param("names") java.util.Collection<String> names, Pageable window);

    /** Le note delle ultime sedute finite di una scheda, dalla più recente (31/10): quello che l'atleta ha scritto in fondo. */
    @Query("""
            SELECT s FROM WorkoutSession s
            WHERE s.userId = :userId AND s.planId = :planId AND s.finishedAt IS NOT NULL
              AND s.notes IS NOT NULL AND trim(s.notes) <> ''
            ORDER BY s.startedAt DESC
            """)
    List<app.myono.model.WorkoutSession> notedSessionsOfPlan(@Param("userId") UUID userId,
            @Param("planId") UUID planId, Pageable window);

    /**
     * Il carico più alto per esercizio e per seduta, per tutti gli esercizi di una pagina in una lettura: la seduta in
     * corso e la scheda disegnano una miniatura sotto a ogni esercizio, e una lettura per esercizio è la forma che
     * arriva in produzione e muore all'ottava carta.
     *
     * <p>Lo stesso filtro di {@link #loadHistoryOfExercises}. Il raggruppamento è per colonne e non per la chiave
     * calcolata, che su PostgreSQL chiederebbe l'espressione intera nel {@code GROUP BY}: a chi va ogni punto lo decide
     * {@link app.myono.dto.ExerciseLoadPoint#key()}, e due righe della stessa seduta diventano un punto nel servizio.
     */
    @Query("""
            SELECT new app.myono.dto.ExerciseLoadPoint(e.planExerciseId, e.catalogId, e.exerciseName, e.variant,
                   s.startedAt, max(l.weightKg))
            FROM WorkoutSetLog l
              JOIN l.exerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND s.finishedAt IS NOT NULL
              AND l.completed = true
              AND l.weightKg IS NOT NULL
              AND """ + ASKED_EXERCISE + """
            GROUP BY e.planExerciseId, e.catalogId, e.exerciseName, e.variant, s.startedAt
            ORDER BY s.startedAt DESC
            """)
    List<app.myono.dto.ExerciseLoadPoint> loadTrendOfExercises(@Param("userId") UUID userId,
            @Param("catalogIds") java.util.Collection<String> catalogIds,
            @Param("names") java.util.Collection<String> names, Pageable window);

    /**
     * I carichi delle serie spuntate di questi esercizi, dalla seduta più recente, serie per serie: i chili che la
     * scheda propone quando una riga diventa un esercizio fatto prima (05/10, Luca: «se dovessi inserire nuovamente
     * panca avrei già dei dati»). Lo stesso filtro di {@link #loadHistoryOfExercises}; senza gli zeri, che sono un
     * corpo libero e non un carico da proporre, e senza gli esercizi alleggeriti per un dolore (06/10): i chili di un
     * giorno con il ginocchio dolorante non sono la scheda di nessuno. Un'alternativa scelta per oggi invece conta, per il suo esercizio.
     *
     * <p>L'ordine è completo - la seduta, poi l'id della seduta, la riga, la serie - perché chi legge prende le righe
     * della prima riga della prima seduta: due sedute con lo stesso inizio, senza l'id, si mescolerebbero.
     */
    @Query("""
            SELECT new app.myono.dto.LoggedLoad(s.id, e.id, l.weightKg)
            FROM WorkoutSetLog l
              JOIN l.exerciseLog e
              JOIN e.session s
            WHERE s.userId = :userId
              AND s.finishedAt IS NOT NULL
              AND l.completed = true
              AND l.weightKg > 0
              AND (e.painEased IS NULL OR e.painEased = false)
              AND """ + ASKED_EXERCISE + """
            ORDER BY s.startedAt DESC, s.id, e.position, e.id, l.position
            """)
    List<app.myono.dto.LoggedLoad> lastLoadsOfExercises(@Param("userId") UUID userId,
            @Param("catalogIds") java.util.Collection<String> catalogIds,
            @Param("names") java.util.Collection<String> names, Pageable window);

    /**
     * Il tonnellaggio di una seduta: la somma di ripetizioni x carico sulle serie spuntate.
     *
     * <p><i>«Deve mostrare il tonnellaggio calcolato in base ai carichi, rep e serie concluse e
     * spuntate... al posto di FC media: i palestrati se ne fregano della FC media, tanto è sempre
     * bassa.»</i> Ed è vero: un'ora di bilanciere sta quasi sempre in zona 1, quindi quel numero
     * non distingue una seduta pesante da una leggera — il tonnellaggio sì.
     *
     * <p><b>Solo le serie spuntate</b>: una riga scritta e non fatta è un piano, non un carico
     * sollevato. La regola delle ripetizioni che contano è la stessa della stima delle calorie
     * ({@code WorkoutEnergyEstimate.COUNTED_REPS}), e una prova le tiene uguali.
     *
     * <p><b>Nativa e non JPQL, per via delle ripetizioni.</b> {@code reps} è un
     * {@code VARCHAR(20)}: l'atleta ci scrive «10», ma anche «8-10» o «max», e JPQL non sa
     * guardare una stringa prima di sommarla. {@code substring} prende il numero in testa - il più
     * basso di una forbice «8-10» (S-074) - e dà null su «max», che quindi non entra nel totale
     * invece di farlo esplodere; il filtro sulla forma tiene fuori quello che ha un numero in testa
     * ma non è un numero, come «10x», esattamente come la stima delle calorie. E {@code CAST}
     * invece di {@code ::int}, che in una query nativa Hibernate leggerebbe come un parametro.
     *
     * <p>La proprietà è dentro la query: si passa dalla seduta e dal suo {@code user_id}.
     */
    @Query(value = """
            SELECT COALESCE(SUM(CAST(substring(l.reps from '^[0-9]{1,4}') AS integer) * l.weight_kg
                                * CASE WHEN n.single_limb THEN 2 ELSE 1 END), 0)
              FROM workout_set_logs l
              JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
              JOIN workout_sessions s ON s.id = n.session_id
             WHERE s.id = :sessionId
               AND s.user_id = :userId
               AND l.completed
               AND l.weight_kg IS NOT NULL
               AND l.reps ~ '^[0-9]{1,4}(-[0-9]{1,4})?$'
            """, nativeQuery = true)
    java.math.BigDecimal volumeLifted(@Param("sessionId") UUID sessionId,
            @Param("userId") UUID userId);

    /**
     * The same sum for many sessions at once (16/12, «Attività recenti» with fifteen workouts): one row per session that has
     * a ticked set with a load, {@code [session id, kilos]}; a session without one is not in the answer, and reads as zero.
     */
    @Query(value = """
            SELECT s.id, SUM(CAST(substring(l.reps from '^[0-9]{1,4}') AS integer) * l.weight_kg
                                * CASE WHEN n.single_limb THEN 2 ELSE 1 END)
              FROM workout_set_logs l
              JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
              JOIN workout_sessions s ON s.id = n.session_id
             WHERE s.id IN (:sessionIds)
               AND s.user_id = :userId
               AND l.completed
               AND l.weight_kg IS NOT NULL
               AND l.reps ~ '^[0-9]{1,4}(-[0-9]{1,4})?$'
             GROUP BY s.id
            """, nativeQuery = true)
    List<Object[]> volumesLifted(@Param("sessionIds") java.util.Collection<UUID> sessionIds,
            @Param("userId") UUID userId);

    /**
     * Il trend di un blocco di una scheda a blocchi (09/10): per ogni seduta della stessa scheda, il tempo medio delle
     * ripetute spuntate di quel blocco e la piu' veloce, dalla piu' recente. Lo stesso blocco vuol dire la stessa
     * posizione nella scheda, lo stesso tipo e la stessa misura: una scheda cambiata dopo non mescola un 1000 con un
     * 400. E dentro al blocco solo le ripetute della serie con quella misura (V157): il 2000 in fondo a tre 1000 non
     * entra nella media dei 1000. I blocchi aggiunti in seduta non hanno un posto nella scheda, e restano fuori. Una riga per seduta,
     * calcolata dal database; l'atleta e' nella query.
     *
     * @return per riga: l'inizio della seduta, la media in secondi, la piu' veloce, quante ripetute
     */
    @Query(value = """
            SELECT s.started_at, CAST(ROUND(AVG(r.time_s)) AS integer), MIN(r.time_s), CAST(COUNT(*) AS integer)
              FROM workout_sessions s
              JOIN workout_blocks b ON b.session_id = s.id
              JOIN workout_block_reps r ON r.block_id = b.id
             WHERE s.user_id = :userId AND s.plan_id = :planId
               AND b.position = :position AND b.kind = :kind AND NOT b.added_during_session
               AND b.distance_m = :distanceM AND COALESCE(r.plan_distance_m, b.distance_m) = :distanceM
               AND r.completed AND r.time_s IS NOT NULL
             GROUP BY s.id, s.started_at
             ORDER BY s.started_at DESC
             LIMIT :most
            """, nativeQuery = true)
    List<Object[]> timesOfBlock(@Param("userId") UUID userId, @Param("planId") UUID planId,
            @Param("position") short position, @Param("kind") String kind, @Param("distanceM") int distanceM,
            @Param("most") int most);

    /**
     * Lo stesso, per un blocco a tempo: la distanza media fatta nelle ripetute spuntate e la piu' lunga, in metri.
     */
    @Query(value = """
            SELECT s.started_at, CAST(ROUND(AVG(r.distance_m)) AS integer), MAX(r.distance_m), CAST(COUNT(*) AS integer)
              FROM workout_sessions s
              JOIN workout_blocks b ON b.session_id = s.id
              JOIN workout_block_reps r ON r.block_id = b.id
             WHERE s.user_id = :userId AND s.plan_id = :planId
               AND b.position = :position AND b.kind = :kind AND NOT b.added_during_session
               AND b.duration_s = :durationS AND COALESCE(r.plan_duration_s, b.duration_s) = :durationS
               AND r.completed AND r.distance_m IS NOT NULL
             GROUP BY s.id, s.started_at
             ORDER BY s.started_at DESC
             LIMIT :most
            """, nativeQuery = true)
    List<Object[]> distancesOfBlock(@Param("userId") UUID userId, @Param("planId") UUID planId,
            @Param("position") short position, @Param("kind") String kind, @Param("durationS") int durationS,
            @Param("most") int most);

    /**
     * Quante sedute l'atleta ha avviato da {@code since}, e quante righe portano: gli esercizi e le serie della palestra,
     * i blocchi e le ripetute di una seduta a blocchi. Il tetto di {@code WorkoutStarts} (14/11), contato qui e non in
     * memoria, perché un contatore in memoria riparte da zero a ogni rilascio (S-244).
     *
     * <p>Sulla nascita della riga ({@code created_at}, V104), non sull'inizio: l'inizio si sposta indietro fino a un anno
     * ({@code WorkoutSessionService.moveTo}), e una seduta spostata uscirebbe dal conto. Una seduta cancellata non conta
     * più, ed è giusto: le sue righe non occupano il disco. L'atleta è nella query; l'indice di V231 la regge.
     *
     * @return una riga: le sedute e le righe
     */
    @Query(value = """
            SELECT CAST(COUNT(*) AS bigint),
                   CAST(COALESCE(SUM(
                       (SELECT COUNT(*) FROM workout_exercise_notes n WHERE n.session_id = s.id)
                     + (SELECT COUNT(*) FROM workout_set_logs l
                          JOIN workout_exercise_notes n ON n.id = l.exercise_note_id
                         WHERE n.session_id = s.id)
                     + (SELECT COUNT(*) FROM workout_blocks b WHERE b.session_id = s.id)
                     + (SELECT COUNT(*) FROM workout_block_reps r
                          JOIN workout_blocks b ON b.id = r.block_id
                         WHERE b.session_id = s.id)), 0) AS bigint)
              FROM workout_sessions s
             WHERE s.user_id = :userId AND s.created_at > :since
            """, nativeQuery = true)
    List<Object[]> startedSince(@Param("userId") UUID userId, @Param("since") java.time.Instant since);

    /**
     * La seduta finita di questa scheda nata dopo {@code since}, la più recente: il primo «Salva» di un doppio tocco su
     * «Registra un allenamento» ({@code WorkoutSessionService.recordDone}), che il secondo restituisce invece di scriverne
     * un'altra. Sulla nascita della riga, come {@link #startedSince}; l'atleta è nella query.
     */
    @Query(value = """
            SELECT s.id FROM workout_sessions s
             WHERE s.user_id = :userId AND s.plan_id = :planId AND s.finished_at IS NOT NULL AND s.created_at > :since
             ORDER BY s.created_at DESC LIMIT 1
            """, nativeQuery = true)
    Optional<UUID> doneFromPlanSince(@Param("userId") UUID userId, @Param("planId") UUID planId,
            @Param("since") java.time.Instant since);
}
