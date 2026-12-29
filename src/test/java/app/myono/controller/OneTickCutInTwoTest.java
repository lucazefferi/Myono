package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;
import app.myono.view.TemplatePages;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * One arm or one leg at a time, on the card as the server renders it. Davide, 28/12, with three captures of the workout:
 * <i>«Braccio singolo sparisce il rest, braccio singolo metti una sola spunta divisa in due da linea a 45 gradi con minimo
 * spazio tra le due metà e ogni tocco ne riempe mezza»</i>. Two round ticks, left and right, had taken the place of the rest.
 */
class OneTickCutInTwoTest {

    private static WorkoutSetLogView set(boolean first, boolean second) {
        return new WorkoutSetLogView(UUID.randomUUID(), "15", new BigDecimal("10"), (short) 90, "15",
                new BigDecimal("10"), (short) 90, first && second, false, null, first, second);
    }

    /** A done set, one with half its tick, one to do. */
    private static WorkoutExerciseLogView exercise(String name, boolean oneSide) {
        WorkoutExerciseLogView open = TrackerPages.esercizio(name, 0);
        return new WorkoutExerciseLogView(open.id(), name, null, false, null, false,
                List.of(set(true, true), set(oneSide, false), set(false, false)), false, null, false, false, null, null, null,
                false, oneSide, false);
    }

    private static String form(WorkoutExerciseLogView exercise) {
        WorkoutSessionView base = TrackerPages.inCorso();
        WorkoutSessionView workout = new WorkoutSessionView(base.id(), base.planName(), base.startedAt(), null, null, null,
                List.of(exercise), null);
        return TemplatePages.element(new TrackerPages().with(workout).open(workout.id()).page(),
                "id=\"exercise-form-" + exercise.id() + "\"");
    }

    private static List<String> all(String html, String regex) {
        return Pattern.compile(regex, Pattern.DOTALL).matcher(html).results().map(MatchResult::group).toList();
    }

    @Test
    @DisplayName("con «Braccio singolo» il recupero resta, e ogni serie ha una spunta sola in due metà")
    void theRestStaysAndTheTickIsOne() {
        String form = form(exercise("Curl con manubri", true));

        assertThat(all(form, "<span class=\"session-grid-h\"[^>]*>[^<]*"))
                .extracting(h -> h.replaceAll("<[^>]*>", "")).containsExactly("", "Rip", "Kg", "Rec", "");
        assertThat(all(form, "<input class=\"session-box\"[^>]*name=\"rest-[^>]*>")).as("il recupero di ogni serie")
                .hasSize(3).allSatisfy(rest -> assertThat(rest).contains("value=\"90\""));

        List<String> ticks = all(form, "<button class=\"plan-tick[ \"].*?</button>");
        assertThat(ticks).as("una per serie").hasSize(3).allSatisfy(tick -> assertThat(tick).contains("name=\"toggle\"")
                .contains("is-halves").doesNotContain("&#10003;").doesNotContain("✓"));
        assertThat(ticks).extracting(tick -> all(tick, "<g class=\"plan-tick-half").size()).containsExactly(2, 2, 2);
        assertThat(ticks).as("piena, a metà, vuota").extracting(tick -> all(tick, "is-full").size()).containsExactly(2, 1, 0);
        assertThat(ticks).extracting(tick -> all(tick, "aria-pressed=\"[^\"]*").get(0).substring(14))
                .containsExactly("true", "mixed", "false");
        assertThat(ticks.get(0)).contains("is-done");
        assertThat(ticks.get(1)).as("una metà non fa la serie").contains("is-now").doesNotContain("is-done");
    }

    /** 29/12: «per gamba» is said by what there is to do, and the box is beside it, over the sets; it was a row of its own. */
    @Test
    @DisplayName("la casella sta nella riga delle serie da fare, che dice «per braccio» o «per gamba»")
    void theBoxSitsBesideWhatThereIsToDo() {
        for (String[] one : new String[][] {{"Curl con manubri", "Braccio singolo", "per braccio"},
                {"Affondi bulgari", "Gamba singola", "per gamba"}}) {
            String row = TemplatePages.element(form(exercise(one[0], true)), "class=\"session-ex-chips\"");
            assertThat(row).contains("name=\"singleLimbAsked\"").contains(">" + one[1] + "</span>").contains(">" + one[2] + "</small>");
            assertThat(TemplatePages.element(form(exercise(one[0], false)), "class=\"session-ex-chips\""))
                    .contains(">" + one[1] + "</span>").doesNotContain(one[2]);
        }
    }

    @Test
    @DisplayName("senza la casella la spunta è intera, come prima")
    void aSetOnBothSidesKeepsItsTick() {
        List<String> ticks = all(form(exercise("Curl con manubri", false)), "<button class=\"plan-tick[ \"].*?</button>");
        assertThat(ticks).hasSize(3).allSatisfy(tick -> assertThat(tick).doesNotContain("is-halves").doesNotContain("<svg"));
        assertThat(ticks).extracting(tick -> all(tick, "aria-pressed=\"[^\"]*").get(0).substring(14))
                .containsExactly("true", "false", "false");
    }
}
