package app.koraei.view;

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
 * does not care where — only that a second one cannot come back.
 */
class WeightTargetFieldTest {

    private static final Path PAGE = Path.of("src/main/resources/templates/user/goals.html");
    private static final Path ROW = Path.of("src/main/resources/templates/fragments/goal-row.html");

    @Test
    @DisplayName("the goals page binds the weight target exactly once")
    void oneFieldOnly() throws IOException {
        // The row fragment is rendered once per goal, so a field in there is a field several times
        // over. The two files are counted together because together they are one rendered page.
        String rendered = read(PAGE) + read(ROW);

        assertThat(occurrences(rendered, "\\*\\{targetWeightKg}"))
                .as("two inputs with one name in one form: the browser posts both and the empty one"
                        + " can win")
                .isEqualTo(1);
        assertThat(occurrences(rendered, "id=\"targetWeightKg\""))
                .as("and one id, because two elements sharing an id is what makes the label"
                        + " ambiguous as well")
                .isEqualTo(1);
        assertThat(read(ROW))
                .as("the field cannot live in the row: the row is drawn once per goal")
                .doesNotContain("th:field=\"*{targetWeightKg}\"");
    }

    private static int occurrences(String text, String regex) {
        Matcher matcher = Pattern.compile(regex).matcher(text);
        int found = 0;
        while (matcher.find()) {
            found++;
        }
        return found;
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
