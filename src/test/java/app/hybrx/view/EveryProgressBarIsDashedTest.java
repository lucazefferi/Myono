package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Tutte le barre di avanzamento sono a trattini</b> (04/10, Luca: «le barre di avanzamento devono essere tutte a
 * trattini»). Il componente è quello nato per l'onboarding, {@code .dash-progress}: prima la creazione della scheda
 * aveva i pallini con il nome di ogni tappa, il check-up trattini più sottili e senza quello in corso, la seduta un
 * {@code <progress>} continuo, e i fogli a passi solo «Passo 1 di 2».
 */
class EveryProgressBarIsDashedTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** Le barre dell'app, nel template che le disegna. */
    private static final List<String> BARS = List.of(
            "fragments/onboarding-shell.html",
            "fragments/daily-check-in.html",
            "plan/new.html",
            "fragments/workout-tracker.html",
            "training/planned.html",
            "fragments/athlete-events.html",
            "training/plan-schedules.html");

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        } catch (IOException unreadable) {
            throw new IllegalStateException(path.toString(), unreadable);
        }
    }

    @Test
    @DisplayName("ogni barra di avanzamento usa il componente a trattini")
    void everyBarIsTheDashedComponent() {
        for (String template : BARS) {
            assertThat(read(TEMPLATES.resolve(template))).as(template)
                    .containsPattern("class=\"[^\"]*\\bdash-progress\\b");
        }
    }

    @Test
    @DisplayName("nessuna barra continua: niente <progress>, niente pallini di avanzamento")
    void noOtherBarIsLeft() throws IOException {
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            files.filter(path -> path.toString().endsWith(".html")).forEach(path ->
                    assertThat(read(path)).as(path.toString())
                            .doesNotContain("<progress")
                            .doesNotContain("plan-add-progress"));
        }
        String css = read(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).doesNotContain("-progress-value").doesNotContain("-progress-bar {")
                .doesNotContain("plan-add-progress");
    }
}
