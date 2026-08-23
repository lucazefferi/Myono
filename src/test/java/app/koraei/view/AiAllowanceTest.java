package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The two daily allowances, shown as two numbers on the home page.
 *
 * <p>"Metti un contatore delle interazioni rimanenti giornaliero, sia commenti automatici che
 * domande, in generale i due contatori per i due tetti." Asked for the day after a red banner said
 * "hai esaurito le interazioni AI di oggi" while the chat carried on answering — which it was right
 * to do, because the ceiling that had been reached was the other one.
 *
 * <p>Two numbers is the requirement, not a detail of the layout: one number would have to pick
 * which of the two ceilings it meant, and would be wrong about the other half the time. That is the
 * confusion this replaces, so it is what the test holds.
 */
class AiAllowanceTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/ai-allowance.html");
    private static final Path HERO =
            Path.of("src/main/resources/templates/fragments/readiness-hero.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/koraei/controller/DashboardController.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("both ceilings are on the page, each with its own figure")
    void theHomeShowsBothCounters() throws IOException {
        String fragment = read(FRAGMENT);

        assertThat(fragment)
                .as("the athlete's own allowance")
                .contains("th:text=\"${aiAllowance.left()}\"")
                .as("and the one the coach spends on comments nobody asked for")
                .contains("th:text=\"${aiAllowance.adviceLeft()}\"");
        assertThat(fragment.split("data-countup", -1).length - 1)
                .as("both climb from zero like every other figure on this page")
                .isEqualTo(2);

        // Un conto che non scende non e' un conto: all'account senza tetto non si mostra niente.
        assertThat(fragment).contains("!aiAllowance.unlimited()");
        // E niente esplode sulle schermate che non lo mettono nel modello.
        assertThat(fragment).contains("aiAllowance != null");

        assertThat(read(HERO))
                .as("under the ring and under the line to ask from, which is where the day is spent "
                        + "and where the refusal that started all this used to appear")
                .contains("~{fragments/ai-allowance :: counters}");
        assertThat(read(CONTROLLER)).contains("budget.allowance(user.id())");
    }

    @Test
    @DisplayName("the page says why there are two numbers, in both languages")
    void theExplanationIsThere() throws IOException {
        String fragment = read(FRAGMENT);
        assertThat(fragment).contains("#{ai.left.explain}").contains("#{ai.left.body}");

        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            String testo = read(Path.of("src/main/resources/" + bundle));
            assertThat(testo)
                    .as(bundle + " carries every key the fragment asks for")
                    .contains("ai.left.heading=")
                    .contains("ai.left.questions=")
                    .contains("ai.left.advice=")
                    .contains("ai.left.explain=")
                    .contains("ai.left.body=");
        }
    }
}
