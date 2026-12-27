package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.BeatenLift;
import app.myono.dto.BeatenRun;
import app.myono.dto.PersonalRecord;

/**
 * A record of the year is beaten only if there was one, on a real PostgreSQL (27/12). The records page calls a record also
 * a distance run once and an exercise tried once: counted as beaten, they would congratulate an athlete for every new
 * exercise of the year.
 */
@SpringBootTest
@RequiresDocker
class ARecordIsBeatenOnlyIfThereWasOneIT extends DatabaseIntegrationTestBase {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate FROM = LocalDate.of(2026, 1, 1);
    private static final LocalDate TO = LocalDate.of(2027, 1, 1);
    private static final String PLACEHOLDER = "Nuovo esercizio";
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActivityQueryRepository activities;
    @Autowired private GymRecordRepository lifts;

    private UUID athlete;

    @BeforeEach
    void anAthlete() {
        athlete = ItUsers.insert(jdbc, "battuto");
    }

    @Test
    @DisplayName("corsa: due miglioramenti nell'anno sono una riga, con il tempo di prima dell'anno; quello di gennaio no")
    void twoImprovementsAreOneLine() {
        run("2024-05-10T08:00:00Z", "RUNNING", 5000, 1600);
        run("2025-05-10T08:00:00Z", "RUNNING", 5000, 1500);
        run("2026-03-10T08:00:00Z", "RUNNING", 5000, 1450);
        run("2026-06-10T22:30:00Z", "RUNNING", 5000, 1400);     // 00:30 on the 11th in Rome
        run("2026-12-31T23:30:00Z", "RUNNING", 5000, 1300);     // 00:30 on 1 January 2027

        assertThat(runs()).containsExactly(new BeatenRun(
                new PersonalRecord("5k", 1400, LocalDate.of(2026, 6, 11), PersonalRecord.DETECTED), 1500));
    }

    @Test
    @DisplayName("corsa: la prima volta, lo stesso tempo e il trail non battono niente")
    void aFirstRunBeatsNothing() {
        run("2026-03-10T08:00:00Z", "RUNNING", 5000, 1500);
        // The watch and the chip of the same race, on its first day ever: one race, not a record and its beating.
        run("2026-04-10T08:00:00Z", "RUNNING", 10_000, 2700);
        race(LocalDate.of(2026, 4, 10), 10_000, 2650);
        run("2025-04-10T08:00:00Z", "RUNNING", 21_100, 6000);
        run("2026-05-10T08:00:00Z", "RUNNING", 21_100, 6000);
        race(LocalDate.of(2027, 1, 2), 21_100, 5500);
        run("2025-04-11T08:00:00Z", "TRAIL", 1000, 300);
        run("2026-05-11T08:00:00Z", "TRAIL", 1000, 240);

        assertThat(runs()).isEmpty();
    }

    @Test
    @DisplayName("corsa: chi ha cominciato quest'anno batte il suo primo giorno, e una gara dichiarata batte l'orologio")
    void theFirstDayIsWhatANewRunnerBeats() {
        run("2026-02-10T08:00:00Z", "RUNNING", 1000, 330);
        run("2026-04-10T08:00:00Z", "RUNNING", 1000, 300);
        run("2025-04-10T08:00:00Z", "RUNNING", 10_000, 2800);
        race(LocalDate.of(2026, 9, 20), 10_000, 2650);
        UUID me = athlete;
        athlete = ItUsers.insert(jdbc, "battuto-altrui");
        race(LocalDate.of(2026, 10, 1), 10_000, 2000);
        run("2026-10-02T08:00:00Z", "RUNNING", 1000, 200);
        athlete = me;

        List<BeatenRun> beaten = runs();

        assertThat(beaten).extracting(run -> run.record().distance(), run -> run.record().seconds(),
                        run -> run.record().origin(), BeatenRun::wasSeconds)
                .containsExactly(tuple("1k", 300, "detected", 330), tuple("10k", 2650, "race", 2800));
        assertThat(beaten).extracting(BeatenRun::record).as("le stesse righe della pagina dei record")
                .isEqualTo(activities.records(athlete, ROME));
    }

    @Test
    @DisplayName("palestra: una riga per esercizio del catalogo, con il carico di prima; una variante ha la sua storia")
    void theHeaviestLoadAgainstTheOneBefore() {
        lift("2024-05-10T08:00:00Z", "Panca piana", BENCH, null, "70", true);
        lift("2025-05-10T08:00:00Z", "Panca piana", BENCH, null, "80", true);
        lift("2026-02-10T08:00:00Z", "Bench press", BENCH, null, "85", true);
        lift("2026-05-10T22:30:00Z", "Bench press", BENCH, null, "90", true);    // 00:30 on the 11th in Rome
        lift("2026-06-10T08:00:00Z", "Panca con fermo", BENCH, null, "120", false);
        lift("2026-06-11T08:00:00Z", "Bench press", BENCH, "Fermo al petto", "95", true);
        lift("2026-12-31T23:30:00Z", "Bench press", BENCH, null, "100", true);   // 00:30 on 1 January 2027

        List<BeatenLift> beaten = lifts.liftsBeaten(athlete, ROME, PLACEHOLDER, FROM, TO);

        assertThat(beaten).singleElement().satisfies(lift -> {
            assertThat(lift.record().weightKg()).isEqualByComparingTo("90");
            assertThat(lift.wasKg()).isEqualByComparingTo("80");
            assertThat(lift.record().when()).isEqualTo(LocalDate.of(2026, 5, 11));
            assertThat(lift.record().catalogId()).isEqualTo(BENCH);
            assertThat(lift.record().exercise()).as("il nome di allora, non quello di gennaio").isEqualTo("Bench press");
        });
    }

    @Test
    @DisplayName("palestra: la prima volta, lo stesso carico e il nome ancora da scrivere non battono niente")
    void aFirstLiftBeatsNothing() {
        lift("2026-03-10T08:00:00Z", "Squat", null, null, "100", true);
        lift("2026-03-10T10:00:00Z", "Squat", null, null, "110", true);
        lift("2025-03-10T08:00:00Z", "Stacco", null, null, "140", true);
        lift("2026-04-10T08:00:00Z", "Stacco", null, null, "140", true);
        lift("2025-03-11T08:00:00Z", PLACEHOLDER, null, null, "20", true);
        lift("2026-04-11T08:00:00Z", PLACEHOLDER, null, null, "60", true);

        assertThat(lifts.liftsBeaten(athlete, ROME, PLACEHOLDER, FROM, TO)).isEmpty();
    }

    @Test
    @DisplayName("palestra: senza niente dopo, le righe battute sono quelle della pagina dei record, dalla più pesante")
    void theLinesAreTheOnesOfTheRecordsPage() {
        lift("2025-03-10T08:00:00Z", "Squat", null, null, "100", true);
        lift("2026-03-10T08:00:00Z", " squat ", null, null, "112.5", true);
        lift("2026-02-10T08:00:00Z", "Curl", null, "Presa a martello", "12", true);
        lift("2026-08-10T08:00:00Z", "Curl", null, "Presa a martello", "14", true);
        UUID me = athlete;
        athlete = ItUsers.insert(jdbc, "battuto-altrui");
        lift("2026-09-10T08:00:00Z", "Squat", null, null, "200", true);
        athlete = me;

        List<BeatenLift> beaten = lifts.liftsBeaten(athlete, ROME, PLACEHOLDER, FROM, TO);

        assertThat(beaten).extracting(BeatenLift::record).hasSize(2)
                .isEqualTo(lifts.bestLifts(athlete, ROME, PLACEHOLDER));
        assertThat(beaten).extracting(BeatenLift::wasKg).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("100"), new BigDecimal("12"));
    }

    private List<BeatenRun> runs() {
        return activities.runsBeaten(athlete, ROME, FROM, TO);
    }

    private void run(String start, String sport, int metres, int seconds) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, distance_m)
                VALUES (?, ?, 'FIT_UPLOAD', ?, ?, ?, ?, ?)
                """, id, athlete, id.toString(), Timestamp.from(Instant.parse(start)), sport, seconds, metres);
    }

    private void race(LocalDate day, int metres, int seconds) {
        jdbc.update("""
                INSERT INTO athlete_results (id, user_id, happened_on, sport, duration_s, distance_m)
                VALUES (?, ?, ?, 'RUNNING', ?, ?)
                """, UUID.randomUUID(), athlete, Date.valueOf(day), seconds, metres);
    }

    private void lift(String start, String name, String catalogId, String variant, String kg, boolean ticked) {
        Instant started = Instant.parse(start);
        UUID session = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at)
                VALUES (?, ?, 'Forza', ?, ?)
                """, session, athlete, Timestamp.from(started), Timestamp.from(started.plusSeconds(3600)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, catalog_id, variant)
                VALUES (?, ?, 1, ?, ?, ?)
                """, exercise, session, name, catalogId, variant);
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, 1, '5', ?, ?)
                """, UUID.randomUUID(), exercise, new BigDecimal(kg), ticked);
    }
}
