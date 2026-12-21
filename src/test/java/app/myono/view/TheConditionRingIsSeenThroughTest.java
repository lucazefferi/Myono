package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;

/**
 * The button over the condition ring must stay clear (21/12, Luca's capture of v1.32.6: the ring was an empty dark disc with
 * no score). {@code button[class]} gives every button the metal face and beats a single class, so {@code .gauge-open} alone
 * lost the cascade and painted over the score.
 */
class TheConditionRingIsSeenThroughTest {

    @Test
    @DisplayName("il bottone sopra l'anello è trasparente, con e senza script")
    void theRingButtonIsClear() throws IOException {
        Cascade css = Cascade.app();
        List<El> button = Cascade.chain("html", "body", "main.app-shell", "div.gauge", "button.gauge-open");
        for (Context context : List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT)) {
            assertThat(css.winner(button, "background", context).value()).isEqualTo("transparent");
            assertThat(css.winner(button, "box-shadow", context).value()).isEqualTo("none");
        }
    }
}
