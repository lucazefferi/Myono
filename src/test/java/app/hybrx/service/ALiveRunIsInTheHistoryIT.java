package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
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

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.dto.HistoryRow;
import app.hybrx.dto.NewActivity;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.model.Activity;
import app.hybrx.model.SportType;

/**
 * Una corsa salvata dal vivo (lotto 1 dei moduli in esecuzione, 10/10), sul database vero: una seduta finita, un
 * allenamento, una riga dello storico con i km, il tempo in movimento e il passo - quelli dell'orologio quando si unisce -,
 * la corona del record, e la seduta in programma di oggi chiusa.
 *
 * <p>La revisione funzionale del lotto 1 l'aveva trovato: la riga dello storico era quella della seduta, che diceva
 * «Corsa · 47 min» senza km - nello storico, sulla home e nel prompt del coach.
 */
@SpringBootTest
@RequiresDocker
class ALiveRunIsInTheHistoryIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private LiveWorkoutService live;
    @Autowired private TrainingHistoryService history;
    @Autowired private ActivityService activities;
    @Autowired private AthleteClock clock;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private TransactionTemplate transactions;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = ItUsers.insert(jdbc, "live-" + UUID.randomUUID());
    }

    /** 10.020 metri in 50 minuti di movimento, un'ora con le pause, finita cinque minuti fa. */
    private UUID tenKilometres(Instant start) {
        Instant stop = start.plusSeconds(3600);
        LiveWorkoutService.Saved saved = live.save(athlete, new LiveWorkoutService.LiveRun(UUID.randomUUID(),
                SportType.RUNNING, start, stop, 3000, 10_020, 2, Instant.now()), Instant.now(), Locale.ITALIAN);
        assertThat(saved.ok()).isTrue();
        return saved.sessionId();
    }

    private HistoryRow theOnlyRow() {
        List<HistoryRow> rows = history.page(athlete, 0);
        assertThat(rows).as("un allenamento, una riga").hasSize(1);
        return rows.get(0);
    }

    @Test
    @DisplayName("la corsa nello storico: i km, il tempo in movimento, il passo; una seduta e un allenamento soli")
    void theRunIsInTheHistory() {
        Instant start = Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        UUID session = tenKilometres(start);

        HistoryRow row = theOnlyRow();
        assertThat(row.kind()).isEqualTo(HistoryRow.Kind.GYM);
        assertThat(row.id()).isEqualTo(session);
        assertThat(row.sport()).isEqualTo("RUNNING");
        assertThat(row.label()).isEqualTo("Corsa");
        assertThat(row.distanceKm()).isEqualTo(10.02);
        assertThat(row.durationMin()).as("il tempo in movimento, non l'ora con le pause").isEqualTo(50);
        assertThat(row.paceSecondsPerKm()).isBetween(299.0, 300.0);
        assertThat(history.count(athlete)).isEqualTo(1);

        Map<String, Object> stored = jdbc.queryForMap(
                "SELECT distance_m, moving_s, pauses, client_key, finished_at FROM workout_sessions WHERE id = ?", session);
        assertThat(stored.get("distance_m")).isEqualTo(10_020);
        assertThat(stored.get("moving_s")).isEqualTo(3000);
        assertThat(((Number) stored.get("pauses")).intValue()).isEqualTo(2);
        assertThat(stored.get("client_key")).isNotNull();
        assertThat(stored.get("finished_at")).isNotNull();
        Map<String, Object> workout = jdbc.queryForMap(
                "SELECT source, sport_type, distance_m, moving_time_s, duration_s, calories FROM activities WHERE user_id = ?",
                athlete);
        assertThat(workout.get("source")).isEqualTo(Activity.SOURCE_IN_APP);
        assertThat(workout.get("sport_type")).isEqualTo("RUNNING");
        assertThat(((Number) workout.get("moving_time_s")).intValue()).isEqualTo(3000);
        assertThat(((Number) workout.get("duration_s")).intValue()).isEqualTo(3600);
    }

    @Test
    @DisplayName("l'orologio della stessa corsa si unisce: una riga sola, con i suoi metri e il suo battito")
    void theWatchJoinsAndItsNumbersWin() {
        Instant start = Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        tenKilometres(start);

        NewActivity watch = new NewActivity(start.minusSeconds(60), "RUNNING", 3700, 3050, 10_150.0, 158, 181,
                300.5, null, null, null, null, 790, 140.0, "strava-" + UUID.randomUUID(), "strava");
        transactions.executeWithoutResult(status -> {
            UUID id = activities.createWithResult(athlete, watch, "Corsa del mattino").activityId();
            events.publishEvent(new ActivityImportedEvent(athlete, id));
        });

        assertThat(jdbc.queryForObject("SELECT count(*) FROM activities WHERE user_id = ?", Integer.class, athlete))
                .as("un allenamento, non due").isEqualTo(1);
        HistoryRow row = theOnlyRow();
        assertThat(row.distanceKm()).as("i metri dell'orologio").isEqualTo(10.15);
        assertThat(row.sport()).isEqualTo("RUNNING");
        assertThat(jdbc.queryForObject("SELECT avg_hr FROM activities WHERE user_id = ?", Integer.class, athlete))
                .isEqualTo(158);
    }

    /**
     * I numeri di una riga da una fonte sola (scan del lotto 1): l'allenamento quando c'e', tutti; la seduta quando non
     * c'e', con il passo entro l'ora al chilometro di {@code Pace}. Colonna per colonna, un allenamento senza passo - un
     * orologio con un passo che non si salva - prendeva quello della seduta accanto ai metri dell'orologio, e una seduta
     * da sola mostrava un passo di giorni al chilometro.
     */
    @Test
    @DisplayName("una riga prende i numeri da una fonte sola, e un passo oltre l'ora al chilometro non c'e'")
    void oneRowOneSource() {
        Instant start = Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        UUID session = tenKilometres(start);

        jdbc.update("UPDATE activities SET avg_pace_s_km = NULL WHERE user_id = ?", athlete);
        assertThat(theOnlyRow().paceSecondsPerKm()).as("l'allenamento non ha un passo: nemmeno la riga").isNull();

        jdbc.update("DELETE FROM activity_sources WHERE user_id = ?", athlete);
        jdbc.update("DELETE FROM activities WHERE user_id = ?", athlete);
        jdbc.update("UPDATE workout_sessions SET distance_m = 10 WHERE id = ?", session);
        HistoryRow alone = theOnlyRow();
        assertThat(alone.distanceKm()).as("senza l'allenamento, i numeri della seduta").isEqualTo(0.01);
        assertThat(alone.durationMin()).isEqualTo(50);
        assertThat(alone.paceSecondsPerKm()).as("dieci metri in cinquanta minuti non sono un passo").isNull();
    }

    /**
     * Il vincolo di V158 (scan del lotto 1): il tempo in movimento, le pause e la chiave del telefono stanno insieme. Prima
     * una seduta dal vivo senza pause entrava, e una seduta qualunque poteva avere una chiave.
     */
    @Test
    @DisplayName("il database tiene insieme tempo in movimento, pause e chiave di una corsa dal vivo")
    void theDatabaseKeepsTheRunWhole() {
        UUID session = tenKilometres(Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS));

        for (String broken : List.of("pauses = NULL", "client_key = NULL", "moving_s = NULL, distance_m = NULL")) {
            assertThatThrownBy(() -> jdbc.update("UPDATE workout_sessions SET " + broken + " WHERE id = ?", session))
                    .as(broken).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                    .hasMessageContaining("chk_workout_sessions_live");
        }
    }

    @Test
    @DisplayName("la corsa dal vivo piu' veloce sui 10 km ha la corona, sulla riga della seduta")
    void aRecordRunCarriesTheCrown() {
        NewActivity slower = new NewActivity(Instant.now().minus(7, ChronoUnit.DAYS), "RUNNING", 3500, 3400, 10_000.0,
                150, 170, 340.0, null, null, null, null, 700, 120.0, "strava-" + UUID.randomUUID(), "strava");
        transactions.executeWithoutResult(status -> activities.createWithResult(athlete, slower, "Lenta"));
        UUID session = tenKilometres(Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS));

        HistoryRow live = history.page(athlete, 0).stream().filter(row -> row.id().equals(session)).findFirst()
                .orElseThrow();
        assertThat(live.personalBest()).isEqualTo("10k");
    }

    @Test
    @DisplayName("la seduta in programma di oggi, una corsa, e' fatta")
    void todaysPlannedRunIsDone() {
        Instant start = Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LocalDate day = start.atZone(clock.zoneOf(athlete)).toLocalDate();
        UUID planned = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', ?)",
                planned, athlete, Date.valueOf(day));

        tenKilometres(start);

        assertThat(jdbc.queryForObject("SELECT done_activity_id FROM planned_sessions WHERE id = ?", UUID.class, planned))
                .isEqualTo(jdbc.queryForObject("SELECT id FROM activities WHERE user_id = ?", UUID.class, athlete));
    }
}
