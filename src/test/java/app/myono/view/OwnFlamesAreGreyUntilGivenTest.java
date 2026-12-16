package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 16/12, Luca: «Fiamma miei allenamento Rossa solo se qualcuno ha messo flame altrimenti grigia». The read-only flames of
 * the athlete's own workout are red once somebody gave one ({@code is-zero} otherwise: grey and empty), and the button
 * under anybody else's is grey until the viewer gives one ({@code is-on}).
 */
class OwnFlamesAreGreyUntilGivenTest {

    private static List<Cascade.El> with(List<Cascade.El> chain, String last) {
        List<Cascade.El> longer = new ArrayList<>(chain);
        longer.add(Cascade.El.of(last));
        return longer;
    }

    @Test
    @DisplayName("sui tuoi la fiamma è rossa se qualcuno l'ha data, grigia e vuota altrimenti; quella degli altri grigia finché non la dai")
    void redOnlyWhenGiven() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> given = Cascade.chain("html", "body", "main.app-shell", "p.follow-fire.is-seen",
                "span.follow-fire-count-seen");
        List<Cascade.El> none = Cascade.chain("html", "body", "main.app-shell", "p.follow-fire.is-seen.is-zero",
                "span.follow-fire-count-seen");
        List<Cascade.El> button = Cascade.chain("html", "body", "main.app-shell", "form.follow-fire",
                "button.follow-fire-button");
        List<Cascade.El> pressed = Cascade.chain("html", "body", "main.app-shell", "form.follow-fire",
                "button.follow-fire-button.is-on");

        assertThat(css.winner(given, "color", Cascade.Context.PHONE).value()).isEqualTo("#ff3040");
        assertThat(css.winner(with(given, "svg.ico"), "fill", Cascade.Context.PHONE).value()).isEqualTo("currentColor");
        assertThat(css.winner(none, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--mut)");
        assertThat(css.winner(with(none, "svg.ico"), "fill", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(button, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--mut)");
        assertThat(css.winner(pressed, "color", Cascade.Context.PHONE).value()).isEqualTo("#ff3040");
    }
}
