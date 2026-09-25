package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ButtonDominoStyleTest {

    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String css() throws IOException {
        return Files.readString(CSS, StandardCharsets.UTF_8);
    }

    private static String rule(String sheet, String selector) {
        int start = sheet.indexOf(selector);
        assertThat(start).as("selector " + selector).isGreaterThanOrEqualTo(0);
        return sheet.substring(start, sheet.indexOf('}', start));
    }

    /**
     * Ogni bottone è una tessera con il fianco da quattro pixel, come «Vedi dettagli attività».
     *
     * <p>Il 18/09 i bottoni avevano perso il gradino (<i>«una pila di tessere una dietro l'altra»</i>)
     * e questa prova chiedeva che non tornasse. Il 25/09 Luca l'ha rovesciata: la tessera da 4px nata
     * per «Vedi dettagli attività» va estesa a <b>tutti i bottoni</b>, anche i pieni nell'accento.
     * Il fianco è {@code --lift-edge}, che si calcola dal {@code --solid} di ogni bottone: scuro
     * sotto un bottone metallico, accento scurito sotto uno pieno. Alla pressione non si muove.
     */
    @Test
    @DisplayName("every shared button carries the four-pixel lift edge, pressed or not")
    void sharedButtonsAreTiles() throws IOException {
        String sheet = css();

        assertThat(rule(sheet, "button[class],"))
                .contains("var(--edge-lit)")
                .contains("var(--lift-edge)")
                .doesNotContain("var(--lift-edge-sm)");
        assertThat(rule(sheet, "button[class]:active,"))
                .contains("var(--lift-edge)");
    }

    @Test
    @DisplayName("buttons do not shrink when pressed")
    void activeButtonsStayStill() throws IOException {
        assertThat(css()).contains(".btn:active { transform: none; }");
    }

    @Test
    @DisplayName("compact button-like controls also have no stepped edge")
    void compactControlsAreFlat() throws IOException {
        String sheet = css();

        assertThat(rule(sheet, ".plan-exercise-remove {")).doesNotContain("var(--lift-edge");
        assertThat(rule(sheet, ".programme-chip {")).doesNotContain("var(--lift-edge");
        assertThat(rule(sheet, ".programme-step {")).doesNotContain("var(--lift-edge");
    }
}
