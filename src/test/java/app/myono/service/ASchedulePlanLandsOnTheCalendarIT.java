package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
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

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.model.TrainingPlanBlock;
import app.myono.repository.TrainingPlanRepository;
import app.myono.service.SchedulePlanService.Entry;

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
    @Autowired private AthletePlans athletePlans;

    /**
     * Mette l'atleta sul Pro, che ha i piani gara (22/11, lotto 6; del Premium fino al 24/11): un piano con la gara, nuovo o diventato tale da
     * «Modifica il piano», è suo, e il Gratuito di un account appena inserito riceve la frase del piano.
     */
    private void onPro(UUID athlete) {
        jdbc.update("UPDATE users SET plan = 'PRO' WHERE id = ?", athlete);
        athletePlans.forget(athlete);
    }

    private UUID aRun(UUID athlete, String name, int metres) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> {
            TrainingPlan plan = new TrainingPlan(id, athlete, name, SportType.RUNNING);
            app.myono.dto.UniformBlocks.write(plan.addBlock(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK),
                    TrainingPlanBlock.Kind.WORK, 1, metres, null, "5:00/km", null, null);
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
                new Entry(DayOfWeek.WEDNESDAY, gym)), 4, null, false, false));

        assertThat(outcome.error()).isNull();
        // La finestra mobile scrive fino a quattro settimane da oggi (V152): quante sedute dipende dal giorno di oggi.
        LocalDate last = Collections.min(List.of(start.plusWeeks(4).minusDays(1),
                clock.now(athlete).today().plusDays(PlanCalendar.WINDOW_DAYS)));
        int expected = -2;
        for (LocalDate day = start; !day.isAfter(last); day = day.plusDays(1)) {
            expected += day.getDayOfWeek() == DayOfWeek.MONDAY ? 1 : day.getDayOfWeek() == DayOfWeek.WEDNESDAY ? 2 : 0;
        }
        assertThat(outcome.written()).isEqualTo(expected);
        assertThat(outcome.busy()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT kind FROM macro_cycles WHERE id = ?", String.class, outcome.planId()))
                .isEqualTo("SCHEDULES");
        assertThat(jdbc.queryForObject("SELECT race_on FROM macro_cycles WHERE id = ?", LocalDate.class,
                outcome.planId())).isEqualTo(start.plusWeeks(4).minusDays(1));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id IS NOT NULL
                  AND plan_day = planned_on AND user_id = ?
                """, Long.class, outcome.planId(), athlete)).isEqualTo((long) expected);
        assertThat(jdbc.queryForObject("""
                SELECT distance_km FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id = ? LIMIT 1
                """, java.math.BigDecimal.class, outcome.planId(), run)).isEqualByComparingTo("10.0");

        var page = plans.page(athlete, outcome.planId(), Locale.ITALIAN).orElseThrow();
        assertThat(page.weeks()).isEqualTo(4);
        assertThat(page.rows()).hasSize(1);
        assertThat(page.missing()).hasSize(2).allMatch(app.myono.dto.SchedulePlanView.Missing::busy);

        assertThat(plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.FRIDAY, run)), 8, null, false, false)).error())
                .as("un piano di schede aperto per volta").isEqualTo("schedulePlan.error.oneOpen");
        assertThat(library.delete(athlete, run)).as("la scheda e' in un piano aperto").isFalse();
        assertThat(schedules.findByIdAndUserId(run, athlete)).isPresent();

        assertThat(programme.deletePlan(athlete, outcome.planId())).isEqualTo(expected);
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
                List.of(new Entry(DayOfWeek.MONDAY, theirs)), 4, null, false, false)).error())
                .isEqualTo("schedulePlan.error.schedule");

        UUID mine = aRun(athlete, "Mia", 8000);
        UUID plan = plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.MONDAY, mine)), 4, null, false, false)).planId();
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

        // Il Gratuito non apre un piano gara (revisione del 22/11): la settimana tipo non passava dal controllo del piano.
        assertThat(plans.create(athlete, new SchedulePlanService.Request(null, everyDay, 8, event, false, false)).error())
                .isEqualTo(PlanFeatures.Feature.RACE_PLANS.messageKey());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM macro_cycles WHERE user_id = ?", Long.class, athlete))
                .isZero();
        onPro(athlete);

        var outcome = plans.create(athlete, new SchedulePlanService.Request(null, everyDay, 8, event, false, false));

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
                List.of(new Entry(DayOfWeek.SATURDAY, run)), 8, null, true, false));
        LocalDate first = jdbc.queryForObject("SELECT started_on FROM macro_cycles WHERE id = ?", LocalDate.class,
                outcome.planId()).plusDays(5);

        assertThat(jdbc.queryForObject("SELECT grows FROM macro_cycles WHERE id = ?", Boolean.class, outcome.planId()))
                .isTrue();
        assertThat(jdbc.queryForList("""
                SELECT distance_km FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on IN (?, ?, ?)
                ORDER BY planned_on
                """, BigDecimal.class, outcome.planId(), first, first.plusWeeks(1), first.plusWeeks(9)))
                .as("la quarta settimana, di scarico, la provano LoadGrowthTest e la finestra che va avanti")
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("10.0"), new BigDecimal("10.5"));
    }

    private List<Entry> everyDay(UUID schedule) {
        List<Entry> all = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            all.add(new Entry(day, schedule));
        }
        return all;
    }

    @Autowired private PlannedSessionService agenda;
    @Autowired private SchedulePlanWindow window;

    @Test
    @DisplayName("«Sempre»: quattro settimane in calendario, la finestra va avanti una volta sola anche in due (L4, V152)")
    void theWindowKeepsFourWeeks() throws Exception {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-forever");
        UUID run = aRun(athlete, "Lento", 8000);
        LocalDate today = clock.now(athlete).today();
        UUID plan = plans.create(athlete, new SchedulePlanService.Request(null, everyDay(run), null, null, false,
                true)).planId();

        assertThat(jdbc.queryForObject("SELECT open_ended FROM macro_cycles WHERE id = ?", Boolean.class, plan)).isTrue();
        assertThat(jdbc.queryForObject("SELECT max(planned_on) FROM planned_sessions WHERE macro_cycle_id = ?",
                LocalDate.class, plan)).isEqualTo(today.plusDays(PlanCalendar.WINDOW_DAYS));
        assertThat(jdbc.queryForObject("SELECT race_on = written_through FROM macro_cycles WHERE id = ?", Boolean.class,
                plan)).as("«Sempre» finisce dove arriva la finestra").isTrue();

        // Una settimana dopo, per finta: la finestra arriva solo a fra sette giorni.
        jdbc.update("DELETE FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on > ?", plan, today.plusDays(7));
        jdbc.update("UPDATE macro_cycles SET written_through = ?, race_on = ? WHERE id = ?", today.plusDays(7),
                today.plusDays(7), plan);
        ExecutorService two = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch go = new CountDownLatch(1);
            Future<Integer> home = two.submit(() -> { go.await(); return plans.topUp(athlete, plan); });
            Future<?> night = two.submit(() -> { go.await(); window.topUpTheWindows(); return null; });
            go.countDown();
            home.get();
            night.get();
        } finally {
            two.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT max(planned_on) FROM planned_sessions WHERE macro_cycle_id = ?",
                LocalDate.class, plan)).isEqualTo(today.plusDays(PlanCalendar.WINDOW_DAYS));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM (SELECT plan_day FROM planned_sessions WHERE macro_cycle_id = ?
                GROUP BY plan_day, plan_id HAVING count(*) > 1) twice
                """, Long.class, plan)).as("nessuna seduta scritta due volte").isZero();
    }

    @Test
    @DisplayName("la pausa toglie le sedute da fare e tiene le fatte; la ripresa le riscrive (L4)")
    void aPauseKeepsWhatWasDone() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-pause");
        UUID run = aRun(athlete, "Lento", 8000);
        UUID plan = plans.create(athlete, new SchedulePlanService.Request(null, everyDay(run), 4, null, false,
                false)).planId();
        UUID done = jdbc.queryForObject("""
                SELECT id FROM planned_sessions WHERE macro_cycle_id = ? ORDER BY planned_on LIMIT 1
                """, UUID.class, plan);
        jdbc.update("UPDATE planned_sessions SET status = 'DONE' WHERE id = ?", done);

        assertThat(plans.pause(athlete, plan)).isTrue();
        assertThat(jdbc.queryForObject("SELECT status FROM macro_cycles WHERE id = ?", String.class, plan))
                .isEqualTo("PAUSED");
        assertThat(jdbc.queryForList("SELECT id FROM planned_sessions WHERE macro_cycle_id = ?", UUID.class, plan))
                .containsExactly(done);
        assertThat(plans.create(athlete, new SchedulePlanService.Request(null, everyDay(run), 4, null, false,
                false)).error()).as("in pausa e' ancora il piano aperto").isEqualTo("schedulePlan.error.oneOpen");
        assertThat(library.delete(athlete, run)).as("la scheda di un piano in pausa resta").isFalse();

        assertThat(plans.resume(athlete, plan)).isTrue();
        assertThat(jdbc.queryForObject("SELECT status FROM macro_cycles WHERE id = ?", String.class, plan))
                .isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND status = 'PLANNED'",
                Long.class, plan)).isPositive();
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions s WHERE s.macro_cycle_id = ? AND s.plan_day = (
                  SELECT plan_day FROM planned_sessions WHERE id = ?)
                """, Long.class, plan, done)).as("il giorno fatto non si riscrive").isEqualTo(1L);
    }

    @Test
    @DisplayName("«Modifica il piano»: la seduta spostata resta dov'e', le altre seguono le schede nuove (L4)")
    void anEditLeavesTheMovedSession() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-edit");
        UUID run = aRun(athlete, "Lento", 8000);
        UUID gym = aGym(athlete);
        UUID plan = plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.MONDAY, run)), 4, null, false, false)).planId();
        UUID first = jdbc.queryForObject("""
                SELECT id FROM planned_sessions WHERE macro_cycle_id = ? ORDER BY planned_on LIMIT 1
                """, UUID.class, plan);
        LocalDate monday = jdbc.queryForObject("SELECT planned_on FROM planned_sessions WHERE id = ?", LocalDate.class,
                first);
        assertThat(agenda.moveTo(athlete, first, monday.plusDays(1))).isNull();

        var edited = plans.edit(athlete, plan, new SchedulePlanService.Edit("Base", List.of(
                new Entry(DayOfWeek.MONDAY, gym), new Entry(DayOfWeek.THURSDAY, run)), false, 4, false, null));

        assertThat(edited.error()).isNull();
        assertThat(jdbc.queryForObject("SELECT planned_on FROM planned_sessions WHERE id = ?", LocalDate.class, first))
                .as("la seduta spostata e' ancora li'").isEqualTo(monday.plusDays(1));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id = ? AND plan_day = ?
                """, Long.class, plan, run, monday)).as("il suo posto non si riscrive").isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND plan_id = ?",
                Long.class, plan, gym)).as("la palestra del lunedi'").isPositive();
        assertThat(jdbc.queryForObject("SELECT title FROM macro_cycles WHERE id = ?", String.class, plan))
                .isEqualTo("Base");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM macro_cycle_days WHERE cycle_id = ?", Long.class, plan))
                .isEqualTo(2L);
    }

    @Test
    @DisplayName("«Modifica il piano» cambia la durata e la gara: piu' corto toglie le sedute oltre la fine, la gara la ricollega")
    void anEditChangesTheLengthAndTheRace() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-reshape");
        UUID run = aRun(athlete, "Lento", 8000);
        LocalDate today = clock.now(athlete).today();
        UUID plan = plans.create(athlete, new SchedulePlanService.Request(null, everyDay(run), 12, null, false,
                false)).planId();
        LocalDate start = jdbc.queryForObject("SELECT started_on FROM macro_cycles WHERE id = ?", LocalDate.class, plan);

        assertThat(plans.edit(athlete, plan, new SchedulePlanService.Edit(null, everyDay(run), false, 4, false, null))
                .error()).isNull();
        assertThat(jdbc.queryForObject("SELECT race_on FROM macro_cycles WHERE id = ?", LocalDate.class, plan))
                .isEqualTo(start.plusWeeks(4).minusDays(1));
        assertThat(jdbc.queryForObject("SELECT max(planned_on) FROM planned_sessions WHERE macro_cycle_id = ?",
                LocalDate.class, plan)).isBeforeOrEqualTo(start.plusWeeks(4).minusDays(1));

        LocalDate raceDay = today.plusWeeks(3).with(DayOfWeek.SUNDAY);
        UUID race = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'RACE', 'Dieci')",
                race, athlete, raceDay);
        // «Modifica il piano» con una gara fa diventare il piano un piano gara: per il Gratuito no (revisione del 22/11).
        assertThat(plans.edit(athlete, plan, new SchedulePlanService.Edit(null, everyDay(run), false, null, false,
                race)).error()).isEqualTo(PlanFeatures.Feature.RACE_PLANS.messageKey());
        assertThat(jdbc.queryForList("SELECT event_id FROM plan_events WHERE cycle_id = ?", UUID.class, plan)).isEmpty();
        onPro(athlete);
        for (int twice = 0; twice < 2; twice++) {
            assertThat(plans.edit(athlete, plan, new SchedulePlanService.Edit(null, everyDay(run), false, null, false,
                    race)).error()).isNull();
        }
        assertThat(jdbc.queryForObject("SELECT race_on FROM macro_cycles WHERE id = ?", LocalDate.class, plan))
                .isEqualTo(raceDay);
        assertThat(jdbc.queryForList("SELECT event_id FROM plan_events WHERE cycle_id = ?", UUID.class, plan))
                .as("la stessa gara scelta due volte resta collegata una volta").containsExactly(race);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on = ?",
                Long.class, plan, raceDay)).as("il giorno della gara non ha seduta").isZero();
        assertThat(plans.edited(athlete, plan).orElseThrow().eventId()).isEqualTo(race);
    }

    @Test
    @DisplayName("una scheda cambiata cambia le sedute da fare del piano che la usa (L4, decisione 2)")
    void aChangedScheduleRewritesThePlan() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-changed");
        UUID run = aRun(athlete, "Lento", 8000);
        UUID plan = plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.SATURDAY, run)), 4, null, false, false)).planId();
        UUID block = library.find(athlete, run).orElseThrow().blocks().get(0).id();

        app.myono.dto.PlanBlocksForm form = new app.myono.dto.PlanBlocksForm();
        form.setName("Lento");
        form.setSport("RUNNING");
        app.myono.dto.PlanBlocksForm.BlockRow row = app.myono.dto.PlanBlocksForm.BlockRow.uniform(
                TrainingPlanBlock.Kind.WORK, 1, 12000, null, "5:00/km", null, null);
        row.setId(block);
        form.getBlocks().add(row);
        assertThat(library.saveBlocks(athlete, run, form, null)).isEmpty();

        assertThat(jdbc.queryForList("SELECT DISTINCT distance_km FROM planned_sessions WHERE macro_cycle_id = ?",
                BigDecimal.class, plan)).usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("12.0"));
    }

    @Test
    @DisplayName("un piano «Sempre» senza una seduta fatta da tre settimane si ferma da solo (L4)")
    void aForeverPlanStops() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-stops");
        UUID run = aRun(athlete, "Lento", 8000);
        LocalDate today = clock.now(athlete).today();
        UUID plan = plans.create(athlete, new SchedulePlanService.Request(null, everyDay(run), null, null, false,
                true)).planId();
        jdbc.update("UPDATE macro_cycles SET started_on = ?, written_through = ?, race_on = ? WHERE id = ?",
                today.minusWeeks(4), today.plusDays(7), today.plusDays(7), plan);
        jdbc.update("""
                INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, macro_cycle_id, plan_id, plan_day)
                VALUES (gen_random_uuid(), ?, 'RUNNING', ?, ?, ?, ?)
                """, athlete, today.minusDays(3), plan, run, today.minusDays(3));

        plans.topUp(athlete, plan);

        assertThat(jdbc.queryForObject("SELECT status FROM macro_cycles WHERE id = ?", String.class, plan))
                .isEqualTo("ABANDONED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM planned_sessions WHERE macro_cycle_id = ? AND planned_on >= ?",
                Long.class, plan, today)).isZero();
    }

    @Test
    @DisplayName("un piano che comincia fra piu' di quattro settimane: niente in calendario, e niente «rimasto fuori»")
    void aFarPlanIsNotMissingAnything() {
        UUID athlete = ItUsers.insert(jdbc, "schedule-plan-far");
        UUID run = aRun(athlete, "Lungo", 16000);
        LocalDate race = clock.now(athlete).today().plusWeeks(20).with(DayOfWeek.SUNDAY);
        UUID event = UUID.randomUUID();
        jdbc.update("INSERT INTO athlete_events (id, user_id, event_on, kind, title) VALUES (?, ?, ?, 'RACE', 'Maratona')",
                event, athlete, race);
        onPro(athlete);

        var outcome = plans.create(athlete, new SchedulePlanService.Request(null,
                List.of(new Entry(DayOfWeek.SUNDAY, run)), 8, event, false, false));

        assertThat(outcome.written()).isZero();
        var page = plans.page(athlete, outcome.planId(), Locale.ITALIAN).orElseThrow();
        assertThat(page.started()).isFalse();
        assertThat(page.missing()).as("la prima settimana non e' ancora scritta: non manca niente").isEmpty();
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
                            List.of(new Entry(DayOfWeek.TUESDAY, run)), 4, null, false, false));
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
