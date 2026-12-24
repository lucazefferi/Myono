package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import app.myono.dto.ExerciseKey;
import app.myono.dto.ExerciseLoadPoint;
import app.myono.dto.GymRecord;
import app.myono.dto.LoadSet;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.ScannedSchedule.ScannedSet;
import app.myono.service.TrainingPlanService;

/**
 * <b>Un esercizio è il suo id del catalogo, o il suo nome</b> (05/10), e le query dello storico lo trovano così su
 * PostgreSQL: la panca della scheda A e quella della scheda B sono una, un nome scritto a mano si ritrova con le
 * maiuscole e gli spazi che vuole, un'alternativa scelta per oggi è del sostituto (id o nome) e mai dell'esercizio che ha sostituito, e niente di un altro atleta.
 * E la riga della stessa voce scritta a mano quando la voce era un'altra cosa resta di quel nome: fino al 05/10 (lotto 6)
 * entrava nel trend della panca, ed era la stessa forma per cui, dopo «Sostituisci», la panca inclinata leggeva le
 * sedute della piana. I record raggruppano con la stessa regola ({@link ExerciseKey}).
 */
@SpringBootTest
@RequiresDocker
class AnExerciseIsItsCatalogueIdOrItsNameIT extends DatabaseIntegrationTestBase {

    private static final String INCLINE = "Barbell_Incline_Bench_Press_-_Medium_Grip";
    private static final String BENCH = "Barbell_Bench_Press_-_Medium_Grip";
    private static final List<String> NOTHING = List.of("");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private WorkoutSessionRepository sessions;
    @Autowired private GymRecordRepository records;
    @Autowired private TrainingPlanService plans;
    @Autowired private app.myono.service.ExerciseHistory history;

    @Test
    @DisplayName("la panca da due schede; non «Panca» scritta a mano, non un altro atleta")
    void theCatalogueExerciseAcrossCards() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "key-catalogue");
        UUID other = app.myono.ItUsers.insert(jdbc, "key-other");

        lift(athlete, null, null, "Panca", null, "60", "2026-09-01T17:00:00Z");
        lift(athlete, null, BENCH, "Panca piana con bilanciere", null, "70", "2026-09-10T17:00:00Z");
        lift(athlete, null, BENCH, "Bench press", null, "75", "2026-09-20T17:00:00Z");
        lift(other, null, BENCH, "Panca piana con bilanciere", null, "200", "2026-09-21T17:00:00Z");

        List<LoadSet> history = sessions.loadHistoryOfExercises(athlete, List.of(BENCH), NOTHING, PageRequest.of(0, 50));
        assertThat(history).extracting(set -> set.kg().stripTrailingZeros().toPlainString()).containsExactly("75", "70");

        List<ExerciseLoadPoint> points = sessions.loadTrendOfExercises(athlete, List.of(BENCH), NOTHING,
                PageRequest.of(0, 50));
        assertThat(points).extracting(ExerciseLoadPoint::key).containsOnly(ExerciseKey.ofLine(BENCH, "x", null));
        assertThat(points).extracting(point -> point.kg().stripTrailingZeros().toPlainString())
                .containsExactly("75", "70");
        assertThat(sessions.loadTrendOfExercises(athlete, NOTHING, NOTHING, PageRequest.of(0, 50)))
                .as("elenchi vuoti: niente").isEmpty();
    }

    @Test
    @DisplayName("un nome scritto a mano si ritrova senza maiuscole e spazi; un'alternativa di oggi è del sostituto, mai dell'esercizio sostituito")
    void aFreeNameAndAReplacedRow() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "key-names");

        lift(athlete, null, null, "Panca Mia", null, "40", "2026-09-01T17:00:00Z");
        lift(athlete, null, null, " panca MIA ", null, "42.5", "2026-09-08T17:00:00Z");
        lift(athlete, null, null, "Èrcole press", null, "30", "2026-09-09T17:00:00Z");
        // Un sostituto per oggi è l'esercizio che ha preso il posto: qui scritto a mano, quindi il suo nome.
        lift(athlete, null, null, "Panca con manubri", "Panca piana con bilanciere", "24", "2026-09-15T17:00:00Z");
        // E uno scelto dall'elenco porta il suo id: lo storico di «Panca inclinata» lo ritrova, quello della piana no.
        lift(athlete, null, INCLINE, "Panca inclinata con bilanciere", "Panca piana con bilanciere", "50",
                "2026-09-16T17:00:00Z");
        lift(athlete, null, null, TrainingPlanService.NEW_EXERCISE_NAME, null, "99", "2026-09-16T17:00:00Z");

        assertThat(sessions.loadHistoryOfExercises(athlete, NOTHING,
                List.of(ExerciseKey.ofLine(null, "Panca mia", null).name()), PageRequest.of(0, 50)))
                .extracting(set -> set.kg().stripTrailingZeros().toPlainString()).containsExactly("42.5", "40");
        assertThat(sessions.loadHistoryOfExercises(athlete, NOTHING,
                List.of(ExerciseKey.ofLine(null, "ÈRCOLE PRESS", null).name()), PageRequest.of(0, 50)))
                .as("una maiuscola accentata: lower() del database e quello di Java dicono lo stesso")
                .hasSize(1);
        // Luca, 08/10: il sostituto va a storico e si ritrova se l'atleta lo rifà, ma non è mai nello storico di quello che
        // ha sostituito.
        List<String> manubri = List.of(ExerciseKey.ofLine(null, "Panca con manubri", null).name());
        assertThat(sessions.loadTrendOfExercises(athlete, NOTHING, manubri, PageRequest.of(0, 50)))
                .singleElement().satisfies(point ->
                        assertThat(point.key()).isEqualTo(ExerciseKey.ofLine(null, "panca con manubri", null)));
        assertThat(sessions.loadHistoryOfExercises(athlete, NOTHING, manubri, PageRequest.of(0, 50)))
                .extracting(set -> set.kg().stripTrailingZeros().toPlainString()).containsExactly("24");
        assertThat(sessions.lastLoadsOfExercises(athlete, NOTHING, manubri, PageRequest.of(0, 50)))
                .extracting(kg -> kg.kg().stripTrailingZeros().toPlainString()).containsExactly("24");
        assertThat(sessions.loadHistoryOfExercises(athlete, List.of(INCLINE), NOTHING, PageRequest.of(0, 50)))
                .as("il sostituto del catalogo si ritrova con il suo id")
                .extracting(set -> set.kg().stripTrailingZeros().toPlainString()).containsExactly("50");
        assertThat(sessions.loadTrendOfExercises(athlete, List.of(BENCH), NOTHING, PageRequest.of(0, 50)))
                .as("e nessuno dei due è nello storico della panca piana che hanno sostituito").isEmpty();
        assertThat(sessions.loadHistoryOfExercises(athlete, List.of(BENCH), NOTHING, PageRequest.of(0, 50)))
                .isEmpty();
    }

    @Test
    @DisplayName("i record raggruppano come lo storico: «Panca Mia» e « panca MIA » sono un record")
    void theRecordsUseTheSameKey() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "key-records");
        lift(athlete, null, null, "Panca Mia", null, "40", "2026-09-01T17:00:00Z");
        lift(athlete, null, null, " panca MIA ", null, "42.5", "2026-09-08T17:00:00Z");
        lift(athlete, null, BENCH, "Bench press", null, "70", "2026-09-10T17:00:00Z");
        lift(athlete, null, BENCH, "Panca piana con bilanciere", null, "75", "2026-09-20T17:00:00Z");

        List<GymRecord> best = records.bestLifts(athlete, ZoneId.of("Europe/Rome"), TrainingPlanService.NEW_EXERCISE_NAME);

        assertThat(best).hasSize(2);
        assertThat(best).extracting(record -> record.weightKg().stripTrailingZeros().toPlainString())
                .containsExactlyInAnyOrder("75", "42.5");
    }

    @Test
    @DisplayName("«l'ultima volta» del coach porta l'esercizio di ogni riga della voce")
    void theLastTimeOfALineSaysWhichExercise() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "key-coach");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca piana con bilanciere", List.of(new ScannedSet("8", null, null)),
                        null, BENCH))))).orElseThrow().ids().get(0);
        UUID line = jdbc.queryForObject("SELECT id FROM training_plan_exercises WHERE plan_id = ?", UUID.class, card);
        lift(athlete, card, line, BENCH, "Panca piana con bilanciere", null, "80", "2026-09-10T17:00:00Z");
        lift(athlete, card, line, "Barbell_Incline_Bench_Press_-_Medium_Grip", "Panca inclinata", null, "60",
                "2026-09-17T17:00:00Z");

        assertThat(sessions.loadTrendOfPlan(athlete, card, PageRequest.of(0, 50)))
                .extracting(point -> point.key().catalogId())
                .containsExactly("Barbell_Incline_Bench_Press_-_Medium_Grip", BENCH);
    }

    @Test
    @DisplayName("i chili dell'ultima volta: l'ultima seduta, serie per serie, spuntate e non a zero")
    void theLoadsOfLastTime() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "key-last");
        lift(athlete, null, BENCH, "Panca piana con bilanciere", null, "50", "2026-09-10T17:00:00Z");
        UUID last = lift(athlete, null, BENCH, "Bench press", null, "60", "2026-09-17T17:00:00Z");
        set(last, 2, "65", true);
        set(last, 3, "0", true);
        set(last, 4, "70", true);
        set(last, 5, "80", false);

        assertThat(history.lastLoads(athlete, ExerciseKey.ofLine(BENCH, "x", null)))
                .extracting(kg -> kg.stripTrailingZeros().toPlainString()).containsExactly("60", "65", "70");
        assertThat(history.lastLoads(athlete, ExerciseKey.ofLine(null, "Panca piana con bilanciere", null)))
                .as("scritta a mano è un altro esercizio").isEmpty();
    }

    /**
     * Un esercizio alleggerito per un dolore (06/10) non è «l'ultima volta» di nessuno: né i chili che la scheda propone,
     * né il confronto del coach. La seduta prima del dolore resta quella che conta.
     */
    @Test
    @DisplayName("una seduta alleggerita per un dolore non è «l'ultima volta»: né i chili proposti, né il coach")
    void anEasedSessionIsNotTheLastTime() {
        UUID athlete = app.myono.ItUsers.insert(jdbc, "key-eased");
        UUID card = plans.createBuilderPlans(athlete, List.of(new TrainingPlanService.CoachPlanDraft("Spinta", null,
                List.of(new ScannedExercise("Panca piana con bilanciere", List.of(new ScannedSet("8", null, null)),
                        null, BENCH))))).orElseThrow().ids().get(0);
        UUID line = jdbc.queryForObject("SELECT id FROM training_plan_exercises WHERE plan_id = ?", UUID.class, card);
        lift(athlete, card, line, BENCH, "Panca piana con bilanciere", null, "80", "2026-09-10T17:00:00Z");
        UUID eased = lift(athlete, card, line, BENCH, "Panca piana con bilanciere", null, "64", "2026-09-17T17:00:00Z");
        jdbc.update("UPDATE workout_exercise_notes SET pain_eased = true WHERE id = ?", eased);

        assertThat(history.lastLoads(athlete, ExerciseKey.ofLine(BENCH, "x", null)))
                .extracting(kg -> kg.stripTrailingZeros().toPlainString()).containsExactly("80");
        assertThat(sessions.loadTrendOfPlan(athlete, card, PageRequest.of(0, 50)))
                .extracting(point -> point.kg().stripTrailingZeros().toPlainString()).containsExactly("80");
    }

    private UUID lift(UUID athlete, UUID line, String catalogId, String name, String replacedFrom, String kg,
            String when) {
        return lift(athlete, null, line, catalogId, name, replacedFrom, kg, when);
    }

    /** Una seduta finita con una riga e la sua prima serie spuntata; la riga, per aggiungerle serie. */
    private UUID lift(UUID athlete, UUID card, UUID line, String catalogId, String name, String replacedFrom,
            String kg, String when) {
        UUID session = UUID.randomUUID();
        Instant started = Instant.parse(when);
        jdbc.update("""
                INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, started_at, finished_at)
                VALUES (?, ?, ?, 'Spinta', ?, ?)
                """, session, athlete, card, Timestamp.from(started), Timestamp.from(started.plusSeconds(3600)));
        UUID exercise = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name, plan_exercise_id, catalog_id,
                                                    replaced_from)
                VALUES (?, ?, 1, ?, ?, ?, ?)
                """, exercise, session, name, line, catalogId, replacedFrom);
        set(exercise, 1, kg, true);
        return exercise;
    }

    private void set(UUID exercise, int position, String kg, boolean done) {
        jdbc.update("""
                INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)
                VALUES (?, ?, ?, '5', ?::numeric, ?)
                """, UUID.randomUUID(), exercise, position, kg, done);
    }
}
