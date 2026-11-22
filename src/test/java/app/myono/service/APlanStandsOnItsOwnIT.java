package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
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
import app.myono.model.EventKind;
import app.myono.model.PlanPurpose;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;

/**
 * Un piano sta in piedi da solo, un evento anche, e collegarli e' una scelta (V128), su PostgreSQL.
 *
 * <p>Chiesto da Luca il 03/10: <i>«l'utente deve poter creare un evento senza per forza creare un piano
 * o collegarlo a un piano esistente; allo stesso modo deve poter creare un piano generico senza
 * collegarlo a un evento o a un altro piano»</i>. Fino ad allora un piano era un blocco verso una gara,
 * uno solo aperto per atleta - un indice parziale - e nasceva solo dal foglio della gara.
 *
 * <p>Sul database vero, perche' le regole che contano sono sue: l'indice che vuole un solo blocco verso
 * una gara aperto ma piu' piani accanto, il {@code CHECK} degli scopi, le cascate di {@code
 * plan_events}, e l'ordine delle scritture di una fusione (chiuso prima, poi l'altro).
 */
@SpringBootTest
@RequiresDocker
class APlanStandsOnItsOwnIT extends DatabaseIntegrationTestBase {

    /**
     * Le date del piano che queste prove guardano: le gare e le altre date collegate, non i test, che dal 03/11 il piano segna
     * da sé con le sue settimane (PlanTests) e che hanno le loro prove (APlanMarksItsTestsTest, APlanForgetsItsTestsIT).
     */
    private static final String PLAN_DATES = "SELECT count(*) FROM plan_events l JOIN athlete_events e ON e.id = l.event_id"
            + " WHERE l.cycle_id = ? AND e.kind <> 'TEST'";
    private static final String PLAN_DATE_IDS = "SELECT l.event_id FROM plan_events l JOIN athlete_events e"
            + " ON e.id = l.event_id WHERE l.cycle_id = ? AND e.kind <> 'TEST'";


    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanBookService book;
    @Autowired private AthleteEventService events;

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Rome"));

    private static PlanBookService.Request swimming(int weeks) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT),
                null, SportType.SWIMMING, null, weeks, null, null, null, null, null, null, null, null,
                false, Set.of(), PlanBookService.Choice.ASK);
    }

    private static PlanBookService.Request race(RaceGoal goal, LocalDate day, String name,
            PlanBookService.Choice choice) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.RACE), null, null, null, null, null,
                null, name, day, goal, (short) 5, null, null, false, Set.of(), choice);
    }

    @Test
    @DisplayName("un piano per migliorare si crea senza una gara, e accanto a un blocco verso una gara")
    void anImprovingPlanLivesBesideARaceBlock() {
        UUID athlete = ItUsers.premium(jdbc, "plan-alone");

        var swim = book.create(athlete, swimming(8));
        var marathon = book.create(athlete, race(RaceGoal.MARATHON, TODAY.plusWeeks(16), "Roma",
                PlanBookService.Choice.ASK));

        assertThat(swim.created()).isTrue();
        assertThat(marathon.created()).as("un blocco e un piano senza gara convivono: l'indice e' sui blocchi").isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM macro_cycles WHERE user_id = ? AND status = 'ACTIVE'",
                Integer.class, athlete)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT purposes FROM macro_cycles WHERE id = ?", String.class, swim.planId()))
                .isEqualTo("IMPROVE_SPORT");
        assertThat(jdbc.queryForObject("SELECT discipline FROM macro_cycles WHERE id = ?", String.class, swim.planId()))
                .as("migliorare in uno sport che e' una disciplina di Myono: la disciplina, non un nome scritto")
                .isEqualTo("SWIMMING");
        assertThat(jdbc.queryForObject(PLAN_DATES, Integer.class, swim.planId()))
                .as("nessuna data: un piano non ha bisogno di una gara").isZero();
        assertThat(jdbc.queryForObject(PLAN_DATES, Integer.class,
                marathon.planId()))
                .as("lo scopo «Gara» segna la gara sul calendario e la collega").isEqualTo(1);
    }

    @Test
    @DisplayName("un secondo blocco verso una gara chiede, e «collegali» ne fa uno verso la gara piu' lontana")
    void aSecondRaceAsksAndMergeKeepsOneBlock() {
        UUID athlete = ItUsers.premium(jdbc, "plan-merge-race");
        var half = book.create(athlete, race(RaceGoal.HALF_MARATHON, TODAY.plusWeeks(6), "Firenze",
                PlanBookService.Choice.ASK));

        var asked = book.create(athlete, race(RaceGoal.MARATHON, TODAY.plusWeeks(20), "Roma",
                PlanBookService.Choice.ASK));
        assertThat(asked.asks()).isTrue();
        assertThat(asked.conflict().id()).isEqualTo(half.planId());

        var merged = book.create(athlete, race(RaceGoal.MARATHON, TODAY.plusWeeks(20), "Roma",
                PlanBookService.Choice.MERGE));

        assertThat(merged.planId()).as("resta il blocco che c'era").isEqualTo(half.planId());
        assertThat(jdbc.queryForObject("SELECT goal FROM macro_cycles WHERE id = ?", String.class, half.planId()))
                .as("la gara piu' lontana diventa il traguardo").isEqualTo("MARATHON");
        assertThat(jdbc.queryForObject("SELECT race_on FROM macro_cycles WHERE id = ?", LocalDate.class, half.planId()))
                .isEqualTo(TODAY.plusWeeks(20));
        assertThat(jdbc.queryForObject(PLAN_DATES, Integer.class,
                half.planId())).as("e la mezza resta una data del piano, la tappa").isEqualTo(2);
    }

    @Test
    @DisplayName("«sostituisci» chiude il blocco di prima e apre il nuovo")
    void replaceClosesTheOldBlock() {
        UUID athlete = ItUsers.premium(jdbc, "plan-replace");
        var half = book.create(athlete, race(RaceGoal.HALF_MARATHON, TODAY.plusWeeks(6), "Firenze",
                PlanBookService.Choice.ASK));

        var hyrox = book.create(athlete, race(RaceGoal.HYROX, TODAY.plusWeeks(10), "Milano",
                PlanBookService.Choice.REPLACE));

        assertThat(hyrox.created()).isTrue();
        assertThat(jdbc.queryForObject("SELECT status FROM macro_cycles WHERE id = ?", String.class, half.planId()))
                .isEqualTo("ABANDONED");
    }

    @Test
    @DisplayName("collegare due piani li fonde: resta il blocco, l'altro e' MERGED e le sue date passano")
    void linkingTwoPlansMergesThem() {
        UUID athlete = ItUsers.premium(jdbc, "plan-merge-plans");
        UUID rientro = events.add(athlete, TODAY.plusWeeks(2), EventKind.RETURN, "Rientro", null,
                SportType.RUNNING, null, null).orElseThrow();
        var swim = book.create(athlete, swimming(8));
        book.link(athlete, swim.planId(), List.of(rientro), List.of());
        var marathon = book.create(athlete, race(RaceGoal.MARATHON, TODAY.plusWeeks(16), "Roma",
                PlanBookService.Choice.ASK));

        var survivor = book.link(athlete, swim.planId(), List.of(), List.of(marathon.planId()));

        assertThat(survivor).contains(marathon.planId());
        assertThat(jdbc.queryForObject("SELECT status FROM macro_cycles WHERE id = ?", String.class, swim.planId()))
                .isEqualTo("MERGED");
        assertThat(jdbc.queryForObject("SELECT purposes FROM macro_cycles WHERE id = ?", String.class,
                marathon.planId())).isEqualTo("RACE,IMPROVE_SPORT");
        assertThat(jdbc.queryForList(PLAN_DATE_IDS, UUID.class,
                marathon.planId())).contains(rientro);
        assertThat(book.book(athlete, 0, Locale.ITALIAN).open()).hasSize(1);
    }

    @Test
    @DisplayName("una data o un piano di un altro atleta non si collegano e non si leggono")
    void somebodyElsesRowsAreNothing() {
        UUID mine = ItUsers.premium(jdbc, "plan-owner");
        UUID theirs = ItUsers.premium(jdbc, "plan-other");
        UUID theirRace = events.add(theirs, TODAY.plusWeeks(3), EventKind.RACE, "Loro", null,
                SportType.RUNNING, null, null).orElseThrow();
        var theirPlan = book.create(theirs, swimming(4));
        var myPlan = book.create(mine, swimming(4));

        book.link(mine, myPlan.planId(), List.of(theirRace), List.of(theirPlan.planId()));

        assertThat(jdbc.queryForObject(PLAN_DATES, Integer.class,
                myPlan.planId())).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM macro_cycles WHERE id = ?", String.class,
                theirPlan.planId())).isEqualTo("ACTIVE");
        assertThat(book.card(mine, theirPlan.planId(), Locale.ITALIAN)).isEmpty();
        assertThat(book.link(mine, theirPlan.planId(), List.of(), List.of())).isEmpty();
    }

    @Test
    @DisplayName("cancellare la data toglie il legame, e il piano resta")
    void deletingTheDateDropsTheLink() {
        UUID athlete = ItUsers.premium(jdbc, "plan-cascade");
        UUID test = events.add(athlete, TODAY.plusWeeks(3), EventKind.TEST, "Test 5 km", null,
                SportType.RUNNING, null, null).orElseThrow();
        var plan = book.create(athlete, swimming(6));
        book.link(athlete, plan.planId(), List.of(test), List.of());

        assertThat(events.remove(athlete, test)).isTrue();

        assertThat(jdbc.queryForObject(PLAN_DATES, Integer.class,
                plan.planId())).isZero();
        assertThat(book.card(athlete, plan.planId(), Locale.ITALIAN)).isPresent();
    }

    @Test
    @DisplayName("oltre sei piani aperti non se ne apre un settimo")
    void theOpenPlansHaveACap() {
        UUID athlete = ItUsers.premium(jdbc, "plan-cap");
        for (int i = 0; i < PlanBookService.MOST_OPEN; i++) {
            assertThat(book.create(athlete, swimming(4)).created()).isTrue();
        }

        assertThat(book.create(athlete, swimming(4)).error()).isEqualTo("trainingPlan.error.tooMany");
    }
}
