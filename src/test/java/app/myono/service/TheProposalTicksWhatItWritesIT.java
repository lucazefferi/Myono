package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.ItUsers;
import app.myono.RequiresDocker;
import app.myono.dto.AthleteDiscipline;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanChange;
import app.myono.dto.PlanNoteSaid;
import app.myono.dto.PlanWishes;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import java.time.DayOfWeek;
import java.time.LocalDate;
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

/**
 * The words of «Cambia qualcosa» through the real generator (28/12): the week it writes for them, and the ticks over that week.
 * The unit tests give the ticks a week made by hand; here nobody makes it.
 */
@SpringBootTest
@RequiresDocker
class TheProposalTicksWhatItWritesIT extends DatabaseIntegrationTestBase {

    private static final List<AthleteDiscipline> RUNS_AND_LIFTS = List.of(new AthleteDiscipline(SportType.RUNNING, null, null),
            new AthleteDiscipline(SportType.STRENGTH, null, null));

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlanProposals proposals;

    /** The sessions of the week shown, by sport, and the rules it does not keep. */
    private record Shown(Map<SportType, Long> sessions, List<String> out, PlanChange written) {
    }

    private Shown shown(UUID athlete, PlanAnswers answers) {
        PlanFromAnswers.Trained trained = PlanFromAnswers.trainedFor(answers, RUNS_AND_LIFTS, null);
        PlanBookService.Request request = PlanFromAnswers.requestOf(answers, RUNS_AND_LIFTS, null, null, null, LocalDate.now(),
                PlanBookService.Choice.ASK);
        PlanProposals.Proposal proposal = proposals.propose(athlete, request, null, Locale.ITALIAN);
        assertThat(proposal.created()).isTrue();
        PlanNoteReader.Read taken = PlanFromAnswers.takenBy(answers, trained, null);
        PlanChange written = PlanFromAnswers.asWritten(taken.change(), proposal.week());
        return new Shown(proposal.week().sessions().stream().collect(java.util.stream.Collectors.groupingBy(
                one -> one.sport() == null ? SportType.OTHER : one.sport(), java.util.stream.Collectors.counting())),
                PlanNoteSaid.of(taken.wishes(), written, proposal.week(), proposal.hardRuns(), Locale.ITALIAN).stream()
                        .filter(one -> !one.held()).map(one -> one.key().replace("trainingPlan.note.rule.", "")).toList(), written);
    }

    private static PlanAnswers on(UUID athlete, List<SportType> sports, String written, DayOfWeek... days) {
        return PlanAnswers.none(athlete).because(PlanReason.FIT).on(List.of(days), sports, written, null);
    }

    private static PlanChange times(SportType sport, int times) {
        return new PlanChange(null, null, Map.of(sport, times), null, null, null, false, null);
    }

    @Test
    @DisplayName("«una volta» è una volta, per una corsa sola e per uno sport scritto a mano")
    void onceIsOnce() {
        UUID athlete = ItUsers.insert(jdbc, "ticks-once");
        Shown runs = shown(athlete, on(athlete, List.of(SportType.RUNNING), null, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
                .then("corri una volta", PlanWishes.NONE, times(SportType.RUNNING, 1)));
        assertThat(runs.sessions()).isEqualTo(Map.of(SportType.RUNNING, 1L));
        assertThat(runs.written().times()).isEqualTo(Map.of(SportType.RUNNING, 1));
        Shown padel = shown(athlete, on(athlete, List.of(SportType.OTHER), "Padel", DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
                .then("padel una volta", PlanWishes.NONE, times(SportType.OTHER, 1)));
        assertThat(padel.sessions()).containsEntry(SportType.OTHER, 1L).containsEntry(SportType.STRENGTH, 1L);
        assertThat(padel.written().times()).isEqualTo(Map.of(SportType.OTHER, 1));
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }

    @Test
    @DisplayName("lo sport chiesto in un giorno c'è quel giorno; mai, leggero e a giorni alterni si tengono, e quello che non ci sta lo dice")
    void theDaysAreKept() {
        UUID athlete = ItUsers.insert(jdbc, "ticks-days");
        PlanWishes sunday = new PlanWishes(Set.of(), Map.of(DayOfWeek.SUNDAY, SportType.RUNNING), Set.of());
        Shown one = shown(athlete, on(athlete, List.of(), null, DayOfWeek.SUNDAY).then("domenica corsa", sunday, PlanChange.NONE));
        assertThat(one.sessions()).isEqualTo(Map.of(SportType.RUNNING, 1L));
        assertThat(one.out()).isEmpty();
        PlanWishes rules = new PlanWishes(Set.of(), Map.of(DayOfWeek.FRIDAY, SportType.WALKING), Set.of(), false, false,
                Map.of(DayOfWeek.TUESDAY, Set.of(SportType.STRENGTH)), List.of());
        Shown walk = shown(athlete, on(athlete, List.of(SportType.RUNNING, SportType.STRENGTH, SportType.WALKING), null, DayOfWeek.TUESDAY,
                DayOfWeek.FRIDAY).then("venerdì camminata, martedì mai palestra", rules, PlanChange.NONE));
        assertThat(walk.sessions()).isEqualTo(Map.of(SportType.RUNNING, 1L, SportType.WALKING, 1L));
        assertThat(walk.out()).isEmpty();
        PlanWishes two = new PlanWishes(Set.of(), Map.of(), Set.of(), true, false);
        Shown inARow = shown(athlete, on(athlete, List.of(SportType.RUNNING), null, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
                .then("mai due corse di fila", two, times(SportType.RUNNING, 3)));
        assertThat(inARow.out()).as("tre corse in tre giorni di fila: la regola non può valere, e la pagina lo dice").containsExactly("apart");
        jdbc.update("DELETE FROM users WHERE id = ?", athlete);
    }
}
