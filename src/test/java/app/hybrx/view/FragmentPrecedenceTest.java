package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * One Thymeleaf ordering rule, and every template held to it.
 *
 * <p>{@code th:insert} and {@code th:replace} run at precedence 100 — before iteration ({@code
 * th:each}, 200) and before every conditional ({@code th:if}, {@code th:unless}, {@code th:switch},
 * {@code th:case}, 300). Put on the same tag, the fragment is pulled in first and the attribute
 * beside it is never evaluated at all.
 *
 * <p>What makes it worth a guard of its own is that it never looks like what it is. This project has
 * paid for it three times:
 *
 * <ul>
 *   <li>the gym card on the home page appeared for everybody, and read as a wrong condition;
 *   <li>the week strip drew every discipline's icon plus the default branch's name, one letter to a
 *       line — <i>"C / o / r / s / a"</i> — and read as broken CSS;
 *   <li>the newest open workout appeared twice in the home reminder, once above and once inside the
 *       "+2", and read as duplicated data. Reported as <i>"il più recente non deve comparire due
 *       volte"</i>.
 * </ul>
 *
 * <p>Three different-looking bugs, one cause. The fix is always the same shape — wrap the inclusion,
 * or move the decision out of the template — so the rule is worth stating once, here, over
 * everything, rather than being rediscovered from the symptom each time.
 */
class FragmentPrecedenceTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** A single opening tag, so its attributes can be inspected together. */
    private static final Pattern TAG = Pattern.compile("<[a-zA-Z][^>]*>", Pattern.DOTALL);

    /** Everything that runs after a fragment inclusion, and would therefore never run at all. */
    private static final List<String> TOO_LATE =
            List.of("th:if", "th:unless", "th:each", "th:switch", "th:case");

    @Test
    @DisplayName("no tag anywhere carries a fragment inclusion beside something that runs after it")
    void nothingIsDecidedAfterItHasAlreadyBeenIncluded() throws IOException {
        List<String> offenders = new ArrayList<>();

        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".html")).toList()) {
                String html = Files.readString(file);
                Matcher tag = TAG.matcher(html);
                while (tag.find()) {
                    String opening = tag.group();
                    boolean includes =
                            opening.contains("th:replace") || opening.contains("th:insert");
                    if (includes && TOO_LATE.stream().anyMatch(opening::contains)) {
                        offenders.add(file + "\n    " + String.join(" ", opening.split("\\s+")));
                    }
                }
            }
        }

        assertThat(offenders)
                .as("th:replace/th:insert run first, so the attribute beside them is dead. "
                        + "Wrap the inclusion in a th:block carrying the condition, or decide it "
                        + "before the template sees it:%n%s", String.join("\n", offenders))
                .isEmpty();
    }

    /**
     * The shape that replaced the dead condition in the open-workouts reminder.
     *
     * <p>The list is cut before the loop rather than filtered inside it. Filtering inside is what put
     * the newest workout on the page twice, and it is the version somebody would naturally write
     * again — so the working shape is worth pinning, not only the broken one worth forbidding.
     */
    @Test
    @DisplayName("the open-workouts list drops the first one before iterating, not during")
    void theReminderCutsTheListInsteadOfFilteringIt() throws IOException {
        String fragment = Files.readString(TEMPLATES.resolve("fragments/running-workout.html"));

        assertThat(fragment)
                .contains("${runningWorkouts.subList(1, runningWorkouts.size())}")
                .as("and the newest is the one shown above the fold, once")
                .contains("~{fragments/running-workout :: one(${runningWorkouts[0]})}");
    }
}
