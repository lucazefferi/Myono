package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteEventView;
import app.myono.dto.NextWorkout;
import app.myono.dto.WeekAtAGlance;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.SportType;

/**
 * «Non hai ancora programmato niente per questa settimana» is said only of a week with nothing on it.
 *
 * <p>Until 24/12 it looked at the weekly targets alone, and an athlete who writes the sessions by hand and declares no target
 * read it under seven columns full of sessions (Luca, 23/12). The real strip is rendered, with this week and the one beside it.
 */
class TheWeekIsCalledEmptyOnlyWhenItIsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);
    private static final String EMPTY = "Non hai ancora programmato niente per questa settimana.";

    /** Seven columns from a Monday, with a gym session on the given weekday (0 is Monday, -1 none). */
    private static WeekAtAGlance week(LocalDate monday, int session, WeekAtAGlance.State state) {
        List<WeekAtAGlance.Day> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            days.add(i == session
                    ? new WeekAtAGlance.Day(monday.plusDays(i), List.of(new WeekAtAGlance.Sport("strength",
                            state == WeekAtAGlance.State.MISSED, state == WeekAtAGlance.State.DONE)), state)
                    : new WeekAtAGlance.Day(monday.plusDays(i), List.of(), WeekAtAGlance.State.REST));
        }
        return new WeekAtAGlance(days);
    }

    private static WeekAtAGlance blank(LocalDate monday) {
        return week(monday, -1, WeekAtAGlance.State.REST);
    }

    private static String strip(boolean hasTargets, WeekAtAGlance... shown) {
        Map<String, Object> model = new HashMap<>();
        model.put("today", TODAY);
        model.put("weekOffset", 0);
        model.put("weekWindow", List.of(shown));
        model.put("nextWorkout", new NextWorkout(List.of(), hasTargets, null, false));
        return TemplatePages.view("fragments/week-strip :: strip", model);
    }

    @Test
    @DisplayName("senza obiettivi e con una seduta messa a mano, la settimana non si dice vuota")
    void aSessionOfTheirOwnIsSomethingPlanned() {
        for (WeekAtAGlance.State state : List.of(WeekAtAGlance.State.AHEAD, WeekAtAGlance.State.DONE,
                WeekAtAGlance.State.MISSED)) {
            assertThat(strip(false, week(MONDAY, 3, state))).as("una seduta %s", state).doesNotContain(EMPTY);
        }
    }

    @Test
    @DisplayName("senza obiettivi e senza niente sui sette giorni, si dice")
    void anEmptyWeekIsSaid() {
        assertThat(strip(false, blank(MONDAY))).contains(EMPTY);
        assertThat(strip(true, blank(MONDAY))).as("con degli obiettivi la settimana ha già il suo conto").doesNotContain(EMPTY);
    }

    @Test
    @DisplayName("una gara segnata è qualcosa in programma, anche senza sedute")
    void aMarkedRaceIsSomethingPlanned() {
        AthleteEvent race = new AthleteEvent(UUID.randomUUID(), MONDAY.plusDays(6), EventKind.RACE, "10 km", null,
                SportType.RUNNING);
        assertThat(strip(false, blank(MONDAY).withEvents(List.of(AthleteEventView.of(race, TODAY)), java.util.Set.of())))
                .doesNotContain(EMPTY);
    }

    @Test
    @DisplayName("conta questa settimana: la prossima, piena o vuota, non cambia la frase, e senza questa non si dice")
    void onlyThisWeekCounts() {
        WeekAtAGlance next = week(MONDAY.plusWeeks(1), 2, WeekAtAGlance.State.AHEAD);
        assertThat(strip(false, blank(MONDAY), next)).contains(EMPTY);
        assertThat(strip(false, week(MONDAY, 3, WeekAtAGlance.State.AHEAD), blank(MONDAY.plusWeeks(1)))).doesNotContain(EMPTY);
        assertThat(strip(false, blank(MONDAY.plusWeeks(2)))).as("la pagina mostra altre settimane").doesNotContain(EMPTY);
    }
}
