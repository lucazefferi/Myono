package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Quello che si tocca nell'ingresso e nelle domande di «Nuovo piano», alto quanto un dito e chiesto alla cascata
 * ({@link Cascade}) con la catena vera della pagina (verifiche del taglio 10, 27/09; le tessere con la foto e le domande dal
 * 28/12).
 *
 * <p><b>Prima</b> {@code TheDisciplinesAreTilesTest} leggeva la misura dalla regola della tessera: una regola scritta dopo la
 * portava a 40, e la prova restava verde (C4, la forma che {@code src/test/CLAUDE.md} vieta).
 */
class TheDisciplineTileIs64Test {

    private static final List<Cascade.Context> PHONES =
            List.of(Cascade.Context.PHONE, Cascade.Context.PHONE_WITHOUT_SCRIPT);

    @Test
    @DisplayName("la tessera di una disciplina, nell'ingresso: almeno 64 per la cascata, con lo script e senza")
    void theTileIs64() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> tile = Cascade.chain("html", "body", "main.app-shell", "div.onboarding", "div.step-body",
                "form#goals-form", "section.goals-parts", "div.plan-tiles", "div.plan-tile-cell", "label.plan-tile");
        for (Cascade.Context context : PHONES) {
            assertThat(Cascade.px(css.winner(tile, "height", context))).isGreaterThanOrEqualTo(64);
        }
    }

    @Test
    @DisplayName("le risposte di «Nuovo piano»: una foto 104, una gara 56, un giorno 48, chi divide la settimana 104, una scheda 88, una pastiglia 52")
    void theAnswersTakeAThumb() throws IOException {
        Cascade css = Cascade.app();
        List<String> page = List.of("html", "body", "main.app-shell", "div.onboarding", "div.step-body");
        for (Cascade.Context context : PHONES) {
            assertThat(tall(css, context, page, "form.why-tiles", "button.why-tile")).isGreaterThanOrEqualTo(104);
            assertThat(tall(css, context, page, "form.race-marked", "button.race-pick")).isGreaterThanOrEqualTo(56);
            // The seven days share the height of the screen: what is written is the least a row can have.
            List<String> days = new java.util.ArrayList<>(page);
            days.addAll(List.of("form#plan-days", "div.day-rows"));
            assertThat(css.winner(Cascade.chain(days.toArray(String[]::new)), "grid-template-rows", context).value())
                    .contains("repeat(5, minmax(48px, 1fr))", "repeat(2, minmax(48px, 1fr))");
            assertThat(tall(css, context, page, "form.who-boxes", "button.who-box")).isGreaterThanOrEqualTo(104);
            assertThat(tall(css, context, page, "form#plan-cards", "div.card-days", "button.card-day")).isGreaterThanOrEqualTo(88);
            assertThat(tall(css, context, page, "form", "fieldset.programme-kinds", "label.programme-pill"))
                    .isGreaterThanOrEqualTo(52);
        }
    }

    private static Integer tall(Cascade css, Cascade.Context context, List<String> page, String... rest) {
        List<String> chain = new java.util.ArrayList<>(page);
        chain.addAll(List.of(rest));
        return Cascade.px(css.winner(Cascade.chain(chain.toArray(String[]::new)), "min-height", context));
    }
}
