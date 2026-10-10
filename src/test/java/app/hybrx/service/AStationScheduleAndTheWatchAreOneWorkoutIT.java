package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.NewActivity;
import app.hybrx.dto.WorkoutBlockLogView;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.model.Activity;

/**
 * Una scheda Hyrox fatta con «Esegui» e l'orologio che l'ha registrata con un altro nome sono un allenamento solo, con
 * lo sport e il nome della scheda (10/10).
 *
 * <p>Luca: <i>«abbiamo già crossfit quindi deve collegarsi con quello lo fa?»</i> - no: nessun telefono conosce un Hyrox o
 * un CrossFit, l'orologio arrivava come palestra, allenamento o corsa, e la fusione voleva lo stesso sport. Due
 * allenamenti nello storico, calorie e fatica contate due volte. Qui sul database vero, nei due ordini, con la seduta in
 * programma che segue lo sport, e con la sincronizzazione del telefono che non rimette il suo sport sopra quello della
 * scheda.
 */
@SpringBootTest
@RequiresDocker
class AStationScheduleAndTheWatchAreOneWorkoutIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionService workouts;
    @Autowired private ActivityService activities;
    @Autowired private AthleteClock clock;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private TransactionTemplate transactions;

    private UUID athlete;
    private UUID plan;

    @BeforeEach
    void aHyroxSchedule() {
        athlete = ItUsers.insert(jdbc, "hyrox-" + UUID.randomUUID());
        plan = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name, sport) VALUES (?, ?, 'Hyrox simulazione', 'HYROX')",
                plan, athlete);
        UUID block = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plan_blocks (id, user_id, plan_id, position, kind) VALUES (?, ?, ?, 1, 'WORK')",
                block, athlete, plan);
        jdbc.update("""
                INSERT INTO training_plan_block_sets (id, user_id, block_id, position, distance_m)
                VALUES (gen_random_uuid(), ?, ?, 1, 1000)
                """, athlete, block);
    }

    /** La seduta: il chilometro spuntato, iniziata cinquanta minuti fa, chiusa con «Termina». */
    private void runAndFinish(Instant startedAt) {
        UUID session = workouts.start(athlete, plan).sessionId();
        WorkoutBlockLogView run = workouts.find(athlete, session).orElseThrow().blocks().get(0);
        var rep = run.reps().get(0);
        workouts.saveBlock(athlete, session, run.id(), Map.of("time-" + rep.id(), "4:30"), rep.id(), false);
        jdbc.update("UPDATE workout_sessions SET started_at = ? WHERE id = ?", Timestamp.from(startedAt), session);
        workouts.finish(athlete, session);
    }

    /** L'orologio, acceso dieci minuti prima di «Esegui» e fermato con «Termina», con il nome che gli dà il dispositivo. */
    private void theWatch(Instant startedAt, String sport, Double metres) {
        NewActivity watch = new NewActivity(startedAt.minus(10, ChronoUnit.MINUTES), sport, 3600, 3550, metres, 152,
                181, null, null, null, null, null, 760, 130.0, "sha-" + UUID.randomUUID(), Activity.SOURCE_FIT_UPLOAD);
        transactions.executeWithoutResult(status -> {
            UUID id = activities.createWithResult(athlete, watch, "Allenamento").activityId();
            events.publishEvent(new ActivityImportedEvent(athlete, id));
        });
    }

    private Map<String, Object> theWorkout() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athlete))
                .as("un allenamento, non due").isEqualTo(1);
        return jdbc.queryForMap("""
                SELECT id, source, sport_type, title, distance_m, duration_s, avg_hr, calories FROM activities
                 WHERE user_id = ?""", athlete);
    }

    @Test
    @DisplayName("«Termina» e poi l'orologio come corsa: un Hyrox solo, con il battito dell'orologio e i metri della scheda")
    void theWatchAsARunJoinsTheHyrox() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        runAndFinish(start);

        theWatch(start, "RUNNING", 9500.0);

        Map<String, Object> hyrox = theWorkout();
        assertThat(hyrox.get("source")).isEqualTo(Activity.SOURCE_IN_APP);
        assertThat(hyrox.get("sport_type")).isEqualTo("HYROX");
        assertThat(((Number) hyrox.get("avg_hr")).intValue()).isEqualTo(152);
        assertThat(((Number) hyrox.get("calories")).intValue()).as("misurato batte stimato").isEqualTo(760);
        assertThat(((Number) hyrox.get("distance_m")).intValue()).as("i metri della scheda, non del GPS al chiuso")
                .isEqualTo(1000);
    }

    @Test
    @DisplayName("l'orologio prima, come allenamento generico, e poi «Termina»: Hyrox, il nome della scheda, la seduta chiusa")
    void theHyroxJoinsTheWatchAndClosesItsSession() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LocalDate day = start.atZone(clock.zoneOf(athlete)).toLocalDate();
        UUID planned = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'HYROX', ?)",
                planned, athlete, Date.valueOf(day));

        theWatch(start, "TRAINING", null);
        assertThat(jdbc.queryForObject("SELECT done_activity_id FROM planned_sessions WHERE id = ?", UUID.class, planned))
                .as("un allenamento generico non chiude un Hyrox").isNull();
        runAndFinish(start);

        Map<String, Object> hyrox = theWorkout();
        assertThat(hyrox.get("source")).as("la riga resta dell'orologio").isEqualTo(Activity.SOURCE_FIT_UPLOAD);
        assertThat(hyrox.get("sport_type")).isEqualTo("HYROX");
        assertThat(hyrox.get("title")).isEqualTo("Hyrox simulazione");
        assertThat(jdbc.queryForObject("SELECT done_activity_id FROM planned_sessions WHERE id = ?", UUID.class, planned))
                .as("diventato Hyrox, chiude l'Hyrox in programma").isEqualTo(hyrox.get("id"));
    }

    /**
     * La regola dei due gesti sulla stessa riga ({@code @DynamicUpdate} su {@code Activity}): il telefono riempie un buco
     * dell'allenamento che aveva letto prima che la scheda gli desse il suo sport, e chiude dopo. Riscritta intera, la
     * riga tornava palestra.
     */
    @Test
    @DisplayName("il telefono che riempie un buco mentre la scheda si unisce non rimette il suo sport")
    void thePhoneDoesNotPutItsSportBack() throws Exception {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        String id = "hc-" + UUID.randomUUID();
        NewActivity phone = new NewActivity(start.minus(10, ChronoUnit.MINUTES), "STRENGTH", 3600, 3550, null, 152, 181,
                null, null, null, null, null, 760, 130.0, id, "HEALTH_CONNECT");
        activities.createWithResult(athlete, phone, null);
        var known = activities.alreadyObserved(athlete, "HEALTH_CONNECT", List.of(id)).get(id);
        NewActivity again = new NewActivity(phone.startTime(), "STRENGTH", 3600, 3550, null, 152, 181, null, 210, 480,
                null, null, 760, 130.0, id, "HEALTH_CONNECT");

        CountDownLatch phoneRead = new CountDownLatch(1);
        CountDownLatch schedaJoined = new CountDownLatch(1);
        ExecutorService sync = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> filled = sync.submit(() -> transactions.execute(status -> {
                boolean changed = activities.fillGaps(athlete, known, again);
                phoneRead.countDown();
                await(schedaJoined);
                return changed;
            }));
            await(phoneRead);
            runAndFinish(start);
            schedaJoined.countDown();
            assertThat(filled.get(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            sync.shutdownNow();
        }

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT sport_type, avg_power_w FROM activities WHERE user_id = ?", athlete);
        assertThat(row.get("sport_type")).isEqualTo("HYROX");
        assertThat(((Number) row.get("avg_power_w")).intValue()).as("e il buco riempito").isEqualTo(210);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
