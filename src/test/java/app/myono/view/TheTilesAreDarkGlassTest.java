package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * In Vetro a tile on a card is dark glass (Luca, 24/12: «Le tessere in tutta la app si vedono poco con sfondo, prova a farle di
 * vetro scuro anziché chiaro», and of the event of the plan with its pen and its X: «Anche queste scure»). Light on light, a
 * tile was its card again. Pills and buttons stay light, and Bento keeps its faces.
 */
class TheTilesAreDarkGlassTest {

    private static final String DARK = "var(--glass-tile) border-box";

    private static List<Cascade.El> home(String style, String... rest) {
        List<String> specs = new ArrayList<>(List.of("html[data-style=" + style + "]", "body", "main.app-shell"));
        specs.addAll(List.of(rest));
        return Cascade.chain(specs.toArray(String[]::new));
    }

    private static List<Cascade.El> event(String style, String row, String... inside) {
        List<String> rest = new ArrayList<>(List.of("section.card.home-section", "section.next-workout", "ul.record-list", row));
        rest.addAll(List.of(inside));
        return home(style, rest.toArray(String[]::new));
    }

    private static String value(Cascade.Winner winner) {
        return winner == null ? null : winner.value();
    }

    @Test
    @DisplayName("il vetro delle tessere è scuro e ogni faccia di Vetro lo legge; quello delle pastiglie resta chiaro")
    void theGlassOfATileIsDark() throws IOException {
        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(sheet).as("scuro, come nella tavola vista da Luca")
                .contains("--glass-tile: linear-gradient(180deg, rgb(8 10 22 / .52), rgb(8 10 22 / .4));");
        assertThat(sheet).as("le pastiglie e i bottoni restano di vetro chiaro")
                .contains("--glass-pill: linear-gradient(180deg, rgb(255 255 255 / .12), rgb(255 255 255 / .08));");
        assertThat(sheet).as("tutto quello che non è una carta sta su quel vetro")
                .contains(":root[data-style=\"galassia\"] *::after { --metal-face: var(--glass-tile) border-box; }");
    }

    @Test
    @DisplayName("la tessera di oggi e i tre numeri della Home sono di vetro scuro")
    void theTilesOfTheHome() throws IOException {
        Cascade css = Cascade.app();
        assertThat(value(css.winner(home("galassia", "div.vetro-hero", "div.vetro-left", "a.vetro-today"), "background",
                Cascade.Context.PHONE))).as("la tessera di oggi").isEqualTo(DARK);
        assertThat(value(css.winner(home("galassia", "div.vetro-tiles", "div.tile.tile-small"), "background",
                Cascade.Context.PHONE))).as("passi, sonno e battito").isEqualTo(DARK);
    }

    @Test
    @DisplayName("l'evento del piano, la sua penna, la sua X e la nota della settimana sono di vetro scuro; in Bento no")
    void theEventOfThePlanAndItsTwoSquares() throws IOException {
        Cascade css = Cascade.app();
        String row = "li.record-tile.event-row";
        assertThat(value(css.winner(event("galassia", row, "a.record-open"), "background", Cascade.Context.PHONE)))
                .as("la tessera dell'evento").isEqualTo(DARK);
        assertThat(value(css.winner(event("galassia", row, "a.record-open", "span.event-row-edit"), "background",
                Cascade.Context.PHONE, "::before"))).as("la penna").isEqualTo(DARK);
        assertThat(value(css.winner(event("galassia", row, "form.record-erase", "button.orb-x"), "background",
                Cascade.Context.PHONE, "::before"))).as("la X").isEqualTo(DARK);
        assertThat(value(css.winner(home("galassia", "section.card.home-section", "section.next-workout", "p.week-verdict"),
                "background", Cascade.Context.PHONE))).as("la nota della settimana").isEqualTo(DARK);

        assertThat(value(css.winner(event("bento", row, "a.record-open"), "background", Cascade.Context.PHONE)))
                .as("Bento tiene la sua tessera").isEqualTo("color-mix(in srgb, var(--surface-2) 80%, transparent)");
        assertThat(value(css.winner(home("bento", "section.card.home-section", "section.next-workout", "p.week-verdict"),
                "background", Cascade.Context.PHONE))).as("e la sua nota").isEqualTo("var(--field)");
    }

    /** The rim of the glass replaces the frame of a plain event only: a race is told from the rest by its accent. */
    @Test
    @DisplayName("una gara resta incorniciata nell'accento, e una nota tiene la sua striscia")
    void aRaceKeepsItsAccent() throws IOException {
        Cascade css = Cascade.app();
        assertThat(value(css.winner(event("galassia", "li.record-tile.event-row", "a.record-open"), "border-color",
                Cascade.Context.PHONE))).as("un evento qualunque: il filo del vetro").isEqualTo("var(--glass-rim)");
        assertThat(value(css.winner(event("galassia", "li.record-tile.event-row.event-row-race", "a.record-open"),
                "border-color", Cascade.Context.PHONE))).as("una gara: il suo bordo").isNotEqualTo("var(--glass-rim)");
        assertThat(value(css.winner(home("galassia", "section.card.home-section", "section.next-workout", "p.week-verdict"),
                "border-color", Cascade.Context.PHONE))).as("la nota: la striscia a sinistra resta sua")
                .isNotEqualTo("var(--glass-rim)");
    }
}
