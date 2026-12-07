package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.ActivityLap;
import app.myono.dto.NewActivity;
import app.myono.dto.WorkoutBlockLogView;
import app.myono.event.ActivityImportedEvent;
import app.myono.model.Activity;

/**
 * Una corsa a blocchi chiusa con «Termina» e la stessa corsa dall'orologio sono un allenamento solo (09/10).
 *
 * <p>Il difetto: «Termina» scrive i metri delle ripetute spuntate (6 × 1000 sono 6 km), l'orologio anche il riscaldamento
 * e i recuperi corsi (9,5 km), e la fusione dei doppioni rifiutava due distanze che differiscono di piu' del 15%: due
 * corse nello storico, il doppio dei chilometri nella settimana. Luca: <i>«se uno utilizza l'app per registrare anche le
 * ripetute e poi arriva un allenamento dello stesso sport con un arco di tempo simile automaticamente li collega»</i>. E
 * vincono i numeri misurati dall'orologio, non la stima della seduta. E i giri dell'orologio riempiono le ripetute che
 * l'atleta non aveva scritto, in qualunque ordine arrivino (WatchLaps, V156).
 */
@SpringBootTest
@RequiresDocker
class ABlockWorkoutAndTheWatchAreOneWorkoutIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionService workouts;
    @Autowired private ActivityService activities;
    @Autowired private AthleteClock clock;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private TransactionTemplate transactions;
    @Autowired private app.myono.repository.ActivityLapRepository laps;
    @Autowired private WatchLaps watchLaps;

    private UUID athlete;
    private UUID plan;

    @BeforeEach
    void aRunningSchedule() {
        athlete = ItUsers.insert(jdbc, "watch-" + UUID.randomUUID());
        plan = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name, sport) VALUES (?, ?, 'Ripetute', 'RUNNING')",
                plan, athlete);
        UUID block = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plan_blocks (id, user_id, plan_id, position, kind) VALUES (?, ?, ?, 1, 'WORK')",
                block, athlete, plan);
        // Sei serie da mille a 4:30, con il recupero dopo tutte tranne l'ultima (V157).
        jdbc.update("""
                INSERT INTO training_plan_block_sets (id, user_id, block_id, position, distance_m, target, recovery_s)
                SELECT gen_random_uuid(), ?, ?, n, 1000, '4:30/km', CASE WHEN n < 6 THEN 90 END
                  FROM generate_series(1, 6) AS n
                """, athlete, block);
    }

    /** La seduta del tracker: sei mille spuntati, iniziata cinquanta minuti fa, chiusa con «Termina». */
    private UUID runAndFinish(Instant startedAt) {
        UUID session = workouts.start(athlete, plan).sessionId();
        WorkoutBlockLogView repeats = workouts.find(athlete, session).orElseThrow().blocks().get(0);
        for (var rep : repeats.reps()) {
            workouts.saveBlock(athlete, session, repeats.id(), Map.of("time-" + rep.id(), "4:30"), rep.id(), false);
        }
        jdbc.update("UPDATE workout_sessions SET started_at = ? WHERE id = ?", Timestamp.from(startedAt), session);
        workouts.finish(athlete, session);
        return session;
    }

    /** L'orologio: la stessa corsa, tre minuti dopo, 9,5 km con riscaldamento e recuperi, il battito misurato. */
    private UUID theWatch(Instant startedAt) {
        NewActivity watch = new NewActivity(startedAt.plus(3, ChronoUnit.MINUTES), "RUNNING", 2900, 2850, 9500.0, 152,
                181, 300.0, null, null, 168, 40.0, 720, 85.0, "sha-" + UUID.randomUUID(), Activity.SOURCE_FIT_UPLOAD);
        // Come FitImportService: l'evento anche quando si e' unita a una riga che c'era.
        return transactions.execute(status -> {
            UUID id = activities.createWithResult(athlete, watch, "Corsa del venerdi").activityId();
            events.publishEvent(new ActivityImportedEvent(athlete, id));
            return id;
        });
    }

    private int rows() {
        return jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athlete);
    }

    @Test
    @DisplayName("«Termina» e poi l'orologio: una corsa sola, con i chilometri e il battito dell'orologio")
    void theWatchJoinsTheSession() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        runAndFinish(start);
        assertThat(rows()).isEqualTo(1);

        theWatch(start);

        assertThat(rows()).as("una corsa, non due").isEqualTo(1);
        Map<String, Object> run = jdbc.queryForMap("""
                SELECT source, distance_m, duration_s, avg_hr, avg_pace_s_km, training_load FROM activities
                 WHERE user_id = ?""", athlete);
        assertThat(run.get("source")).as("la riga della seduta resta: e' il collegamento alle ripetute")
                .isEqualTo(Activity.SOURCE_IN_APP);
        assertThat(((Number) run.get("distance_m")).intValue()).as("misurato batte stimato").isEqualTo(9500);
        assertThat(((Number) run.get("duration_s")).intValue()).isEqualTo(2900);
        assertThat(((Number) run.get("avg_hr")).intValue()).isEqualTo(152);
        assertThat(((Number) run.get("avg_pace_s_km")).intValue()).isEqualTo(300);
        assertThat(((Number) run.get("training_load")).intValue()).isEqualTo(85);
    }

    @Test
    @DisplayName("prima l'orologio e poi «Termina»: una corsa sola, e i numeri dell'orologio restano")
    void theSessionJoinsTheWatch() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        theWatch(start);
        runAndFinish(start);

        assertThat(rows()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT distance_m FROM activities WHERE user_id = ?", Number.class, athlete)
                .intValue()).isEqualTo(9500);
    }

    /**
     * Due corse in programma oggi. Fino al 05/12 l'allenamento ne chiudeva una e l'orologio unito non doveva chiudere l'altra;
     * dal 05/12 (DECISIONI 2026-12-05 (1), Luca: «Corsa normale chiude qualsiasi seduta di corsa») la corsa le chiude tutte e
     * due. Quello che resta da tenere è che l'orologio unito non diventi un secondo allenamento: le due sedute sono chiuse
     * dalla stessa corsa.
     */
    @Test
    @DisplayName("due corse in programma oggi: la corsa le chiude tutte e due, e l'orologio unito non fa un secondo allenamento")
    void oneWorkoutClosesEveryRunOfTheDay() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LocalDate day = start.atZone(clock.zoneOf(athlete)).toLocalDate();
        for (int i = 0; i < 2; i++) {
            jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', ?)",
                    UUID.randomUUID(), athlete, Date.valueOf(day));
        }
        runAndFinish(start);
        theWatch(start);

        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE user_id = ? AND done_activity_id IS NOT NULL""",
                Integer.class, athlete)).as("la corsa chiude ogni seduta di corsa del giorno (05/12)").isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT count(DISTINCT done_activity_id) FROM planned_sessions WHERE user_id = ?""",
                Integer.class, athlete)).as("chiuse dalla stessa corsa").isEqualTo(1);
        assertThat(rows()).as("una corsa, non due").isEqualTo(1);
    }

    /** Riscaldamento di 2 km, sei mille con il recupero corso dopo ognuno: il tasto giro premuto a ogni cambio. */
    private static java.util.List<ActivityLap> lapByLap() {
        java.util.List<ActivityLap> out = new java.util.ArrayList<>();
        out.add(new ActivityLap(1, 721.4, 2003.0));
        int[] times = {266, 270, 268, 279, 267, 265};
        int index = 2;
        for (int i = 0; i < times.length; i++) {
            out.add(new ActivityLap(index++, times[i] + 0.3, 1004.0));
            if (i < times.length - 1) {
                out.add(new ActivityLap(index++, 92, 310.0));
            }
        }
        return out;
    }

    /** La seduta con due ripetute scritte a mano e spuntate, le altre vuote, chiusa con «Termina». */
    private UUID twoWrittenAndFinish(Instant startedAt) {
        UUID session = workouts.start(athlete, plan).sessionId();
        WorkoutBlockLogView repeats = workouts.find(athlete, session).orElseThrow().blocks().get(0);
        for (int i = 0; i < 2; i++) {
            var rep = repeats.reps().get(i);
            workouts.saveBlock(athlete, session, repeats.id(), Map.of("time-" + rep.id(), "4:31"), rep.id(), false);
        }
        jdbc.update("UPDATE workout_sessions SET started_at = ? WHERE id = ?", Timestamp.from(startedAt), session);
        workouts.finish(athlete, session);
        return session;
    }

    /** L'orologio con i suoi giri, come FitImportService: i giri scritti prima dell'evento. */
    private void theWatchWithItsLaps(Instant startedAt) {
        NewActivity watch = new NewActivity(startedAt.plus(3, ChronoUnit.MINUTES), "RUNNING", 2900, 2850, 9500.0, 152,
                181, 300.0, null, null, 168, 40.0, 720, 85.0, "sha-" + UUID.randomUUID(), Activity.SOURCE_FIT_UPLOAD);
        transactions.executeWithoutResult(status -> {
            UUID id = activities.createWithResult(athlete, watch, "Corsa del venerdi").activityId();
            laps.writeIfNone(athlete, id, Activity.SOURCE_FIT_UPLOAD, lapByLap());
            events.publishEvent(new ActivityImportedEvent(athlete, id));
        });
    }

    private void theLapsFilledTheRest(UUID session) {
        WorkoutBlockLogView block = workouts.find(athlete, session).orElseThrow().blocks().get(0);
        assertThat(block.reps()).extracting(app.myono.dto.WorkoutBlockRepView::timeS)
                .as("le due scritte restano, le altre dai giri").containsExactly(271, 271, 268, 279, 267, 265);
        assertThat(block.reps()).extracting(app.myono.dto.WorkoutBlockRepView::lap)
                .containsExactly(null, null, 6, 8, 10, 12);
        assertThat(block.reps()).allMatch(app.myono.dto.WorkoutBlockRepView::completed);
        assertThat(block.reps().get(2).recoveryS()).isEqualTo(92);
    }

    @Test
    @DisplayName("«Termina» e poi l'orologio con i giri: i giri riempiono le ripetute non scritte, e la carta lo dice")
    void theLapsFillAfterFinish() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        UUID session = twoWrittenAndFinish(start);
        theWatchWithItsLaps(start);

        theLapsFilledTheRest(session);
        var card = watchLaps.card(athlete, workouts.find(athlete, session).orElseThrow()).orElseThrow();
        assertThat(card.source()).isEqualTo(Activity.SOURCE_FIT_UPLOAD);
        assertThat(card.filled()).isEqualTo(4);
        assertThat(card.measured()).isEqualTo(6);
        assertThat(card.onPace()).as("la quarta a 4:39, nove secondi sopra il 4:30").isEqualTo(5);
        assertThat(card.km()).isEqualByComparingTo("9.5");
    }

    @Test
    @DisplayName("prima l'orologio con i giri, poi «Termina»: la seduta che si unisce prende i giri")
    void theLapsFillOnFinish() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        theWatchWithItsLaps(start);
        UUID session = twoWrittenAndFinish(start);

        theLapsFilledTheRest(session);
    }

    @Test
    @DisplayName("dall'orologio: i giri arrivano dopo l'allenamento, e l'evento dei giri riempie la seduta")
    void theLapsFillWhenTheyArriveLate() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        UUID session = twoWrittenAndFinish(start);
        NewActivity fromTheWatch = new NewActivity(start.plus(2, ChronoUnit.MINUTES), "RUNNING", 2900, 2850, 9500.0, 150,
                180, 300.0, null, null, 168, 40.0, 700, 80.0, "123456", "WATCH");
        UUID id = transactions.execute(status -> {
            UUID created = activities.createWithResult(athlete, fromTheWatch, "Ripetute").activityId();
            events.publishEvent(new ActivityImportedEvent(athlete, created));
            return created;
        });
        assertThat(workouts.find(athlete, session).orElseThrow().blocks().get(0).reps().get(2).timeS())
                .as("senza giri, niente").isNull();

        transactions.executeWithoutResult(status -> {
            laps.writeIfNone(athlete, id, "WATCH", lapByLap());
            events.publishEvent(new app.myono.event.ActivityLapsWritten(athlete, id));
        });
        theLapsFilledTheRest(session);
    }
}
