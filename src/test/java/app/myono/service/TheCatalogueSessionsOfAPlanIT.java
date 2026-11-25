package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.DisciplineMix;
import app.myono.dto.PlanWishes;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;

/**
 * <b>Le sedute di Hyrox e di CrossFit di un piano vengono dal catalogo, ognuna con la sua scheda</b> (V252, DA-FARE §104
 * lotto 4), su PostgreSQL.
 *
 * <p>Il piano scriveva «Circuito · 25' a ritmo costante» e l'atleta si inventava la seduta. Ora la riga del calendario
 * porta il nome dell'allenamento e la scheda con cui si esegue; la scheda è a blocchi, di Myono, segnata con l'allenamento
 * e il livello da cui viene; lo stesso allenamento che torna usa la stessa scheda, e riscrivere il piano non ne aggiunge;
 * le settimane di scarico e quello che il catalogo non copre restano le righe di prima.
 */
@SpringBootTest
@RequiresDocker
class TheCatalogueSessionsOfAPlanIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanBookService book;
    @Autowired private PlanCalendar calendar;
    @Autowired private TrainingPlanService library;
    @Autowired private app.myono.repository.TrainingPlanRepository schedules;
    @Autowired private CatalogCards catalogCards;
    @Autowired private ProgrammeService programme;
    @Autowired private app.myono.repository.WeekProgressRepository weekProgress;

    private static PlanBookService.Request twelveWeeksOf(SportType sport) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null, sport, null, 12, null, null, null,
                null, null, (short) 4, null, null, false, Set.of(), PlanBookService.Choice.ASK, DisciplineMix.NONE,
                PlanBookService.Gym.NONE, PlanWishes.NONE);
    }

    private List<Map<String, Object>> sessionsOf(UUID planId) {
        return jdbc.queryForList("""
                SELECT s.note, s.plan_id, s.duration_min, s.distance_km, s.session_kind AS kind, p.from_workout, p.myono_wrote, p.sport AS card_sport
                  FROM planned_sessions s LEFT JOIN training_plans p ON p.id = s.plan_id
                 WHERE s.macro_cycle_id = ? ORDER BY s.planned_on""", planId);
    }

    @Test
    @DisplayName("un piano di Hyrox: la corsa sotto fatica e il circuito sono allenamenti del catalogo, con la scheda")
    void aHyroxPlanTakesItsSessionsFromTheCatalogue() {
        UUID athlete = ItUsers.insert(jdbc, "catalogue-hyrox");
        // La scheda di palestra che l'atleta aveva già: la sua, scritta prima di quelle del piano.
        schedules.save(new app.myono.model.TrainingPlan(UUID.randomUUID(), athlete, "Gambe"));
        var outcome = book.create(athlete, twelveWeeksOf(SportType.HYROX));
        assertThat(outcome.error()).isNull();

        List<Map<String, Object>> rows = sessionsOf(outcome.planId());
        List<Map<String, Object>> fromCatalogue = rows.stream().filter(row -> row.get("plan_id") != null).toList();
        assertThat(fromCatalogue).as("le sedute con una scheda").hasSizeGreaterThan(6).allSatisfy(row -> {
            assertThat((String) row.get("from_workout")).as("la scheda dice da quale allenamento viene, e a che livello")
                    .matches("hyrox_[a-z0-9_]+:BEGINNER");
            assertThat(row.get("myono_wrote")).isEqualTo(true);
            assertThat(row.get("card_sport")).isEqualTo("HYROX");
            assertThat((String) row.get("kind")).isIn("COMPROMISED", "METCON");
            assertThat(row.get("duration_min")).as("i minuti della versione").isNotNull();
            if ("COMPROMISED".equals(row.get("kind"))) {
                assertThat(row.get("distance_km")).as("i chilometri: la corsa e le stazioni (25/11)").isNotNull();
            }
            assertThat((String) row.get("note")).as("il nome dell'allenamento, quanto dura, a cosa serve")
                    .containsPattern("^[^·]+ · " + row.get("duration_min") + "' · \\S")
                    .doesNotStartWith("Circuito").doesNotStartWith("Corsa sotto fatica");
        });
        assertThat(rows.stream().filter(row -> row.get("plan_id") == null).map(row -> (String) row.get("kind")))
                .as("la corsa, la forza e il test restano del generatore").isNotEmpty();
        // Lo scarico (25/11): lo stesso giro, con la scheda, e la seduta a due terzi - la nota lo dice per prima cosa.
        assertThat(fromCatalogue.stream().map(row -> (String) row.get("note"))
                .filter(note -> note.matches("(?s)[^·]+ · \\d+' · (Settimana di scarico|Deload week): .*")))
                .as("le settimane di scarico hanno la loro seduta dal catalogo").isNotEmpty();

        // Lo stesso allenamento che torna usa la stessa scheda: una per allenamento, non una per seduta.
        long cards = jdbc.queryForObject(
                "SELECT count(*) FROM training_plans WHERE user_id = ? AND from_workout IS NOT NULL", Long.class, athlete);
        long distinct = fromCatalogue.stream().map(row -> row.get("from_workout")).distinct().count();
        assertThat(cards).isEqualTo(distinct).isLessThan(fromCatalogue.size());
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM training_plan_blocks b JOIN training_plans p ON p.id = b.plan_id WHERE p.user_id = ?",
                Long.class, athlete)).as("le schede hanno i loro blocchi").isGreaterThan(cards);

        // Riscrivere il piano ritrova le schede, e le sedute tornano le stesse.
        List<Object> before = fromCatalogue.stream().map(row -> row.get("plan_id")).toList();
        calendar.write(athlete, outcome.planId(), Locale.ITALIAN);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM training_plans WHERE user_id = ?", Long.class, athlete))
                .as("nessuna scheda in più: quelle del catalogo e la sua").isEqualTo(cards + 1);
        assertThat(sessionsOf(outcome.planId()).stream().filter(row -> row.get("plan_id") != null)
                .map(row -> row.get("plan_id")).toList()).isEqualTo(before);

        // La pagina del piano: la riga è l'allenamento, e porta la sua scheda.
        var week = calendar.week(athlete, outcome.planId(), 2, Locale.ITALIAN).orElseThrow();
        assertThat(week.rows()).filteredOn(row -> row.card() != null).isNotEmpty().allSatisfy(row -> {
            assertThat(library.find(athlete, row.card())).isPresent();
            assertThat(row.how()).as("quanto dura e a cosa serve, senza la frase degli esercizi di una palestra")
                    .matches("(?s)\\d+' · \\S.*");
        });
        // Le schede del catalogo non consumano il tetto delle cinquanta dell'atleta, e non coprono le sue sulla dashboard.
        // E il coach legge ancora la sua scheda di palestra, anche con dieci schede a blocchi più recenti davanti.
        assertThat(cards).as("abbastanza da riempire la pagina del coach").isGreaterThanOrEqualTo(10);
        assertThat(library.isFull(athlete)).isFalse();

        // Chi è al tetto con le sue cinquanta schede ha lo stesso il piano con le sedute eseguibili (Luca, 25/11): le
        // schede del catalogo non sentono il tetto. Un altro piano, a un altro livello, ne scrive di nuove.
        for (int n = 0; n < 49; n++) {
            schedules.save(new app.myono.model.TrainingPlan(UUID.randomUUID(), athlete, "Scheda " + n));
        }
        assertThat(library.isFull(athlete)).as("cinquanta sue").isTrue();
        jdbc.update("DELETE FROM training_plans WHERE user_id = ? AND from_workout IS NOT NULL", athlete);
        calendar.write(athlete, outcome.planId(), Locale.ITALIAN);
        assertThat(sessionsOf(outcome.planId()).stream().filter(row -> row.get("plan_id") != null).count())
                .as("al tetto, le sedute hanno ancora la loro scheda").isEqualTo(fromCatalogue.size());
        jdbc.update("DELETE FROM training_plans WHERE user_id = ? AND from_workout IS NULL AND name <> 'Gambe'", athlete);
        assertThat(library.count(athlete)).as("le sue: una").isEqualTo(1);
        assertThat(library.recent(athlete)).extracting(app.myono.dto.TrainingPlanView::name).containsExactly("Gambe");
        assertThat(library.forCoach(athlete)).extracting(app.myono.dto.TrainingPlanView::name).containsExactly("Gambe");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    /**
     * Il blocco verso una gara di Hyrox (25/11, Luca: «fallo»): la corsa sotto fatica e il circuito sono allenamenti del
     * catalogo con la loro scheda anche lì, come nei piani; il lungo, la corsa facile e la forza restano del blocco.
     */
    @Test
    @DisplayName("il blocco verso una gara di Hyrox: la corsa sotto fatica e il circuito dal catalogo, con la scheda")
    void aHyroxRaceBlockToo() {
        UUID athlete = ItUsers.pro(jdbc, "catalogue-hyrox-race");
        var race = new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), null, null, null, null, null, null,
                "Hyrox di prova", java.time.LocalDate.now().plusWeeks(12), app.myono.model.RaceGoal.HYROX, (short) 4, null,
                null, false, Set.of(), PlanBookService.Choice.ASK, DisciplineMix.NONE, PlanBookService.Gym.NONE,
                PlanWishes.NONE);
        var outcome = book.create(athlete, race);
        assertThat(outcome.error()).isNull();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT s.sport_type, s.session_kind AS kind, s.note, p.from_workout
                  FROM planned_sessions s LEFT JOIN training_plans p ON p.id = s.plan_id
                 WHERE s.macro_cycle_id = ? ORDER BY s.planned_on""", outcome.planId());
        assertThat(rows.stream().filter(row -> row.get("from_workout") != null).toList())
                .as("le sedute dal catalogo").hasSizeGreaterThan(6).allSatisfy(row -> {
                    assertThat(row.get("sport_type")).isEqualTo("HYROX");
                    assertThat((String) row.get("kind")).isIn("COMPROMISED", "METCON");
                    assertThat((String) row.get("from_workout")).startsWith("hyrox_");
                });
        assertThat(rows.stream().filter(row -> row.get("from_workout") == null).map(row -> (String) row.get("kind")))
                .as("il resto del blocco com'era").contains("STRENGTH").doesNotContain("COMPROMISED");
        assertThat(rows.stream().filter(row -> row.get("from_workout") != null).map(row -> (String) row.get("note")))
                .as("verso la gara la nota dice l'avvicinamento, non lo scarico")
                .anyMatch(note -> note.matches("(?s)[^·]+ · \\d+' · (Verso la gara|Towards the race): .*"));

        // La pagina del programma nomina, giorno per giorno, l'allenamento che il calendario ha scritto (revisione del
        // 25/11): con il test d'inizio e i giorni passati, una seconda scelta li sbagliava.
        Map<java.time.LocalDate, String> onTheCalendar = new java.util.HashMap<>();
        jdbc.queryForList("""
                SELECT s.planned_on, p.from_workout FROM planned_sessions s JOIN training_plans p ON p.id = s.plan_id
                 WHERE s.macro_cycle_id = ? AND p.from_workout IS NOT NULL""", outcome.planId())
                .forEach(row -> onTheCalendar.put(((java.sql.Date) row.get("planned_on")).toLocalDate(),
                        ((String) row.get("from_workout")).split(":")[0]));
        Map<java.time.LocalDate, String> onThePage = new java.util.HashMap<>();
        catalogCards.ofTheBlock(athlete, app.myono.model.RaceGoal.HYROX, programme.programme(athlete), null)
                .forEach((day, chosen) -> onThePage.put(day, chosen.workout().id()));
        assertThat(onThePage).isNotEmpty().isEqualTo(onTheCalendar);

        // La corsa dentro le sedute del catalogo (25/11, Luca: «Allenamento hyrox se ci sono km di corsa deve contarli»):
        // la riga la dice, e mai più dei chilometri della seduta, che contano anche le stazioni.
        List<Map<String, Object>> fromTheCatalogue = jdbc.queryForList("""
                SELECT s.id, s.run_km, s.distance_km, s.duration_min, s.note FROM planned_sessions s
                  JOIN training_plans p ON p.id = s.plan_id
                 WHERE s.macro_cycle_id = ? AND p.from_workout IS NOT NULL ORDER BY s.planned_on""", outcome.planId());
        assertThat(fromTheCatalogue).anySatisfy(row -> assertThat(row.get("run_km")).isNotNull())
                .allSatisfy(row -> {
                    if (row.get("run_km") != null) {
                        assertThat((java.math.BigDecimal) row.get("run_km"))
                                .isLessThanOrEqualTo((java.math.BigDecimal) row.get("distance_km"));
                    }
                });

        // Fatta, la corsa conta nella settimana di corsa: i chilometri, non il giorno.
        Map<String, Object> one = fromTheCatalogue.stream().filter(row -> row.get("run_km") != null).findFirst()
                .orElseThrow();
        UUID workout = UUID.randomUUID();
        java.time.Instant when = java.time.Instant.now().minusSeconds(3600);
        jdbc.update("""
                INSERT INTO activities (id, user_id, source, external_id, start_time, sport_type, duration_s, distance_m)
                VALUES (?, ?, 'WATCH', ?, ?, 'HYROX', 3600, 9000)""", workout, athlete, workout.toString(),
                java.sql.Timestamp.from(when));
        jdbc.update("UPDATE planned_sessions SET done_activity_id = ? WHERE id = ?", workout, one.get("id"));
        var week = weekProgress.since(athlete, when.minusSeconds(60), java.time.ZoneId.of("Europe/Rome"));
        assertThat(week.get(SportType.RUNNING)).as("la corsa della seduta di Hyrox").isNotNull();
        assertThat(week.get(SportType.RUNNING).distanceMeters())
                .isEqualTo(((java.math.BigDecimal) one.get("run_km")).doubleValue() * 1000, within(0.5));
        assertThat(week.get(SportType.RUNNING).days()).as("non è una corsa in più").isZero();
        assertThat(week.get(SportType.HYROX).distanceMeters()).as("l'Hyrox resta intero").isEqualTo(9000, within(0.5));
        jdbc.update("UPDATE planned_sessions SET done_activity_id = NULL WHERE id = ?", one.get("id"));

        // «Meno volume» (25/11, «Perche sparisce meno volume e più volume?»): riscritto il blocco, le sedute del catalogo
        // sono più corte, e la nota dice quanto farne della scheda.
        int before = fromTheCatalogue.stream().mapToInt(row -> ((Number) row.get("duration_min")).intValue()).sum();
        assertThat(programme.applyFeedback(athlete, 1, app.myono.model.ProgrammeAdjustment.LESS_VOLUME, null)).isTrue();
        book.writeTheBlock(athlete, java.util.Locale.ITALIAN);
        List<Map<String, Object>> less = jdbc.queryForList("""
                SELECT s.duration_min, s.note FROM planned_sessions s JOIN training_plans p ON p.id = s.plan_id
                 WHERE s.macro_cycle_id = ? AND p.from_workout IS NOT NULL""", outcome.planId());
        assertThat(less.stream().mapToInt(row -> ((Number) row.get("duration_min")).intValue()).sum())
                .as("meno minuti").isLessThan(before);
        assertThat(less).extracting(row -> (String) row.get("note"))
                .allMatch(note -> note.contains("Il volume del piano"));
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("un piano di CrossFit: il WOD, il circuito e l'aerobico dal catalogo; l'OCR resta com'era")
    void aCrossfitPlanToo() {
        UUID athlete = ItUsers.insert(jdbc, "catalogue-crossfit");
        var outcome = book.create(athlete, twelveWeeksOf(SportType.CROSSFIT));
        assertThat(outcome.error()).isNull();
        List<Map<String, Object>> withCard = sessionsOf(outcome.planId()).stream()
                .filter(row -> row.get("plan_id") != null).toList();
        assertThat(withCard).hasSizeGreaterThan(6).allSatisfy(row -> {
            assertThat((String) row.get("from_workout")).matches("cf_[a-z0-9_]+:BEGINNER");
            assertThat(row.get("card_sport")).isEqualTo("CROSSFIT");
        });
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM training_plan_blocks b JOIN training_plans p ON p.id = b.plan_id
                 WHERE p.user_id = ? AND b.catalog_id IS NOT NULL""", Long.class, athlete))
                .as("i blocchi nominano i loro esercizi (V251)").isPositive();

        UUID other = ItUsers.insert(jdbc, "catalogue-ocr");
        var ocr = book.create(other, twelveWeeksOf(SportType.OCR));
        assertThat(ocr.error()).isNull();
        assertThat(sessionsOf(ocr.planId())).as("l'OCR non è ancora nel catalogo: nessuna scheda").isNotEmpty()
                .allSatisfy(row -> assertThat(row.get("plan_id")).isNull());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM training_plans WHERE user_id = ?", Long.class, other))
                .isZero();
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", athlete, other);
    }
}
