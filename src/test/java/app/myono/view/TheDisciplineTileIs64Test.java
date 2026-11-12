package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La tessera di una disciplina nella configurazione, e la carta sotto la tessera scelta, chieste alla cascata
 * ({@link Cascade}) con la catena vera del template (verifiche del taglio 10, 27/09).
 *
 * <p><b>Prima</b> {@code TheDisciplinesAreTilesTest} leggeva {@code min-height: 64px} dalla regola della tessera: una
 * regola scritta dopo la portava a 40, e la prova restava verde (C4, la forma che {@code src/test/CLAUDE.md} vieta).
 * E la carta sotto la tessera era una scatola sua con il solo filo, una superficie che il resto dell'applicazione non
 * ha (regole 2.4, la regola di Luca del 27/09 sulle scatole che non si premono): ora è una {@code .card}.
 */
class TheDisciplineTileIs64Test {

    private static final List<Cascade.El> DISCIPLINE = Cascade.chain("html", "body", "main.app-shell",
            "div.onboarding", "div.step-body", "form", "ul.discipline-list.onboarding-disciplines", "li.discipline");

    @Test
    @DisplayName("la tessera di una disciplina, nella configurazione: 64 per la cascata, con lo script e senza")
    void theTileIs64() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> pick = with(DISCIPLINE, "label.discipline-pick");
        for (Cascade.Context context : List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(Cascade.px(css.winner(pick, "min-height", context))).isGreaterThanOrEqualTo(64);
        }
    }

    @Test
    @DisplayName("la carta della disciplina scelta è una carta: metallo piatto, il fianco dei riquadri, il filo")
    void theCardIsACard() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> card = with(DISCIPLINE, "div.discipline-body.card");
        Cascade.Context phone = Cascade.Context.PHONE;
        assertThat(css.winner(card, "background", phone).value()).contains("var(--metal-face)");
        assertThat(css.winner(card, "box-shadow", phone).value()).contains("var(--lift-edge)")
                .contains("var(--edge-lit)");
        assertThat(css.winner(card, "border", phone).selector()).as("il filo è quello della carta").isEqualTo(".card");
        assertThat(css.winner(card, "border-radius", phone).selector()).isEqualTo(".card");
    }

    private static List<Cascade.El> with(List<Cascade.El> chain, String spec) {
        List<Cascade.El> out = new java.util.ArrayList<>(chain);
        out.add(Cascade.El.of(spec));
        return out;
    }
}
