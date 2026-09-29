package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
 * Ogni campo in cui si scrive una durata porta la sua unità dentro, in grigio, e non accanto.
 *
 * <p>Chiesto il 25/09, sulla pagina dell'attività con le lettere h, m, s barrate: <i>«togli le
 * lettere esterne e mettile dentro i campi, in grigio in modo che sia immediatamente chiaro quel
 * campo a cosa si riferisce, e quando utente scrive il numero si visualizza il numero che sta
 * scrivendo. Puliamo interfaccia. Applica la stessa logica e grafica a tutti gli altri campi in cui
 * si inseriscono intervalli di tempo»</i>; e poi, davanti all'unità messa accanto al numero: <i>«h,
 * min, sec non a destra ma dentro! E quando clicco e scrivo, la cifra che sto immettendo sostituisce
 * h, min, sec nel rispettivo campo»</i>. Cioè il segnaposto.
 *
 * <p>Letto sul sorgente, perché la domanda è «da dove viene la casella»: tutte dal frammento
 * {@code fragments/time-box}, per classi e non per somiglianza. Una casella di durata scritta a mano
 * in una pagina è quella che la prossima modifica dimentica.
 */
class EveryDurationFieldCarriesItsUnitInsideTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** The names a duration box posts, in every form that has one. */
    private static final Pattern A_DURATION_INPUT = Pattern.compile(
            "<input[^>]*name=\"(hours|minutes|seconds|expectedHours|expectedMinutes|durationH|durationMin|durationSec)\"");

    @Test
    @DisplayName("no page writes a duration box by hand: every one comes from the fragment")
    void everyBoxComesFromTheFragment() throws IOException {
        List<String> byHand = new ArrayList<>();
        try (Stream<Path> files = Files.walk(TEMPLATES)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                if (file.endsWith("time-box.html")) {
                    continue;
                }
                String page = Files.readString(file, StandardCharsets.UTF_8);
                Matcher input = A_DURATION_INPUT.matcher(page);
                while (input.find()) {
                    byHand.add(TEMPLATES.relativize(file) + ": " + input.group(1));
                }
            }
        }
        assertThat(byHand).as("duration boxes written by hand instead of fragments/time-box").isEmpty();
    }

    @Test
    @DisplayName("and in the fragment the unit is the placeholder, which the typed figure replaces")
    void theUnitIsThePlaceholder() throws IOException {
        String box = Files.readString(TEMPLATES.resolve("fragments/time-box.html"), StandardCharsets.UTF_8);
        Matcher inputs = Pattern.compile("<input th:fragment=\"[^\"]*\"[^>]*>").matcher(box);
        int boxes = 0;
        while (inputs.find()) {
            boxes++;
            assertThat(inputs.group()).as("a duration box").contains("th:placeholder=\"${unit}\"");
        }
        // Tre dal 26/09: la numerica, quella di testo con il limite, e quella di testo con la forma
        // del server (il tempo effettivo, dove «5.0» in una numerica era una pagina 404). Tutte con
        // l'unita' dentro.
        assertThat(boxes).as("the three boxes of the fragment").isEqualTo(3);
        assertThat(box).as("no unit written beside the figure").doesNotContain("time-box-unit");
    }
}
