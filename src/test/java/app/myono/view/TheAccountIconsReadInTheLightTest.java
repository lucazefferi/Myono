package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le sagome delle righe dell'account nell'accento da leggere (verifiche del taglio 9, 27/09).
 *
 * <p><b>Prima</b> «Che atleta sei» sul profilo e «Allenamenti dal telefono» su {@code /connections} portano la
 * sagoma di un allenamento ({@code .ico-training}), che per conto suo prende il secondo accento: con volt nel tema
 * chiaro era {@code rgb(242,244,247)} sulla faccia bianca, cioè una casella vuota; con pink azzurro, con mono grigio,
 * mentre le altre dodici righe erano nell'accento del testo. La regola della riga c'era per l'agenda, lo storico e
 * gli import, non per {@code .body-row}. E le sagome delle caselle «Passi» e «Notti» nell'accento pieno: su chiaro
 * con volt circa 1,2 a 1.
 *
 * <p>Il gettone vince per ogni tavolozza e ogni tema, perché {@code --accent-text} è definito per tutte e sette nei
 * due temi ({@code ContrastTest} ne misura il contrasto); qui la cascata, sulle catene vere, dice che è lui a vincere.
 * La riga rossa resta nel colore del pericolo.
 */
class TheAccountIconsReadInTheLightTest {

    private static final List<Cascade.El> PROFILE_ROW = Cascade.chain("html", "body", "main.app-shell",
            "section#allenamento-righe", "div.card.profile-rows", "ul.record-list", "li.record-tile.body-row",
            "a.record-open", "span.record-ico");
    private static final List<Cascade.El> PHONE_ROW = Cascade.chain("html", "body", "main.app-shell",
            "div#letto", "div.card.profile-rows.health-read-rows", "ul.record-list", "li.record-tile.body-row",
            "a.record-open", "span.record-ico");
    private static final List<Cascade.El> DANGER_ROW = Cascade.chain("html", "body", "main.app-shell",
            "div.card.profile-rows.privacy-erase", "ul.record-list", "li.record-tile.body-row.is-danger",
            "a.record-open", "span.record-ico");

    @Test
    @DisplayName("la sagoma di ogni riga dell'account, anche quella di un allenamento, nell'accento da leggere")
    void everyRowShapeReads() throws IOException {
        Cascade css = Cascade.app();
        for (List<Cascade.El> row : List.of(PROFILE_ROW, PHONE_ROW)) {
            for (String icon : List.of("svg.ico", "svg.ico.ico-training", "svg.ico.ico-intake")) {
                List<Cascade.El> shape = with(row, icon);
                assertThat(css.winner(shape, "--ico-tint", Cascade.Context.PHONE).value()).as(icon)
                        .isEqualTo("var(--accent-text)");
                assertThat(css.winner(shape, "color", Cascade.Context.PHONE).value()).as(icon)
                        .startsWith("var(--ico-tint");
            }
        }
    }

    @Test
    @DisplayName("la riga rossa resta nel colore del pericolo")
    void theDangerRowStaysRed() throws IOException {
        Cascade css = Cascade.app();
        assertThat(css.winner(with(DANGER_ROW, "svg.ico"), "--ico-tint", Cascade.Context.PHONE).value())
                .isEqualTo("var(--danger-ink)");
    }

    @Test
    @DisplayName("le sagome di «Passi» e «Notti» nell'accento da leggere")
    void theTileShapesRead() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> label = Cascade.chain("html", "body", "main.app-shell", "div#letto",
                "div.tiles.health-tiles", "div.tile", "span.tile-label", "svg.ico");
        assertThat(css.winner(label, "--ico-tint", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-text)");
        assertThat(css.winner(label, "color", Cascade.Context.PHONE).value()).startsWith("var(--ico-tint");
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> longer = new java.util.ArrayList<>(chain);
        longer.add(Cascade.El.of(spec));
        return longer;
    }
}
