package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.Winner;

/**
 * <b>La barra delle azioni</b> (02/11, DA-FARE §62): <i>«Il bottone al centro diventa "azioni" e cliccandolo apre una
 * seconda barra sopra con azioni disponibili»</i>, con il «+» al centro, e nella seconda barra il pasto, il microfono e
 * l'allenamento.
 *
 * <p>Si apre con una casella, come il cassetto, quindi senza script: la casella sta prima delle due barre (il «~» guarda
 * solo avanti), il «+» è la sua etichetta nella barra in basso, e il microfono è passato nella seconda barra. E la
 * casella è fissa: assoluta in fondo al documento, il fuoco che l'etichetta le dà faceva scorrere la pagina fino al nero
 * dopo il piè di pagina (visto nel browser).
 */
class TheActionsBarTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String layout() throws IOException {
        return Files.readString(LAYOUT, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    @Test
    @DisplayName("la casella prima delle due barre, il «+» nella barra in basso, pasto, microfono e allenamento sopra")
    void theBarsAndTheirCommands() throws IOException {
        String page = layout();
        int box = page.indexOf("id=\"actions-toggle\"");
        int bottom = page.indexOf("<nav class=\"bottom-bar\"");
        int actions = page.indexOf("<nav class=\"actions-bar\"");
        assertThat(box).as("la casella").isPositive().isLessThan(bottom);
        assertThat(actions).as("la seconda barra, dopo la barra in basso").isGreaterThan(bottom);

        String bar = page.substring(bottom, page.indexOf("</nav>", bottom));
        assertThat(bar).contains("<label for=\"actions-toggle\" class=\"mic-fab actions-fab\"")
                .as("il microfono non è più nella barra in basso").doesNotContain("id=\"mic-button\"");

        String second = page.substring(actions, page.indexOf("</nav>", actions));
        int meal = second.indexOf("@{/dashboard(pasto='')}");
        int mic = second.indexOf("id=\"mic-button\"");
        int workout = second.indexOf("@{/allenamento}");
        assertThat(meal).as("il pasto, a sinistra").isPositive();
        assertThat(mic).as("il microfono, al centro").isGreaterThan(meal);
        assertThat(workout).as("l'allenamento, a destra").isGreaterThan(mic);
        assertThat(second).contains("icon('meal')").contains("icon('add-activity')");
        // Luca, 14/12: «Avvia un'attività (d'ora in poi farà solo quello)», straight to the discipline tiles.
        assertThat(second).as("niente più foglio «Aggiungi attività»").doesNotContain("aggiungi=");
    }

    /**
     * Luca, 14/12: «sopra alle icone c'è un box della stessa dimensione che spiega a cosa servono quei comandi», square, with
     * the tiles' own ring. A hint is not a command: it is skipped by the finger and by the screen reader.
     */
    @Test
    @DisplayName("sopra ogni tessera il suo box quadrato che spiega, con il bordo delle tessere, che non si tocca")
    void eachTileHasItsHint() throws IOException {
        String page = layout();
        int actions = page.indexOf("<nav class=\"actions-bar\"");
        String second = page.substring(actions, page.indexOf("</nav>", actions));
        int meal = second.indexOf("#{nav.actions.meal.hint}");
        int chat = second.indexOf("#{nav.actions.chat.hint}");
        int workout = second.indexOf("#{nav.actions.workout.hint}");
        assertThat(List.of(meal, chat, workout)).as("in fila, come le tessere").isSorted().doesNotContain(-1);
        assertThat(second.split("<p class=\"actions-hint\" aria-hidden=\"true\">", -1)).hasSize(4);

        Cascade css = Cascade.app();
        List<Cascade.El> hint = Cascade.chain("html", "body", "nav.actions-bar", "p.actions-hint");
        assertThat(css.winner(hint, "width", Context.PHONE).value()).as("quadrato").isEqualTo("88px");
        assertThat(css.winner(hint, "height", Context.PHONE).value()).isEqualTo("88px");
        assertThat(css.winner(hint, "pointer-events", Context.PHONE).value()).isEqualTo("none");
        String sheet = Files.readString(CSS, StandardCharsets.UTF_8);
        assertThat(sheet).as("il bordo delle tessere").contains(".actions-hint::before");
    }

    @Test
    @DisplayName("la seconda barra si apre dalla casella, e la casella è fissa")
    void itOpensFromTheBoxWithoutScrolling() throws IOException {
        String css = Files.readString(CSS, StandardCharsets.UTF_8);
        assertThat(css).contains(".actions-toggle:checked ~ .actions-bar { display: grid; }");
        String rule = css.substring(css.indexOf("\n.actions-bar {"));
        assertThat(rule.substring(0, rule.indexOf('}'))).as("chiusa di norma").contains("display: none;");

        Winner position = Cascade.app().winner(Cascade.chain("html", "body", "input#actions-toggle.actions-toggle"),
                "position", Context.PHONE);
        assertThat(position == null ? null : position.value()).isEqualTo("fixed");
    }

    /** Luca, 02/11, con le due barre: «Le icone sopra sono più nitide di quelle sotto, rendi quelle sotto uguali». */
    @Test
    @DisplayName("le icone della barra in basso hanno il colore di quelle delle tessere sopra")
    void theIconsAreAsSharpAsTheTiles() throws IOException {
        Cascade css = Cascade.app();
        Winner below = css.winner(Cascade.chain("html", "body", "nav.bottom-bar", "a.bar-icon"), "color", Context.PHONE);
        Winner above = css.winner(Cascade.chain("html", "body", "nav.actions-bar", "a.mic-fab.actions-tile"), "color",
                Context.PHONE);
        assertThat(below.value()).isEqualTo(above.value()).contains("78%");
    }
}
