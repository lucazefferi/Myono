package app.myono.service;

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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.HistoryRow;
import app.myono.dto.NewActivity;
import app.myono.dto.PlannedSessionView;
import app.myono.event.ActivityImportedEvent;
import app.myono.model.Activity;
import app.myono.model.SportType;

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
                SportType.RUNNING, start, stop, 3000, 10_020, 2, Instant.now(), false), Instant.now(), Locale.ITALIAN);
        assertThat(saved.ok()).isTrue();
        return saved.sessionId();
    }

    private HistoryRow theOnlyRow() {
        List<HistoryRow> rows = history.page(athlete, 0, null);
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

    /**
     * <b>Lo storico dice le calorie</b> (15/11, Luca: <i>«La pagina cosa hai fatto, la registrazione dal vivo, lo storico,
     * sì, fagli mostrare le calorie»</i>): una seduta fatta qui le prende dall'allenamento che ha scritto, un'attività
     * dalla sua riga. Senza peso nel profilo una seduta non ne ha, e la riga non ne inventa.
     */
    @Test
    @DisplayName("lo storico porta le calorie: della seduta dal vivo, dall'allenamento che ha scritto; di un'attività, le sue")
    void theHistoryCarriesTheCalories() {
        jdbc.update("UPDATE users SET weight_kg = 74, height_cm = 178, birth_date = DATE '1991-02-03', sex = 'male' WHERE id = ?",
                athlete);
        Instant start = Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        UUID session = tenKilometres(start);
        UUID byHand = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, title, duration_s, calories)
                VALUES (?, ?, 'MANUAL', ?, ?, 'OTHER', 'Motocross', 5400, 841)
                """, byHand, athlete, byHand.toString(), java.sql.Timestamp.from(start.minus(1, ChronoUnit.DAYS)));

        Integer written = jdbc.queryForObject("SELECT calories FROM activities WHERE user_id = ? AND source = 'IN_APP'",
                Integer.class, athlete);
        assertThat(written).as("la corsa dal vivo ha le sue calorie").isPositive();
        List<HistoryRow> rows = history.page(athlete, 0, null);
        assertThat(rows).filteredOn(row -> row.id().equals(session)).singleElement()
                .extracting(HistoryRow::calories).isEqualTo(written);
        assertThat(rows).filteredOn(row -> row.id().equals(byHand)).singleElement()
                .extracting(HistoryRow::calories).isEqualTo(841);
    }

    @Test
    @DisplayName("l'orologio della stessa corsa si unisce: una riga sola, con i suoi metri e il suo battito")
    void theWatchJoinsAndItsNumbersWin() {
        Instant start = Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        tenKilometres(start);

        NewActivity watch = new NewActivity(start.minusSeconds(60), "RUNNING", 3700, 3050, 10_150.0, 158, 181,
                300.5, null, null, null, null, 790, 140.0, "watch-" + UUID.randomUUID(), "watch");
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
        // V159: km scritti a mano vuol dire che ci sono dei km.
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE workout_sessions SET distance_typed = true, distance_m = NULL WHERE id = ?", session))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .hasMessageContaining("chk_workout_sessions_typed");
    }

    @Test
    @DisplayName("la corsa dal vivo piu' veloce sui 10 km ha la corona, sulla riga della seduta")
    void aRecordRunCarriesTheCrown() {
        NewActivity slower = new NewActivity(Instant.now().minus(7, ChronoUnit.DAYS), "RUNNING", 3500, 3400, 10_000.0,
                150, 170, 340.0, null, null, null, null, 700, 120.0, "watch-" + UUID.randomUUID(), "watch");
        transactions.executeWithoutResult(status -> activities.createWithResult(athlete, slower, "Lenta"));
        UUID session = tenKilometres(Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS));

        HistoryRow live = history.page(athlete, 0, null).stream().filter(row -> row.id().equals(session)).findFirst()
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

    @Autowired private PlannedSessionService plannedSessions;
    @Autowired private app.myono.repository.ActivityQueryRepository queries;

    /**
     * I km del tapis roulant scritti a mano (lotto 1b, Luca 10/10: «Sì, come scritto a mano»): un record dei 5 km fatto
     * cosi' e' «scritto a mano», non «rilevato», anche per il coach. Se poi l'orologio della stessa corsa si unisce,
     * porta i suoi metri e il record torna rilevato: il segno si legge dalla seduta finche' l'allenamento ha i suoi km.
     */
    @Test
    @DisplayName("un record con i km scritti a mano e' «scritto a mano»; con l'orologio unito torna «rilevato»")
    void typedKilometresMakeAHandWrittenRecord() {
        Instant start = Instant.now().minus(40, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LiveWorkoutService.Saved saved = live.save(athlete, new LiveWorkoutService.LiveRun(UUID.randomUUID(),
                SportType.RUNNING, start, start.plusSeconds(1560), 1500, 5_000, 1, Instant.now(), true), Instant.now(),
                Locale.ITALIAN);
        assertThat(saved.ok()).isTrue();
        assertThat(jdbc.queryForObject("SELECT distance_typed FROM workout_sessions WHERE id = ?", Boolean.class,
                saved.sessionId())).isTrue();

        java.time.ZoneId zone = clock.zoneOf(athlete);
        assertThat(queries.records(athlete, zone)).filteredOn(record -> record.distance().equals("5k"))
                .extracting(app.myono.dto.PersonalRecord::origin).containsExactly(app.myono.dto.PersonalRecord.MANUAL);

        NewActivity watch = new NewActivity(start.minusSeconds(30), "RUNNING", 1600, 1520, 5_040.0, 160, 178,
                301.6, null, null, null, null, 420, 70.0, "watch-" + UUID.randomUUID(), "watch");
        transactions.executeWithoutResult(status -> {
            UUID id = activities.createWithResult(athlete, watch, "Tapis roulant").activityId();
            events.publishEvent(new ActivityImportedEvent(athlete, id));
        });
        assertThat(queries.records(athlete, zone)).filteredOn(record -> record.distance().equals("5k"))
                .extracting(app.myono.dto.PersonalRecord::origin).containsExactly(app.myono.dto.PersonalRecord.DETECTED);
    }

    /**
     * Due corse in programma oggi, senza ora: «Inizia» della home sta sempre sulla prima della lista (lotto 1b), e la corsa
     * salvata la chiude. Prima le due query non avevano un ordine per lo stesso giorno: qui la seconda e' scritta per prima,
     * cosi' l'ordine di scrittura non basta a far tornare i conti. Dal 05/12 (DECISIONI 2026-12-05 (1)) la corsa chiude anche
     * l'altra: una corsa chiude ogni seduta di corsa del suo giorno.
     */
    @Test
    @DisplayName("due corse oggi: «Inizia» sta sulla prima della home, e la corsa salvata le chiude tutte e due")
    void twoRunsTodayCloseTheFirstOfTheHome() {
        Instant start = Instant.now().minus(65, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LocalDate day = start.atZone(clock.zoneOf(athlete)).toLocalDate();
        String tail = UUID.randomUUID().toString().substring(8);
        UUID first = UUID.fromString("00000000" + tail);
        UUID second = UUID.fromString("ffffffff" + tail);
        for (UUID id : List.of(second, first)) {
            jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'RUNNING', ?)",
                    id, athlete, Date.valueOf(day));
        }
        // La stessa regola della home e della pagina della corsa, non la sola posizione nella lista (scan del lotto 1b).
        assertThat(PlannedSessionService.closedByALiveRun(plannedSessions.plannedFor(athlete, day), SportType.RUNNING))
                .as("la seduta di «Inizia»").map(PlannedSessionView::id).contains(first);

        tenKilometres(start);

        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, first))
                .isEqualTo("DONE");
        assertThat(jdbc.queryForObject("SELECT status FROM planned_sessions WHERE id = ?", String.class, second))
                .as("una corsa chiude ogni seduta di corsa del giorno (05/12)").isEqualTo("DONE");
    }

    /**
     * Luca, 15/11, a fine motocross: «Non mi fa salvare allenamento» - «Non sono riuscito a salvarlo: l'allenamento resta sul
     * telefono». «Altro sport» si avvia a tempo dall'08/11 (`LiveWorkoutService.TIME_ONLY`) e scrive una seduta con lo sport
     * OTHER, ma il CHECK di `workout_sessions.sport` (V158) non l'aveva: ogni salvataggio era un vincolo violato. Le prove del
     * servizio non lo vedevano, perché non scrivono sul database; questa sì.
     */
    @Test
    @DisplayName("«Altro sport» a tempo si salva, con il suo nome: 33:41 di motocross e cinque pause")
    void anotherSportSavesWithItsName() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LiveWorkoutService.Saved saved = live.save(athlete, new LiveWorkoutService.LiveRun(UUID.randomUUID(),
                SportType.OTHER, start, start.plusSeconds(2400), 2021, null, 5, Instant.now(), false), Instant.now(),
                Locale.ITALIAN, "Motocross");

        assertThat(saved.ok()).as("salvato: %s", saved).isTrue();
        assertThat(jdbc.queryForMap("SELECT sport, plan_name, moving_s FROM workout_sessions WHERE id = ?", saved.sessionId()))
                .containsEntry("sport", "OTHER").containsEntry("plan_name", "Motocross").containsEntry("moving_s", 2021);
    }

    /**
     * «Altro sport» in distanza (Luca, 15/11: «metti gps anche per motocross così uno sa quanti km ha fatto»): i km del GPS
     * arrivano alla seduta e all'allenamento dello storico, a una velocita' che per una corsa sarebbe impossibile (54 km/h),
     * e senza un passo al chilometro - «1:07 al km» non e' un dato di un motocross, e nello storico e davanti al coach si
     * leggerebbe come una corsa da record.
     */
    @Test
    @DisplayName("un motocross in distanza salva i suoi km: 30,3 km in 33:41, nella seduta e nello storico, senza passo")
    void anotherSportByDistanceSavesItsKilometres() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LiveWorkoutService.Saved saved = live.save(athlete, new LiveWorkoutService.LiveRun(UUID.randomUUID(),
                SportType.OTHER, start, start.plusSeconds(2400), 2021, 30_300, 5, Instant.now(), false), Instant.now(),
                Locale.ITALIAN, "Motocross", true);

        assertThat(saved.ok()).as("salvato: %s", saved).isTrue();
        assertThat(jdbc.queryForMap("SELECT sport, plan_name, moving_s, distance_m FROM workout_sessions WHERE id = ?",
                saved.sessionId())).containsEntry("sport", "OTHER").containsEntry("plan_name", "Motocross")
                .containsEntry("distance_m", 30_300);
        java.util.Map<String, Object> activity = jdbc.queryForMap(
                "SELECT title, distance_m, avg_pace_s_km FROM activities WHERE user_id = ?", athlete);
        assertThat(activity).containsEntry("title", "Motocross").containsEntry("avg_pace_s_km", null);
        assertThat(((Number) activity.get("distance_m")).intValue()).isEqualTo(30_300);

        LiveWorkoutService.Saved timed = live.save(athlete, new LiveWorkoutService.LiveRun(UUID.randomUUID(),
                SportType.OTHER, start, start.plusSeconds(2400), 2021, 30_300, 5, Instant.now(), false), Instant.now(),
                Locale.ITALIAN, "Yoga");
        assertThat(timed.refusal()).as("a tempo, i metri si rifiutano con il rifiuto che il telefono sa correggere")
                .isEqualTo(LiveWorkoutService.Refusal.IMPLAUSIBLE);
    }

    /**
     * E l'allenamento dello storico porta il nome (revisione indipendente, 15/11): finché il vincolo rifiutava ogni «Altro» dal
     * vivo questa strada non era mai girata, e l'attività nasceva senza titolo - «Altro» nello storico invece di «Motocross», e
     * con due «Altro» in programma lo stesso giorno chiudeva la prima invece di quella con il suo nome.
     */
    @Test
    @DisplayName("il motocross dal vivo è «Motocross» nello storico, e chiude la sua seduta, non la vela dello stesso giorno")
    void anotherSportKeepsItsNameInTheHistory() {
        Instant start = Instant.now().minus(50, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        LocalDate day = start.atZone(clock.zoneOf(athlete)).toLocalDate();
        UUID sailing = UUID.randomUUID();
        UUID motocross = UUID.randomUUID();
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, sport_name) VALUES (?, ?, 'OTHER', ?,"
                + " 'Vela')", sailing, athlete, Date.valueOf(day));
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, sport_name) VALUES (?, ?, 'OTHER', ?,"
                + " 'Motocross')", motocross, athlete, Date.valueOf(day));

        LiveWorkoutService.Saved saved = live.save(athlete, new LiveWorkoutService.LiveRun(UUID.randomUUID(),
                SportType.OTHER, start, start.plusSeconds(2400), 2021, null, 5, Instant.now(), false), Instant.now(),
                Locale.ITALIAN, "Motocross");
        assertThat(saved.ok()).isTrue();

        assertThat(jdbc.queryForObject("SELECT title FROM activities WHERE user_id = ?", String.class, athlete))
                .as("lo storico dice lo sport scritto").isEqualTo("Motocross");
        UUID activity = jdbc.queryForObject("SELECT id FROM activities WHERE user_id = ?", UUID.class, athlete);
        assertThat(jdbc.queryForObject("SELECT done_activity_id FROM planned_sessions WHERE id = ?", UUID.class, motocross))
                .as("chiude la seduta del motocross").isEqualTo(activity);
        assertThat(jdbc.queryForObject("SELECT done_activity_id FROM planned_sessions WHERE id = ?", UUID.class, sailing))
                .as("la vela resta da fare").isNull();
    }
}
