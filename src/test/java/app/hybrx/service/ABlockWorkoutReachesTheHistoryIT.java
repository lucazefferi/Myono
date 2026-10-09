package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.BlockTrendView;
import app.hybrx.dto.HistoryRow;
import app.hybrx.dto.WorkoutBlockLogView;
import app.hybrx.dto.WorkoutSessionView;
import app.hybrx.dto.WorkoutStart;
import app.hybrx.repository.TrainingHistoryRepository;
import app.hybrx.repository.WorkoutSessionRepository;

/**
 * «Esegui scheda» su una scheda di corsa, da capo a fondo su PostgreSQL (09/10, V154): la seduta nasce con i blocchi
 * della scheda e una riga per ripetuta, le righe si scrivono e si spuntano, un valore illeggibile non scrive niente, e
 * «Termina» la porta nello storico come una corsa - lo sport, i metri delle ripetute spuntate - e non come palestra.
 * E la seduta dimenticata aperta si chiude guardando le ripetute, come guarda le serie. E «Trend tempi» e il coach del
 * blocco leggono le sedute prima, sullo stesso blocco della stessa scheda (09/10).
 */
@SpringBootTest
@RequiresDocker
class ABlockWorkoutReachesTheHistoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionService workouts;
    @Autowired private TrainingHistoryRepository history;
    @Autowired private WorkoutSessionRepository sessions;
    @Autowired private GymCoachService coach;

    private UUID athlete;
    private UUID plan;

    @BeforeEach
    void aRunningSchedule() {
        athlete = ItUsers.insert(jdbc, "blocks-" + UUID.randomUUID());
        plan = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name, sport) VALUES (?, ?, 'Ripetute', 'RUNNING')",
                plan, athlete);
        jdbc.update("""
                INSERT INTO training_plan_blocks (id, user_id, plan_id, position, kind, repeats, distance_m, target,
                                                  recovery_s)
                VALUES (?, ?, ?, 1, 'WORK', 3, 1000, '4:30/km', 90)
                """, UUID.randomUUID(), athlete, plan);
        jdbc.update("""
                INSERT INTO training_plan_blocks (id, user_id, plan_id, position, kind, repeats, duration_s)
                VALUES (?, ?, ?, 2, 'COOLDOWN', 1, 600)
                """, UUID.randomUUID(), athlete, plan);
    }

    @Test
    @DisplayName("dalla scheda alle righe, dalle righe allo storico: una corsa con i suoi metri")
    void fromTheScheduleToTheHistory() {
        WorkoutStart start = workouts.start(athlete, plan);
        assertThat(start.started()).isTrue();
        WorkoutSessionView open = workouts.find(athlete, start.sessionId()).orElseThrow();
        assertThat(open.usesBlocks()).isTrue();
        assertThat(open.blocks()).hasSize(2);
        WorkoutBlockLogView repeats = open.blocks().get(0);
        WorkoutBlockLogView cooldown = open.blocks().get(1);
        assertThat(repeats.reps()).as("tre ripetute, tre righe").hasSize(3);
        assertThat(repeats.distanceM()).isEqualTo(1000);
        assertThat(repeats.target()).isEqualTo("4:30/km");

        UUID first = repeats.reps().get(0).id();
        UUID second = repeats.reps().get(1).id();
        UUID third = repeats.reps().get(2).id();
        assertThat(workouts.saveBlock(athlete, start.sessionId(), repeats.id(),
                Map.of("time-" + first, "4:27", "rec-" + first, "1:30"), first, false)).contains("");
        assertThat(workouts.saveBlock(athlete, start.sessionId(), repeats.id(),
                Map.of("time-" + second, "4:31"), second, false)).contains("");
        assertThat(workouts.saveBlock(athlete, start.sessionId(), repeats.id(),
                Map.of("time-" + third, "quattro"), third, false))
                .as("un tempo che non si legge rifiuta tutto").contains("plan.blocks.error.duration");
        UUID last = cooldown.reps().get(0).id();
        assertThat(workouts.saveBlock(athlete, start.sessionId(), cooldown.id(),
                Map.of("time-" + last, "10:00", "dist-" + last, "1,6"), last, false)).contains("");

        WorkoutSessionView written = workouts.find(athlete, start.sessionId()).orElseThrow();
        assertThat(written.blocks().get(0).reps().get(0).timeS()).isEqualTo(267);
        assertThat(written.blocks().get(0).reps().get(0).recoveryS()).isEqualTo(90);
        assertThat(written.blocks().get(0).reps().get(2).completed()).as("il rifiuto non spunta").isFalse();
        assertThat(written.blocks().get(0).reps().get(2).timeS()).isNull();
        assertThat(written.blocks().get(1).reps().get(0).distanceM()).isEqualTo(1600);
        assertThat(written.completedSets()).isEqualTo(3);
        assertThat(written.totalSets()).isEqualTo(4);

        workouts.finish(athlete, start.sessionId());

        Map<String, Object> activity = jdbc.queryForMap("""
                SELECT sport_type, distance_m FROM activities WHERE user_id = ? AND source = 'IN_APP'
                """, athlete);
        assertThat(activity.get("sport_type")).as("una corsa, non palestra").isEqualTo("RUNNING");
        assertThat(((Number) activity.get("distance_m")).intValue()).as("due ripetute e il defaticamento")
                .isEqualTo(3600);

        HistoryRow row = history.findPage(athlete, 10, 0).get(0);
        assertThat(row.isSession()).isTrue();
        assertThat(row.isGym()).isFalse();
        assertThat(row.sport()).isEqualTo("RUNNING");
        assertThat(row.distanceKm()).isEqualTo(3.6);
        assertThat(row.href()).isEqualTo("/sessions/" + start.sessionId());
    }

    @Test
    @DisplayName("la seduta dimenticata aperta si legge dalle ripetute: una spunta recente la tiene aperta")
    void theForgottenSweepReadsTheRepeats() {
        UUID session = workouts.start(athlete, plan).sessionId();
        WorkoutBlockLogView repeats = workouts.find(athlete, session).orElseThrow().blocks().get(0);
        UUID first = repeats.reps().get(0).id();
        workouts.saveBlock(athlete, session, repeats.id(), Map.of(), first, false);
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        jdbc.update("UPDATE workout_sessions SET started_at = ? WHERE id = ?",
                Timestamp.from(now.minus(5, ChronoUnit.HOURS)), session);
        Instant idleSince = now.minus(2, ChronoUnit.HOURS);

        assertThat(sessions.findForgotten(idleSince, PageRequest.of(0, 50)))
                .as("ripetuta spuntata adesso: non e' dimenticata")
                .noneMatch(forgotten -> forgotten.id().equals(session));

        jdbc.update("UPDATE workout_block_reps SET completed_at = ? WHERE id = ?",
                Timestamp.from(now.minus(3, ChronoUnit.HOURS)), first);
        assertThat(sessions.findForgotten(idleSince, PageRequest.of(0, 50)))
                .anyMatch(forgotten -> forgotten.id().equals(session));
    }

    /** Una seduta della scheda, con i tempi delle ripetute spuntate e il defaticamento, iniziata quel giorno. */
    private UUID aSession(Instant startedAt, String cooldownKm, boolean finish, String... times) {
        UUID session = workouts.start(athlete, plan).sessionId();
        WorkoutSessionView open = workouts.find(athlete, session).orElseThrow();
        WorkoutBlockLogView repeats = open.blocks().get(0);
        for (int i = 0; i < times.length; i++) {
            UUID rep = repeats.reps().get(i).id();
            workouts.saveBlock(athlete, session, repeats.id(), Map.of("time-" + rep, times[i]), rep, false);
        }
        if (cooldownKm != null) {
            WorkoutBlockLogView cooldown = open.blocks().get(1);
            UUID rep = cooldown.reps().get(0).id();
            workouts.saveBlock(athlete, session, cooldown.id(), Map.of("dist-" + rep, cooldownKm), rep, false);
        }
        jdbc.update("UPDATE workout_sessions SET started_at = ? WHERE id = ?", Timestamp.from(startedAt), session);
        if (finish) {
            workouts.finish(athlete, session);
        }
        return session;
    }

    @Test
    @DisplayName("il trend del blocco: una riga per seduta, la media e la piu' veloce, e solo lo stesso blocco")
    void theTrendOfABlock() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        aSession(now.minus(8, ChronoUnit.DAYS), "1,5", true, "4:40", "4:36", "4:38");
        aSession(now.minus(1, ChronoUnit.DAYS), "1,7", true, "4:30", "4:28");
        UUID today = aSession(now.minus(10, ChronoUnit.MINUTES), null, false, "4:29");
        WorkoutSessionView open = workouts.find(athlete, today).orElseThrow();

        BlockTrendView times = workouts.blockTrend(athlete, today, open.blocks().get(0).id()).orElseThrow();
        assertThat(times.metric()).isEqualTo(BlockTrendView.Metric.TIME);
        assertThat(times.sessions()).as("tre sedute, dalla prima").extracting(BlockTrendView.Session::value)
                .containsExactly(278, 269, 269);
        assertThat(times.first().best()).isEqualTo(276);
        assertThat(times.first().reps()).isEqualTo(3);
        assertThat(times.isBetter()).isTrue();

        BlockTrendView distances = workouts.blockTrend(athlete, today, open.blocks().get(1).id()).orElseThrow();
        assertThat(distances.metric()).as("un blocco a tempo si confronta sulla distanza")
                .isEqualTo(BlockTrendView.Metric.DISTANCE);
        assertThat(distances.sessions()).extracting(BlockTrendView.Session::value).containsExactly(1500, 1700);

        UUID other = ItUsers.insert(jdbc, "blocks-other-" + UUID.randomUUID());
        assertThat(workouts.blockTrend(other, today, open.blocks().get(0).id()))
                .as("la seduta di un altro non si legge").isEmpty();

        UUID added = workouts.addBlock(athlete, today).orElseThrow();
        assertThat(workouts.blockTrend(athlete, today, added).orElseThrow().hasTrend())
                .as("un blocco aggiunto in seduta non ha un posto nella scheda").isFalse();
    }

    @Test
    @DisplayName("il coach del blocco: la volta prima e' la seduta piu' recente prima di questa, con la differenza")
    void theCoachReadsTheLastTime() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        aSession(now.minus(8, ChronoUnit.DAYS), null, true, "4:40", "4:36", "4:38");
        aSession(now.minus(1, ChronoUnit.DAYS), null, true, "4:30", "4:28");
        UUID today = aSession(now.minus(10, ChronoUnit.MINUTES), null, false, "4:25", "4:27");
        WorkoutBlockLogView block = workouts.find(athlete, today).orElseThrow().blocks().get(0);

        String context = coach.blockContext(sessions.findByIdAndUserId(today, athlete).orElseThrow(), block);
        assertThat(context).contains("average 4:29 per repeat; today's average 4:26 (-0:03, faster)")
                .contains("Repeats done: 2 of 3");

        // Le altre sedute spostate dopo questa: nessuna viene prima, ed e' la prima volta.
        jdbc.update("UPDATE workout_sessions SET started_at = ? WHERE user_id = ? AND id <> ?",
                Timestamp.from(now.plus(1, ChronoUnit.DAYS)), athlete, today);
        assertThat(coach.blockContext(sessions.findByIdAndUserId(today, athlete).orElseThrow(), block))
                .contains("FIRST TIME on this block in this schedule");
    }
}
