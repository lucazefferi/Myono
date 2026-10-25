package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.view.Cascade.Context;
import app.hybrx.view.Cascade.El;
import app.hybrx.view.Cascade.Winner;

/**
 * Il valore di un esame sta nella sua colonna (25/10, Luca, con la cattura della voce: <i>«Tutte le cifre allineate così
 * e le unità di misura in grigio sotto. Stesse misure dei font»</i>). L'unità accanto al numero lo spostava a sinistra
 * di quanto è lunga: «15,7 g/dl» e «4,95 x10^6/ul» non finivano nello stesso punto. Ora il numero è sopra, allineato a
 * destra, e l'unità sotto, grigia; le misure restano 17 e 12.
 */
class ALabValueStandsInItsColumnTest {

    private static final List<El> VALUE = Cascade.chain("html", "body", "main.app-shell.labs-page", "div.card.profile-rows",
            "ul.record-list", "li.record-tile.body-row.lab-row", "a.record-open", "span.record-state.lab-value");

    private static String value(Cascade css, List<El> chain, String property) {
        Winner winner = css.winner(chain, property, Context.PHONE);
        return winner == null ? null : winner.value();
    }

    @Test
    @DisplayName("il numero sopra, allineato a destra, e l'unità sotto in grigio, con le misure di prima")
    void theUnitGoesUnderTheNumber() throws IOException {
        Cascade css = Cascade.app();
        assertThat(value(css, VALUE, "display")).isEqualTo("flex");
        assertThat(value(css, VALUE, "flex-direction")).isEqualTo("column");
        assertThat(value(css, VALUE, "align-items")).isEqualTo("flex-end");
        assertThat(value(css, VALUE, "font-size")).isEqualTo("17px");
        List<El> unit = new java.util.ArrayList<>(VALUE);
        unit.addAll(Cascade.chain("small"));
        assertThat(value(css, unit, "font-size")).isEqualTo("12px");
        assertThat(value(css, unit, "color")).isEqualTo("var(--mut2)");
        assertThat(value(css, unit, "margin-left")).as("sotto, non accanto").isEqualTo("0");
    }
}
