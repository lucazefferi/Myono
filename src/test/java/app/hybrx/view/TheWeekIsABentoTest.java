package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La sezione della settimana e' una pila di tessere, come nel mock del bento (Luca, 29/09: <i>«modifica la sezione della
 * settimana cosi', il piu' simile possibile, tranne le icone: voglio le nostre originali»</i>): la testata con il nome, «Il
 * mese» e le frecce; la riga del blocco con la sua barra; i sette giorni; la gara con la penna e la X in due pastiglie; i due
 * comandi in fondo. {@code section.next-workout} non e' piu' una carta.
 */
class TheWeekIsABentoTest {

    private static String css() throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    @DisplayName("la sezione non e' una carta; la testata sta dentro ogni pannello; i due comandi hanno la loro etichetta")
    void theMarkupIsAStackOfTiles() throws Exception {
        String main = new HomePages().render(Map.of());
        String next = TemplatePages.element(main, "<section class=\"next-workout\"");
        assertThat(next).as("la sezione non e' una carta").isNotEmpty();
        assertThat(main).doesNotContain("class=\"card next-workout\"");
        assertThat(next).contains("class=\"week-head\"").contains("class=\"week-head-title\"")
                .contains("week-head-month").contains("week-panel-when");
        assertThat(next).as("un'etichetta piccola e una frase, sui due comandi")
                .contains("manual-entry-kicker").contains("manual-entry-what").contains("manual-entry-flag");
    }

    @Test
    @DisplayName("le tessere della settimana hanno il materiale del bento: fianco da due, filo di luce, ombra corta")
    void theTilesShareTheMaterial() throws IOException {
        String css = css();
        int at = css.indexOf(".next-workout .week-head,");
        assertThat(at).as("la testata e' nel gruppo del materiale").isPositive();
        String rule = css.substring(at, css.indexOf("}", at));
        assertThat(rule).contains(".next-workout .week-cycle").contains(".next-workout .week-panel > .week-strip")
                .contains(".next-workout .record-tile.event-row > .record-open").contains(".next-commands .manual-entry-open")
                .contains("box-shadow: var(--edge-lit), var(--lift-edge), var(--shadow-tile)");
    }

    @Test
    @DisplayName("sotto la gara: «+ un'altra» dentro alla carta, le tessere basse col titolo a destra del segno")
    void theCommandsAreLow() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".next-workout .week-dates-more { position: relative; margin: -50px 0 6px; }")
                .contains(".next-workout .week-dates-many .record-tile.event-row > .record-open { min-height: 100px; }")
                .containsPattern("\\.next-commands \\.manual-entry-open \\{\\s*display: grid;\\s*grid-template-columns: 44px minmax\\(0, 1fr\\);");
        assertThat(Files.readString(Path.of("src/main/resources/templates/fragments/week-strip.html"), StandardCharsets.UTF_8))
                .as("la classe la scrive il server").contains("'week-dates-many'");
        assertThat(Files.readString(Path.of("src/main/resources/messages_it.properties"), StandardCharsets.UTF_8))
                .contains("manual.open=Aggiungi attività");
    }
}
