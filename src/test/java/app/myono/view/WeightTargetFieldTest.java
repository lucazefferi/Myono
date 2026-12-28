package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * One form, one field per property — and the weight target is the case that proved why.
 *
 * <p>It used to be drawn inside the goal row, and two goals ask for it: losing weight and gaining
 * it. So the page carried two inputs named {@code targetWeightKg}, in the same form, with the same
 * id. A browser posts both; Spring binds a single-valued property from the first one. Type the
 * number into the field under "prendere peso" — the second — and the first, empty one wins: the goal
 * is stored and the number is silently dropped.
 *
 * <p>Reported exactly as it looks from outside: <em>"non salva i valori inseriti"</em>. Nothing
 * errored, nothing was logged, and the tick came back correctly on reload, which is what makes this
 * kind of defect survive: everything the athlete can see says it worked.
 *
 * <p>So the rule this pins is narrow and mechanical: on the goals page, that field exists once. It
 * does not care where — only that a second one cannot come back. <b>Counted on the rendered page</b>
 * since 26/09 (taglio 6): the field is a text field with the comma now, written with its name by hand
 * rather than {@code th:field} (which prints «60.00»), so the source spelling the test used to count is
 * gone - the page the browser receives is what has to carry it once.
 */
class WeightTargetFieldTest {

    private static final Path ROW = Path.of("src/main/resources/templates/fragments/goal-row.html");

    @Test
    @DisplayName("the goals page binds the weight target exactly once")
    void oneFieldOnly() throws IOException {
        String page = BodyPages.render("user/goals", new BodyPages.Goals().get().model());

        assertThat(occurrences(page, "name=\"targetWeightKg\""))
                .as("two inputs with one name in one form: the browser posts both and the empty one"
                        + " can win")
                .isEqualTo(1);
        assertThat(occurrences(page, "id=\"targetWeightKg\""))
                .as("and one id, because two elements sharing an id is what makes the label"
                        + " ambiguous as well")
                .isEqualTo(1);
        // Without its comments: the one in the row explains, by name, why the field is not there. The file holds the field
        // too, in a fragment of its own under the row (28/12).
        String file = Files.readString(ROW, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        String row = file.substring(file.indexOf("th:fragment=\"row(row, index)\""), file.indexOf("th:fragment=\"target(weightKg)\""));
        assertThat(row)
                .as("the field cannot live in the row: the row is drawn once per goal")
                .doesNotContain("targetWeightKg");
    }

    private static int occurrences(String text, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        int found = 0;
        while (matcher.find()) {
            found++;
        }
        return found;
    }
}
