package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The delete button on a workout in the history, and the row it sits on.
 *
 * <p>Reported from a live screen, long ago: laid out as a column beside the card, on a phone the row
 * wrapped and the × came to rest on its own line, a lone circle under one workout and above the next,
 * belonging to neither. It was then absolutely positioned in the card's corner, then (22/09) the row
 * became the tile of every history, with the commands as siblings of the link in a flex row - nothing
 * positioned, so nothing can overlap. Since 26/09 (cut 5) the commands have a column of their own,
 * the same width on every row, and each takes a 44-point finger.
 */
class HistoryDeleteTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/workout-history.html");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * La riga dello storico è la tessera di ogni altro storico.
     *
     * <p>Era {@code .plan-card-row} con i comandi nell'angolo, in assoluto: l'ultima schermata del
     * gruppo con un disegno suo — <i>«le card non rispettano le regole»</i>. Adesso è
     * {@code .record-tile}, come i record, le gare e gli infortuni.
     */
    @Test
    @DisplayName("la riga dello storico e' la tessera degli altri storici")
    void theRowIsTheSharedTile() throws IOException {
        assertThat(read(FRAGMENT))
                .contains("<li class=\"record-tile history-tile\"")
                .as("il bersaglio e' la tessera intera, e porta alla pagina dell'allenamento")
                .contains("class=\"record-open\"")
                .as("e la penna non c'e' piu': portava dove porta il tocco sulla riga")
                .doesNotContain("icon('edit')");
        assertThat(read(STYLESHEET))
                .as("niente piu' angolo assoluto da riservare")
                .doesNotContain(".history-row {");
    }

    /**
     * Il titolo non finisce sotto ai comandi, e non perché qualcuno gli ha riservato del padding.
     *
     * <p>È la stessa garanzia di prima, ottenuta in un modo che non si può sbagliare: il nome, la
     * cifra e i comandi sono elementi in fila dentro a un contenitore flex, e il nome cede
     * ({@code flex: 1 1 0}) invece di passare sotto. Il caso che era costato un giro — la X larga
     * quanto la carta, disegnata sopra al titolo — qui non è rappresentabile.
     *
     * <p>La misura detta della X ({@code .record-tile .orb-x}, 34 per 30) vale ancora per gli storici
     * di gare, record e infortuni; lo storico allenamenti dal 26/09 ha la sua colonna, larga 88 su ogni
     * riga, e i comandi da 44 ({@code .history-tools}, {@code TheHistoryTakesAFingerTest}).
     */
    @Test
    @DisplayName("il nome cede, e i comandi hanno una larghezza loro")
    void theNameGivesWayAndTheControlsDoNot() throws IOException {
        String css = read(STYLESHEET);

        int tessera = css.indexOf(".record-tile {");
        assertThat(css.substring(tessera, css.indexOf('}', tessera)))
                .as("una riga sola, in fila")
                .contains("display: flex")
                .contains("align-items: center");

        int apre = css.indexOf(".record-tile > .record-open {");
        assertThat(css.substring(apre, css.indexOf('}', apre)))
                .as("il nome cede: con la base `auto` sarebbe il contenuto a decidere la larghezza")
                .contains("flex: 1 1 0")
                .contains("min-width: 0");

        int orb = css.indexOf(".record-tile .orb-x {");
        assertThat(css.substring(orb, css.indexOf('}', orb)))
                .as("e il comando ha una misura detta, non lasciata al contenuto: e' cio' che"
                        + " manteneva la X fuori dal titolo quando l'angolo era assoluto")
                .contains("width: 34px")
                .contains("height: 30px");

        int colonna = css.indexOf("\n.history-tools {");
        assertThat(colonna).as("la colonna dei comandi dello storico").isPositive();
        assertThat(css.substring(colonna, css.indexOf('}', colonna)))
                .as("larga uguale su ogni riga, o la cifra di una riga con un comando solo esce di colonna")
                .contains("flex: 0 0 88px");
    }

    /**
     * Delete X controls use the same treatment as every close X: only the glyph is visible.
     * The 44px target remains, with no background, border, shadow or danger tint.
     */
    @Test
    @DisplayName("the history delete X is only a glyph inside an invisible target")
    void itUsesTheSharedDeleteX() throws IOException {
        String fragment = read(FRAGMENT);
        String css = read(STYLESHEET);

        assertThat(fragment)
                .contains("class=\"rbtn delete-x orb-x\"")
                .contains("icon('remove')");
        assertThat(css)
                .contains("button.orb-x,")
                .contains("label.orb-x,")
                .contains("width: 44px;")
                .contains("height: 44px;")
                .contains("border: 0;")
                .contains("background: transparent;")
                .contains("box-shadow: none;")
                .doesNotContain("button.delete-x {");
    }
}
