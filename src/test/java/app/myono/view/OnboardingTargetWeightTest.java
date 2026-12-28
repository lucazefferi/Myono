package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The target weight typed during setup is the one the weight page reads, or the athlete is told why
 * not.
 *
 * <p>There is one place a target weight lives — {@code users.target_weight_kg} — and both screens
 * reach it through the same service, so "the number I typed in the setup should reach the weight
 * page" is already true whenever it is stored at all. The hole was the "at all": the input is drawn
 * for the whole weight area, {@code updateGoals} keeps the number only when a goal that uses it is
 * ticked, and between those two facts an athlete could type 70, press Continue, and find "no target
 * weight" on the weight page with nothing having said a word.
 *
 * <p>Clearing the number is right and stays — a target nothing points at would keep entering the
 * coach's context long after the athlete stopped aiming at it. Being silent about it was the defect.
 *
 * <p>The refusal fires only when none of the three directions is ticked. Maintenance still clears
 * the number, because there the athlete has said the weight they are aiming at is today's, and
 * moving from "lose weight, 70" to "maintain" has to stay one tick rather than a tick plus a manual
 * deletion.
 */
class OnboardingTargetWeightTest {

    private static final Path SERVICE = Path.of("src/main/java/app/myono/service/UserService.java");
    private static final Path STEP =
            Path.of("src/main/resources/templates/onboarding/goals.html");
    private static final Path WEIGHT_PAGE =
            Path.of("src/main/resources/templates/weight/index.html");
    private static final Path WEIGHT_CONTROLLER =
            Path.of("src/main/java/app/myono/controller/WeightController.java");

    @Test
    @DisplayName("the setup writes the target the weight page reads")
    void oneNumberOnePlace() throws IOException {
        assertThat(read(STEP))
                .as("the setup screen draws the same field the goals page does (one fragment since 28/12)")
                .contains("fragments/goal-row :: target(")
                .as("and posts it to the handler that saves goals")
                .contains("@{/welcome/goals}");
        assertThat(read(Path.of("src/main/resources/templates/fragments/goal-row.html"))).contains("name=\"targetWeightKg\"");
        assertThat(read(Path.of("src/main/resources/templates/user/goals.html"))).contains("fragments/goal-row :: target(");
        assertThat(read(WEIGHT_CONTROLLER))
                .as("the weight page reads it back off the account, not from a copy of its own")
                .contains("users.getGoalsForm(userId).getTargetWeightKg()");
        assertThat(read(WEIGHT_PAGE))
                .as("and shows it, or says there is none (the row of the settings since taglio 6: rendered in"
                        + " TheWeightPageReadsLikeTheMockTest)")
                .contains("${targetWeightKg != null}")
                .contains("#{weight.target.missing}");
    }

    @Test
    @DisplayName("a target typed with no direction is refused, not swallowed")
    void nothingDisappearsWithoutAWord() throws IOException {
        String service = read(SERVICE);

        assertThat(service)
                .as("typed, but with nothing said about what to do with it")
                .contains("if (form.getTargetWeightKg() != null && !saysWhatToDoWithIt) {")
                .contains("return \"goals.error.targetWithoutDirection\";")
                .as("all three directions count, so switching to maintenance stays one tick")
                .contains("wanted.stream().anyMatch(AthleteGoal.weightDirections()::contains)")
                .as("and recomposition, which carries the number too since 28/11")
                .contains("|| wanted.contains(AthleteGoal.BODY_RECOMPOSITION);");

        // Dentro alla regola condivisa, non dentro alla scrittura: la stessa la usa il coach per
        // mostrare una modifica prima di applicarla, e una regola scritta due volte e' due regole
        // libere di divergere. (Non si confronta la posizione nel file con quella della scrittura:
        // goalsRefusal e' un metodo privato dichiarato piu' sotto, e l'ordine nel sorgente non e'
        // l'ordine di esecuzione.)
        assertThat(service.indexOf("goals.error.targetWithoutDirection"))
                .as("the refusal belongs to goalsRefusal, which both the write and the coach's"
                        + " preview go through")
                .isGreaterThan(service.indexOf("private String goalsRefusal("));

        String update = service.substring(service.indexOf("public String updateGoals("));
        update = update.substring(0, update.indexOf("\n    }"));
        assertThat(update.indexOf("String refusal = goalsRefusal(account, form);"))
                .as("nothing is written until the rules have all run: a half-saved form is a page"
                        + " that disagrees with what was submitted")
                .isLessThan(update.indexOf("account.setTargetWeightKg(target);"));
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
