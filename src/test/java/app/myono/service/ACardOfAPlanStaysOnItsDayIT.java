package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Date;
import java.time.DayOfWeek;
import java.util.EnumSet;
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
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.DisciplineMix;
import app.myono.dto.GymDays;
import app.myono.model.PlanPurpose;
import app.myono.model.SportType;
import app.myono.model.TrainingPlan;
import app.myono.repository.MacroCycleCardRepository;
import app.myono.repository.TrainingPlanRepository;

/**
 * A card has the day the athlete gave it (29/12, from a tester: three cards said on Monday, Wednesday and Friday in «Nuovo piano»
 * were in the calendar on other days). The plan knew which cards to use, and not when.
 */
@SpringBootTest
@RequiresDocker
class ACardOfAPlanStaysOnItsDayIT extends DatabaseIntegrationTestBase {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private TrainingPlanRepository schedules;
    @Autowired private MacroCycleCardRepository planCards;
    @Autowired private PlanBookService book;

    private UUID aGym(UUID athlete, String name) {
        UUID id = UUID.randomUUID();
        transactions.executeWithoutResult(status -> schedules.save(new TrainingPlan(id, athlete, name)));
        return id;
    }

    private static PlanBookService.Request plan(SportType discipline, String mix, Set<DayOfWeek> days, GymDays gym) {
        return new PlanBookService.Request(EnumSet.of(PlanPurpose.IMPROVE_SPORT), null, discipline, null, 6, null, null, null, null, null,
                (short) days.size(), null, null, false, EnumSet.complementOf(EnumSet.copyOf(days)), PlanBookService.Choice.ASK,
                DisciplineMix.read(mix), new PlanBookService.Gym(null, null, gym));
    }

    /** The weekdays each card has in the whole plan, and how many times each. */
    private Map<UUID, Map<DayOfWeek, Long>> weekdaysOfTheCards(UUID athlete, UUID plan) {
        return jdbc.query("SELECT plan_id, planned_on FROM planned_sessions WHERE user_id = ? AND macro_cycle_id = ? AND plan_id IS NOT NULL",
                (row, n) -> Map.entry(row.getObject(1, UUID.class), row.getObject(2, Date.class).toLocalDate()), athlete, plan).stream()
                .collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.groupingBy(one -> one.getValue().getDayOfWeek(), Collectors.counting())));
    }

    @Test
    @DisplayName("corsa e palestra: la scheda del lunedì è di lunedì e quella del giovedì di giovedì, in tutte le settimane")
    void besideTheRuns() {
        UUID athlete = ItUsers.insert(jdbc, "card-days-runs");
        UUID legs = aGym(athlete, "Gambe");
        UUID push = aGym(athlete, "Spinta");
        for (Map<DayOfWeek, UUID> theirs : List.of(Map.of(DayOfWeek.MONDAY, legs, DayOfWeek.THURSDAY, push),
                Map.of(DayOfWeek.MONDAY, push, DayOfWeek.THURSDAY, legs))) {
            var made = book.create(athlete, plan(SportType.RUNNING, "RUNNING:2,STRENGTH:2",
                    Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY), new GymDays(theirs, null, null)));
            assertThat(made.error()).isNull();
            Map<UUID, Map<DayOfWeek, Long>> on = weekdaysOfTheCards(athlete, made.planId());
            theirs.forEach((day, card) -> assertThat(on.get(card)).as("sempre e solo di %s", day).containsOnlyKeys(day)
                    .allSatisfy((which, times) -> assertThat(times).as("di settimana in settimana").isGreaterThanOrEqualTo(3)));
            assertThat(planCards.ofPlan(athlete, made.planId())).extracting(row -> row.getWeekday())
                    .containsExactly(DayOfWeek.MONDAY, DayOfWeek.THURSDAY);
            book.close(athlete, made.planId());
        }
    }

    @Test
    @DisplayName("solo palestra: la stessa scheda in due giorni sta in tutti e due, e il giorno senza scheda resta di Myono")
    void theSameCardTwice() {
        UUID athlete = ItUsers.insert(jdbc, "card-days-gym");
        UUID full = aGym(athlete, "Full body");
        UUID push = aGym(athlete, "Spinta");
        Set<DayOfWeek> days = Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY);
        var made = book.create(athlete, plan(SportType.STRENGTH, "STRENGTH:4", days, new GymDays(
                Map.of(DayOfWeek.MONDAY, full, DayOfWeek.WEDNESDAY, push, DayOfWeek.FRIDAY, full), null, null)));
        assertThat(made.error()).isNull();
        Map<UUID, Map<DayOfWeek, Long>> on = weekdaysOfTheCards(athlete, made.planId());
        assertThat(on.get(full).keySet()).contains(DayOfWeek.MONDAY, DayOfWeek.FRIDAY).doesNotContain(DayOfWeek.WEDNESDAY);
        assertThat(on.get(push).keySet()).contains(DayOfWeek.WEDNESDAY).doesNotContain(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    }

    @Test
    @DisplayName("la scheda che Myono scrive per il mercoledì finisce di mercoledì; una senza giorno va dove c'è posto")
    void myonosCardOfADay() {
        UUID athlete = ItUsers.insert(jdbc, "card-days-myono");
        var asked = plan(SportType.STRENGTH, "STRENGTH:3", Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
                new GymDays(null, Map.of(DayOfWeek.WEDNESDAY, "schiena e bicipiti"), null));
        var made = book.create(athlete, asked);
        assertThat(PlanBookService.daysOfMyonosCards(asked)).containsExactly(DayOfWeek.WEDNESDAY);
        UUID back = aGym(athlete, "Schiena e bicipiti");
        UUID legs = aGym(athlete, "Gambe");
        UUID push = aGym(athlete, "Spinta");
        book.attachMyonoCards(athlete, made.planId(), List.of(back, legs, push), PlanBookService.daysOfMyonosCards(asked));
        Map<UUID, Map<DayOfWeek, Long>> on = weekdaysOfTheCards(athlete, made.planId());
        assertThat(on.get(back)).containsOnlyKeys(DayOfWeek.WEDNESDAY);
        assertThat(on.get(legs)).doesNotContainKey(DayOfWeek.WEDNESDAY);
        assertThat(planCards.ofPlan(athlete, made.planId())).extracting(row -> row.getWeekday())
                .containsExactly(DayOfWeek.WEDNESDAY, null, null);
    }

    @Test
    @DisplayName("il giorno sta fra lunedì e domenica, e la stessa scheda non ha due volte lo stesso giorno")
    void theColumn() {
        UUID athlete = ItUsers.insert(jdbc, "card-days-column");
        UUID legs = aGym(athlete, "Gambe");
        var made = book.create(athlete, plan(SportType.STRENGTH, "STRENGTH:3", Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
                new GymDays(Map.of(DayOfWeek.MONDAY, legs), null, null)));
        String another = "INSERT INTO macro_cycle_cards (id, user_id, cycle_id, plan_id, position, myono_wrote, weekday) VALUES (?, ?, ?, ?, 5, false, ?)";
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(another, UUID.randomUUID(), athlete, made.planId(), legs, 8))
                .hasMessageContaining("chk_macro_cycle_cards_weekday");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(another, UUID.randomUUID(), athlete, made.planId(), legs, 1))
                .hasMessageContaining("uq_macro_cycle_cards_plan_day");
        assertThat(jdbc.update(another, UUID.randomUUID(), athlete, made.planId(), legs, 3)).isOne();
    }
}
