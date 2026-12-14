package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.NewActivity;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.repository.TrashRepository;

/**
 * Il Cestino sul database vero (20/11, Davide: «per sbaglio ho cancellato una seduta e ho perso tonnellaggio e serie
 * eseguite»). Si elimina com'è in produzione, si ripristina, e le righe tornano com'erano: le serie con i loro carichi, il
 * pasto con i suoi alimenti, la scheda con i suoi esercizi e le sedute storiche che la nominavano. E gli alberi copiano
 * tutte le righe che il database cancella con la radice: una tabella figlia nuova che nessun albero nomina sparirebbe dal
 * ripristino senza una parola.
 */
@SpringBootTest
@RequiresDocker
class TheBinRestoresWhatItKeptIT extends DatabaseIntegrationTestBase {

    /** Le figlie che il Cestino non tiene, di proposito, con il perché. */
    private static final Map<String, String> NOT_KEPT = Map.of(
            // 14/12: a flame is the giver's, not the athlete's: a workout restored from the bin starts again without them.
            "workout_fires", "i flame sono di chi li ha dati");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TrashService trash;
    @Autowired
    private ActivityService activities;
    @Autowired
    private PhoneImports phone;

    @Test
    @DisplayName("ogni tabella che il database cancella con una radice del Cestino è nel suo albero")
    void everyCascadedChildIsKept() {
        for (TrashRepository.Tree tree : List.of(TrashRepository.ACTIVITY, TrashRepository.SESSION, TrashRepository.MEAL,
                TrashRepository.CARD, TrashRepository.DIET_PLAN)) {
            Set<String> named = tree.inOrder().stream().map(TrashRepository.Tree::table).collect(Collectors.toSet());
            for (String table : named) {
                // Senza i pezzi di un'ipertabella di TimescaleDB (22/11): ogni pezzo di telemetry_samples porta la sua copia
                // della chiave verso activities, e c'è solo se un'altra IT ha già scritto una serie - la prova era rossa
                // secondo l'ordine delle classi. Il pezzo è la stessa tabella, che l'albero ha già.
                List<String> cascaded = jdbc.queryForList("""
                        SELECT conrelid::regclass::text FROM pg_constraint c
                        WHERE contype = 'f' AND confdeltype = 'c' AND confrelid = CAST(? AS regclass)
                          AND NOT EXISTS (SELECT 1 FROM pg_class r JOIN pg_namespace n ON n.oid = r.relnamespace
                                          WHERE r.oid = c.conrelid AND n.nspname = '_timescaledb_internal')
                        """, String.class, table);
                assertThat(cascaded).as("le figlie di " + table)
                        .allMatch(child -> named.contains(child) || NOT_KEPT.containsKey(child));
            }
        }
    }

    @Test
    @DisplayName("ogni riga di fuori che punta a una riga copiata, e si svuota all'eliminazione, il Cestino la conosce")
    void everyPointerIntoTheCopyIsKnown() {
        Set<String> trees = java.util.stream.Stream.of(TrashRepository.ACTIVITY, TrashRepository.SESSION,
                TrashRepository.MEAL, TrashRepository.CARD, TrashRepository.DIET_PLAN)
                .flatMap(tree -> tree.inOrder().stream()).map(TrashRepository.Tree::table).collect(Collectors.toSet());
        List<String> pointers = jdbc.queryForList("""
                SELECT DISTINCT c.conrelid::regclass::text || '.' || a.attname || ' -> ' || c.confrelid::regclass::text
                FROM pg_constraint c JOIN LATERAL unnest(c.conkey) AS k(n) ON true
                JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.n
                WHERE c.contype = 'f' AND c.confdeltype = 'n' AND a.attname <> 'user_id'
                """, String.class);
        assertThat(pointers.stream().filter(pointer -> trees.contains(pointer.substring(pointer.indexOf(" -> ") + 4)))
                .map(pointer -> pointer.substring(0, pointer.indexOf(" -> "))))
                .as("una chiave nuova che punta dentro: va nei collegamenti di TrashRepository, o fra quelli degli eventi")
                .allMatch(TrashRepository.knownPointers()::contains);
    }

    @Test
    @DisplayName("una seduta di palestra eliminata dalla home torna con le serie, i carichi e la riga dello storico")
    void aGymSessionComesBackWithItsSets() {
        UUID athlete = ItUsers.insert(jdbc, "cestino-palestra");
        Instant start = Instant.now().minus(Duration.ofHours(3)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        UUID session = gymSession(athlete, start);
        UUID activity = activities.createWithResult(athlete, new NewActivity(start, SportType.STRENGTH.id(), 4553, null,
                null, null, null, null, null, null, null, null, 520, null, session.toString(), Activity.SOURCE_IN_APP),
                "Ipertrofia").activityId();
        String setsBefore = setsOf(session);

        org.springframework.context.i18n.LocaleContextHolder.setLocale(java.util.Locale.ITALIAN);
        UUID item;
        try {
            item = trash.throwAwayActivity(athlete, activity).orElseThrow();
        } finally {
            org.springframework.context.i18n.LocaleContextHolder.resetLocaleContext();
        }

        assertThat(count("SELECT count(*) FROM workout_sessions WHERE id = ?", session)).isZero();
        assertThat(count("SELECT count(*) FROM activities WHERE id = ?", activity)).isZero();
        TrashService.Entry entry = trash.list(athlete).get(0);
        assertThat(entry.id()).isEqualTo(item);
        assertThat(entry.summary()).isEqualTo("1:15:53 · 3 serie · 1.810 kg");
        assertThat(entry.daysLeft()).isEqualTo(TrashService.KEPT_DAYS);

        assertThat(trash.restore(athlete, item)).isEqualTo(TrashService.Restored.DONE);

        assertThat(setsOf(session)).isEqualTo(setsBefore);
        assertThat(count("SELECT count(*) FROM activities WHERE id = ? AND calories = 520", activity)).isOne();
        assertThat(count("SELECT count(*) FROM activity_sources WHERE activity_id = ?", activity)).isOne();
        assertThat(trash.list(athlete)).isEmpty();
        assertThat(trash.restore(athlete, item)).as("una seconda volta non c'è più").isEqualTo(TrashService.Restored.GONE);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("un pasto torna con i suoi alimenti; un altro atleta non lo vede né lo ripristina")
    void aMealComesBackOnlyToItsAthlete() {
        UUID athlete = ItUsers.insert(jdbc, "cestino-pasto");
        UUID stranger = ItUsers.insert(jdbc, "cestino-estraneo");
        UUID meal = UUID.randomUUID();
        jdbc.update("INSERT INTO nutrition_entries (id, user_id, logged_on, description, kcal, source, created_at)"
                + " VALUES (?, ?, CURRENT_DATE, 'Pasta al pomodoro', 720, 'MANUAL', now())", meal, athlete);
        jdbc.update("INSERT INTO nutrition_entry_items (id, entry_id, user_id, position, name, kcal, carbs_g, protein_g, fat_g)"
                + " VALUES (?, ?, ?, 1, 'Pasta', 600, 110, 20, 8)", UUID.randomUUID(), meal, athlete);

        UUID item = trash.throwAwayMeal(athlete, meal).orElseThrow();

        assertThat(trash.list(stranger)).isEmpty();
        assertThat(trash.restore(stranger, item)).isEqualTo(TrashService.Restored.GONE);
        assertThat(trash.restore(athlete, item)).isEqualTo(TrashService.Restored.DONE);
        assertThat(count("SELECT count(*) FROM nutrition_entry_items WHERE entry_id = ?", meal)).isOne();

        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, stranger);
    }

    @Test
    @DisplayName("una scheda torna con gli esercizi, e la seduta storica che la nominava la ritrova")
    void aCardComesBackAndIsFoundAgain() {
        UUID athlete = ItUsers.insert(jdbc, "cestino-scheda");
        UUID card = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        jdbc.update("INSERT INTO training_plans (id, user_id, name, position, sport) VALUES (?, ?, 'Spinta', 0, 'STRENGTH')",
                card, athlete);
        jdbc.update("INSERT INTO training_plan_exercises (id, plan_id, position, name) VALUES (?, ?, 0, 'Panca piana')",
                exercise, card);
        jdbc.update("INSERT INTO training_plan_sets (id, exercise_id, position, reps, weight_kg) VALUES (?, ?, 0, '8', 60)",
                UUID.randomUUID(), exercise);
        UUID session = gymSession(athlete, Instant.now().minus(Duration.ofDays(2)));
        jdbc.update("UPDATE workout_sessions SET plan_id = ? WHERE id = ?", card, session);

        UUID item = trash.throwAwayCard(athlete, card).orElseThrow();
        assertThat(count("SELECT count(*) FROM workout_sessions WHERE id = ? AND plan_id IS NULL", session)).isOne();

        assertThat(trash.restore(athlete, item)).isEqualTo(TrashService.Restored.DONE);

        assertThat(count("SELECT count(*) FROM training_plan_sets s JOIN training_plan_exercises e ON e.id = s.exercise_id"
                + " WHERE e.plan_id = ? AND s.weight_kg = 60", card)).isOne();
        assertThat(count("SELECT count(*) FROM workout_sessions WHERE id = ? AND plan_id = ?", session, card)).isOne();

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("il piano alimentare torna solo se non ce n'è un altro")
    void anEatingPlanComesBackOnlyAlone() {
        UUID athlete = ItUsers.insert(jdbc, "cestino-dieta");
        jdbc.update("INSERT INTO diet_plans (id, user_id, plan_json, kcal, created_at, source)"
                + " VALUES (?, ?, '{}', 2600, now(), 'COACH')", UUID.randomUUID(), athlete);

        UUID item = trash.throwAwayDietPlan(athlete).orElseThrow();
        UUID other = UUID.randomUUID();
        jdbc.update("INSERT INTO diet_plans (id, user_id, plan_json, kcal, created_at, source)"
                + " VALUES (?, ?, '{}', 2200, now(), 'COACH')", other, athlete);

        assertThat(trash.restore(athlete, item)).isEqualTo(TrashService.Restored.ANOTHER_PLAN);
        jdbc.update("DELETE FROM diet_plans WHERE id = ?", other);
        assertThat(trash.restore(athlete, item)).isEqualTo(TrashService.Restored.DONE);
        assertThat(count("SELECT count(*) FROM diet_plans WHERE user_id = ? AND kcal = 2600", athlete)).isOne();

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("dopo trenta giorni la notte la toglie")
    void theNightTakesTheOldOnes() {
        UUID athlete = ItUsers.insert(jdbc, "cestino-notte");
        UUID meal = UUID.randomUUID();
        jdbc.update("INSERT INTO nutrition_entries (id, user_id, logged_on, description, kcal, source, created_at)"
                + " VALUES (?, ?, CURRENT_DATE, 'Mela', 80, 'MANUAL', now())", meal, athlete);
        UUID item = trash.throwAwayMeal(athlete, meal).orElseThrow();
        jdbc.update("UPDATE trash_items SET deleted_at = now() - interval '31 days' WHERE id = ?", item);

        assertThat(trash.list(athlete)).as("oltre i trenta giorni la pagina non la mostra già").isEmpty();
        trash.purge();
        assertThat(count("SELECT count(*) FROM trash_items WHERE id = ?", item)).isZero();

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("una copia più vecchia di una colonna nuova torna, con il default; e il secondo per secondo torna con lei")
    void anOldCopyComesBackWithItsSeries() {
        UUID athlete = ItUsers.insert(jdbc, "cestino-vecchia");
        UUID run = run(athlete, Instant.now().minus(Duration.ofHours(5)), "FIT_UPLOAD", "fit-1");
        for (int second = 0; second < 3; second++) {
            jdbc.update("INSERT INTO telemetry_samples (time, activity_id, user_id, hr) VALUES (?, ?, ?, 140)",
                    java.sql.Timestamp.from(Instant.now().minus(Duration.ofHours(5)).plusSeconds(second)), run, athlete);
        }
        UUID item = trash.throwAwayActivity(athlete, run).orElseThrow();
        assertThat(count("SELECT count(*) FROM telemetry_samples WHERE activity_id = ?", run)).isZero();
        // La copia come la scriveva lo schema di prima: created_at (NOT NULL DEFAULT now()) non c'era ancora. Con il NULL
        // scritto il ripristino urtava il NOT NULL, e ogni copia più vecchia della migrazione restava nel Cestino.
        jdbc.update("UPDATE trash_items SET payload = jsonb_set(payload, '{tables,0,rows,0}',"
                + " (payload #> '{tables,0,rows,0}') - 'created_at') WHERE id = ?", item);

        assertThat(trash.restore(athlete, item)).isEqualTo(TrashService.Restored.DONE);
        assertThat(count("SELECT count(*) FROM activities WHERE id = ? AND created_at IS NOT NULL", run)).isOne();
        assertThat(count("SELECT count(*) FROM telemetry_samples WHERE activity_id = ?", run))
                .as("il .FIT non c'è più dopo l'import: i grafici tornano dalla copia o non tornano").isEqualTo(3);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("il consenso del telefono ritirato porta via anche le sue copie nel Cestino, e lascia le altre")
    void aWithdrawnConsentEmptiesThePhonesCopies() {
        UUID athlete = ItUsers.insert(jdbc, "cestino-consenso");
        UUID fromThePhone = run(athlete, Instant.now().minus(Duration.ofHours(8)), "HEALTHKIT", "hk-1");
        trash.throwAwayActivity(athlete, fromThePhone).orElseThrow();
        UUID meal = UUID.randomUUID();
        jdbc.update("INSERT INTO nutrition_entries (id, user_id, logged_on, description, kcal, source, created_at)"
                + " VALUES (?, ?, CURRENT_DATE, 'Riso', 400, 'MANUAL', now())", meal, athlete);
        trash.throwAwayMeal(athlete, meal).orElseThrow();

        phone.eraseAll(athlete);

        assertThat(trash.list(athlete)).extracting(TrashService.Entry::kind).containsExactly(TrashService.Kind.MEAL);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("un allenamento con accanto la stessa disciplina a meno di un'ora non torna, e resta nel Cestino")
    void theSameDisciplineWithinTheHourStaysOut() {
        UUID athlete = ItUsers.insert(jdbc, "cestino-ora");
        Instant start = Instant.now().minus(Duration.ofHours(6)).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        UUID first = run(athlete, start, "FIT_UPLOAD", "fit-a");
        UUID item = trash.throwAwayActivity(athlete, first).orElseThrow();
        // L'orologio la rimanda dopo l'eliminazione, come una riga nuova: scritta a mano qui, perché la fusione la unirebbe.
        jdbc.update("INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s)"
                + " VALUES (?, ?, 'GARMIN', 'g-1', ?, 'running', 3000)", UUID.randomUUID(), athlete,
                java.sql.Timestamp.from(start.plus(Duration.ofMinutes(30))));

        assertThat(trash.restore(athlete, item)).isEqualTo(TrashService.Restored.SAME_HOUR);
        assertThat(count("SELECT count(*) FROM activities WHERE id = ?", first)).isZero();
        assertThat(trash.list(athlete)).hasSize(1);

        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /** Una corsa di cinquanta minuti da una fonte esterna, salvata come la salva l'import. */
    private UUID run(UUID athlete, Instant start, String source, String externalId) {
        return activities.createWithResult(athlete, new NewActivity(start.truncatedTo(java.time.temporal.ChronoUnit.SECONDS),
                SportType.RUNNING.id(), 3000, null, 10000.0, null, null, null, null, null, null, null, 700, null,
                externalId, source), "Corsa").activityId();
    }

    private UUID gymSession(UUID athlete, Instant startedAt) {
        UUID session = UUID.randomUUID();
        UUID exercise = UUID.randomUUID();
        jdbc.update("INSERT INTO workout_sessions (id, user_id, plan_name, started_at, finished_at, sport)"
                + " VALUES (?, ?, 'Ipertrofia', ?, ?, 'STRENGTH')",
                session, athlete, Timestamp.from(startedAt), Timestamp.from(startedAt.plusSeconds(4553)));
        jdbc.update("INSERT INTO workout_exercise_notes (id, session_id, position, exercise_name) VALUES (?, ?, 1, 'Squat')",
                exercise, session);
        String[][] sets = {{"10", "60"}, {"10", "65"}, {"8", "70"}, {"8", "70"}};
        for (int i = 0; i < sets.length; i++) {
            jdbc.update("INSERT INTO workout_set_logs (id, exercise_note_id, position, reps, weight_kg, completed)"
                    + " VALUES (?, ?, ?, ?, CAST(? AS numeric), ?)",
                    UUID.randomUUID(), exercise, i + 1, sets[i][0], sets[i][1], i < 3);
        }
        return session;
    }

    private String setsOf(UUID session) {
        return jdbc.queryForObject("SELECT string_agg(l.position || ':' || l.reps || 'x' || l.weight_kg || ':' || l.completed,"
                + " ',' ORDER BY l.position) FROM workout_set_logs l JOIN workout_exercise_notes n ON n.id = l.exercise_note_id"
                + " WHERE n.session_id = ?", String.class, session);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
