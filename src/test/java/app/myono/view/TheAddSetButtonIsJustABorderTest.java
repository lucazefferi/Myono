package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;

/**
 * «+ Aggiungi serie» <i>«come bottone trasparente cioè solo bordi e font non accentato»</i> (29/09).
 *
 * <p>Chiesto alla cascata e non a una regola: ogni {@code button[class]} prende la faccia metallica
 * con una specificita' piu' alta di una classe sola, e una regola «background: transparent» scritta
 * con il selettore sbagliato sarebbe stata li', giusta a leggerla e battuta a schermo.
 */
class TheAddSetButtonIsJustABorderTest {

    @Test
    @DisplayName("niente faccia, niente accento, alto quanto un dito - con e senza script")
    void theButtonIsJustABorder() throws IOException {
        Cascade css = Cascade.app();
        List<El> button = Cascade.chain("html", "body", "main.app-shell", "div#workout-tracker",
                "details.card.session-exercise", "form.session-exercise-form", "button.session-add-set");
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(css.winner(button, "background", context).value()).isEqualTo("transparent");
            assertThat(css.winner(button, "box-shadow", context).value()).isEqualTo("none");
            assertThat(css.winner(button, "color", context).value()).isEqualTo("var(--ink)");
            assertThat(Cascade.px(css.winner(button, "min-height", context))).isGreaterThanOrEqualTo(44);
        }
    }
}
