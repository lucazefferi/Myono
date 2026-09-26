package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I segni del corpo e del cibo si leggono nel tema chiaro, con ogni tavolozza (taglio 6, D8, 26/09).
 *
 * <p><b>Prima</b>, misurato con {@code getComputedStyle} a 360 nel chiaro: la linea e i punti del peso
 * in {@code --accent} (volt {@code rgb(215,255,46)}, tiffany {@code rgb(46,230,223)} sul bianco); le
 * sagome delle discipline e degli obiettivi in {@code --accent-2} nudo (con volt {@code rgb(242,244,247)},
 * bianco su bianco, anche nell'iscrizione, che usa le stesse classi); il filo del messaggio di Davide
 * su {@code /diet} in {@code --tiffany} scritto a mano, con qualunque tavolozza; e l'icona della carta
 * «Chi scrive un piano» in {@code --accent-3} ({@code ico-intake}), che con volt è quasi bianco.
 *
 * <p><b>Ora</b> il gemello da leggere di ogni colore: {@code --accent-text} per la linea, i punti, il
 * filo e l'icona, {@code --accent-2-text} per le sagome (il secondo colore del marchio, che lì vuol dire
 * allenamento: nel buio restano quelle di prima, critica della pagina E6). <b>E la linea
 * dell'obiettivo è tratteggiata</b>: con la tavolozza verde nel chiaro l'accento da leggere è
 * {@code #168044} e la linea dell'obiettivo {@code --ok} è {@code #1a7f37}, e il colore era l'unica cosa
 * che le distingueva (E7).
 *
 * <p>Chiesto alla cascata, per l'elemento vero con i suoi antenati ({@link Cascade}): una regola
 * scritta dopo con un altro selettore che rimettesse l'accento nudo la vincerebbe, e una prova che cerca
 * la regola giusta resterebbe verde.
 */
class TheBodyAndFoodColoursReadInTheLightTest {

    private static final List<Cascade.El> CHART = Cascade.chain("html", "body", "main.app-shell",
            "section.card", "svg.weight-chart");

    @Test
    @DisplayName("la linea e i punti del peso nell'accento da leggere")
    void theWeightLineReads() throws IOException {
        Cascade css = Cascade.app();
        for (Cascade.Context where : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(css.winner(with(CHART, "path.weight-line"), "stroke", where).value())
                    .isEqualTo("var(--accent-text)");
            assertThat(css.winner(with(CHART, "circle.weight-dot"), "fill", where).value())
                    .isEqualTo("var(--accent-text)");
        }
    }

    @Test
    @DisplayName("la linea dell'obiettivo verde e tratteggiata: non si distingue solo per colore")
    void theTargetLineIsDashed() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> target = with(CHART, "line.weight-target-line");
        assertThat(css.winner(target, "stroke", Cascade.Context.PHONE).value()).isEqualTo("var(--ok)");
        String dashes = css.winner(target, "stroke-dasharray", Cascade.Context.PHONE).value();
        assertThat(dashes.split("[\\s,]+"))
                .as("un tratteggio, non il trattino unico che disegna la linea (stroke-dasharray=\"100\")")
                .hasSizeGreaterThan(2);
    }

    @Test
    @DisplayName("le sagome delle discipline e degli obiettivi nel secondo colore da leggere, qui e nell'iscrizione")
    void theDisciplineShapesRead() throws IOException {
        Cascade css = Cascade.app();
        for (String pick : List.of("label.discipline-pick", "label.goal-pick")) {
            for (String icon : List.of("svg.ico", "svg.ico.ico-training", "svg.ico.ico-intake")) {
                // La catena corta, e quella vera di /goals: una regola scritta dopo con un antenato in più
                // (la piega «Cosa alleni?») vincerebbe solo lì.
                for (List<Cascade.El> shape : List.of(
                        Cascade.chain("html", "body", "main.app-shell", "li.discipline", pick, icon),
                        Cascade.chain("html", "body", "main.app-shell", "form#goals-form",
                                "details#disciplines.card.card-fold.discipline-card[open]", "ul.discipline-list",
                                "li.discipline", pick, icon))) {
                    assertThat(css.winner(shape, "--ico-tint", Cascade.Context.PHONE).value())
                            .as(pick + " " + icon).isEqualTo("var(--accent-2-text)");
                    assertThat(css.winner(shape, "color", Cascade.Context.PHONE).value())
                            .as(pick + " " + icon).startsWith("var(--ico-tint");
                }
            }
        }
    }

    @Test
    @DisplayName("il filo del messaggio di Davide e l'icona della sua carta nell'accento da leggere")
    void theNutritionistCardReads() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> card = Cascade.chain("html", "body", "main.app-shell", "section.card.diet-professional");
        assertThat(css.winner(with(card, "p.diet-disclaimer"), "border-left", Cascade.Context.PHONE).value())
                .contains("var(--accent-text)").doesNotContain("tiffany");
        List<Cascade.El> icon = with(with(with(card, "div.card-head"), "div.card-title-row"), "svg.ico.ico-intake");
        assertThat(css.winner(icon, "--ico-tint", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-text)");
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }
}
