package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.DatabaseIntegrationTestBase;
import app.hybrx.ItUsers;
import app.hybrx.RequiresDocker;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlan;
import app.hybrx.model.TrainingPlanBlock;
import app.hybrx.repository.TrainingPlanRepository;
import app.hybrx.service.SchedulePlanService.Entry;

/**
 * <b>Un piano fatto di schede arriva nel calendario, e il database tiene le sue regole</b> (V150, DA-FARE §37 L2).
 *
 * <p>Le righe portano la scheda, il piano e il giorno per cui sono scritte; un giorno con una seduta scritta a mano si
 * salta e la pagina lo dice; un piano di schede aperto per volta, anche con due richieste nello stesso istante; la
 * scheda di un altro atleta non entra, ne' dal servizio ne' dal database; una scheda di un piano aperto non si
 * elimina; eliminare il piano porta via i giorni.
 */
@SpringBootTest
@RequiresDocker
class ASchedulePlanLandsOnTheCalendarIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private TrainingPlanRepository schedules;
    @Autowired private SchedulePlanService plans;
    @Autowired private TrainingPlanService library;
    @Autowired private ProgrammeService programme;
    @Autowired private AthleteClock clock;

    private UUID aRun(UUID athlete, String name, int metres) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            TrainingPlan plan = new TrainingPlan(id, athlete, name, SportType.RUNNING);
            plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK)
                    .update(TrainingPlanBlock.Kind.WORK, (short) 1, metres, null, "5:00/km", null, null);
            schedules.save(plan);
        });
        return id;
    }

    private UUID aGym(UUID athlete) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> schedules.save(new TrainingPlan(id, athlete, "Gambe")));
        return id;
    }

    @Test
    @DisplayName("le sedute portano scheda, piano e giorno; un giorno scritto a mano si salta e la pagina lo dice")
    void theWeeksLandWithTheirSchedule() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan");
        UUID gym = aGym(athlete);
        UUID run = aRun(athlete, "Lento", 10000);
        LocalDate start = SchedulePlanService.startOf(clock.now(athlete).today(), 4, null);
        // Una seduta scritta a mano il primo mercoledi': quel giorno e' occupato.
        jdbc.update("INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES (?, ?, 'WALKING', ?)",
                UUID.randomUUID(), athlete, start.plusDays(2));

        var outcome = plans.create(athlete, new SchedulePlanService.Request("Base", List.of(
                new Entry(DayOfWeek.MONDAY, gym), new Entry(DayOfWeek.WEDNESDAY, run),
                new Entry(DayOfWeek.WEDNESDAY, gym)), 4, null, false));

        assertThat(outcome.error()).isNull();
        assertThat(outcome.written()).isEqualTo(10);
        assertThat(outcome.busy()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT kind FROM macro_cycles WHERE id = ?", String.class, outcome.planId()))
                .isEqualTo("SCHEDULES");
        assertThat(jdbc.queryForObject("SELECT race_on FROM macro_cycles WHERE id = ?", LocalDate.class,
                outcome.planId())).isEqualTo(start.plusWeeks(4).minusDays(1));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id IS NOT NULL
                  AND plan_day = planned_on AND user_id = ?
                """, Long.class, outcome.planId(), athlete)).isEqualTo(10L);
        assertThat(jdbc.queryForObject("""
                SELECT distance_km FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id = ? LIMIT 1
                """, java.math.BigDecimal.class, outcome.planId(), run)).isEqualByComparingTo("10.0");

        var page = plans.page(athlete, outcome.planId(), Locale.ITALIAN).orElseThrow();
        assertThat(page.weeks()).isEqualTo(4);
        assertThat(page.rows()).hasSize(1);
        assertThat(page.missing()).hasSize(2).allMatch(app.hybrx.dto.SchedulePlanView.Missing::busy);

        assertThat(plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.FRIDAY, run)), 8, null, false)).error())
                .as("un piano di schede aperto per volta").isEqualTo("schedulePlan.error.oneOpen");
        assertThat(library.delete(athlete, run)).as("la scheda e' in un piano aperto").isFalse();
        assertThat(schedules.findByIdAndUserId(run, athlete)).isPresent();

        assertThat(programme.deletePlan(athlete, outcome.planId())).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM macro_cycle_days WHERE user_id = ?", Long.class, athlete))
                .as("i giorni se ne vanno con il piano").isZero();
        assertThat(library.delete(athlete, run)).isTrue();
    }

    @Test
    @DisplayName("la scheda di un altro atleta non entra: il servizio la rifiuta, e il database anche")
    void anotherAthletesScheduleStaysOut() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-owner");
        UUID other = ItUsers.insert(jdbc, "schedule-plan-other");
        UUID theirs = aRun(other, "Loro", 8000);

        assertThat(plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.MONDAY, theirs)), 4, null, false)).error())
                .isEqualTo("schedulePlan.error.schedule");

        UUID mine = aRun(athlete, "Mia", 8000);
        UUID plan = plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.MONDAY, mine)), 4, null, false)).planId();
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO macro_cycle_days (id, user_id, cycle_id, weekday, slot, plan_id)
                VALUES (gen_random_uuid(), ?, ?, 2, 1, ?)
                """, athlete, plan, theirs)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO macro_cycles (id, user_id, goal, race_on, started_on, kind)
                VALUES (gen_random_uuid(), ?, 'HYROX', current_date + 30, current_date, 'SCHEDULES')
                """, athlete)).as("un piano di schede non e' mai un blocco del generatore")
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("verso una gara: il piano finisce li', la gara non ha seduta, i due giorni prima sono facili")
    void aRaceEndsThePlan() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-race");
        UUID run = aRun(athlete, "Lungo", 16000);
        LocalDate today = clock.now(athlete).today();
        LocalDate race = today.plusWeeks(3).with(DayOfWeek.SUNDAY);
        UUID event = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'RACE', 'Mezza')",
                event, athlete, race);
        List<Entry> everyDay = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            everyDay.add(new Entry(day, run));
        }

        var outcome = plans.create(athlete, new SchedulePlanService.Request(null, everyDay, 8, event, false));

        assertThat(outcome.error()).isNull();
        assertThat(jdbc.queryForObject("SELECT race_on FROM macro_cycles WHERE id = ?", LocalDate.class,
                outcome.planId())).isEqualTo(race);
        assertThat(jdbc.queryForObject("SELECT title FROM macro_cycles WHERE id = ?", String.class, outcome.planId()))
                .as("senza un nome, il piano prende quello della gara").isEqualTo("Mezza");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM plan_events WHERE cycle_id = ? AND event_id = ?",
                Long.class, outcome.planId(), event)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?",
                Long.class, outcome.planId(), race)).isZero();
        assertThat(jdbc.queryForObject("SELECT distance_km FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?",
                java.math.BigDecimal.class, outcome.planId(), race.minusDays(1))).isEqualByComparingTo("8.0");
    }

    @Test
    @DisplayName("con il carico che cresce la seconda settimana e' piu' lunga, la quarta scarica (L3, V151)")
    void theLoadGrows() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-grows");
        UUID run = aRun(athlete, "Lento", 10000);
        var outcome = plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.SATURDAY, run)), 8, null, true));
        LocalDate first = jdbc.queryForObject("SELECT started_on FROM macro_cycles WHERE id = ?", LocalDate.class,
                outcome.planId()).plusDays(5);

        assertThat(jdbc.queryForObject("SELECT grows FROM macro_cycles WHERE id = ?", Boolean.class, outcome.planId()))
                .isTrue();
        assertThat(jdbc.queryForList("""
                SELECT distance_km FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on IN (?, ?, ?)
                ORDER BY planned_on
                """, BigDecimal.class, outcome.planId(), first, first.plusWeeks(1), first.plusWeeks(3)))
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("10.0"), new BigDecimal("10.5"), new BigDecimal("7.5"));
    }

    @Test
    @DisplayName("due «Metti in calendario» nello stesso istante: uno crea, l'altro riceve la frase, nessun 500")
    void twoAtOnceMakeOne() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-twice");
        UUID run = aRun(athlete, "Lento", 8000);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService two = Executors.newFixedThreadPool(2);
        try {
            List<Future<SchedulePlanService.Outcome>> both = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                both.add(two.submit(() -> {
                    go.await();
                    return plans.create(athlete, new SchedulePlanService.Request(null,
                            List.of(new Entry(DayOfWeek.TUESDAY, run)), 4, null, false));
                }));
            }
            go.countDown();
            List<SchedulePlanService.Outcome> outcomes = new ArrayList<>();
            for (Future<SchedulePlanService.Outcome> one : both) {
                outcomes.add(one.get());
            }
            assertThat(outcomes).filteredOn(SchedulePlanService.Outcome::created).hasSize(1);
            assertThat(outcomes).filteredOn(one -> !one.created()).extracting(SchedulePlanService.Outcome::error)
                    .containsExactly("schedulePlan.error.oneOpen");
        } finally {
            two.shutdownNow();
        }
    }
}
