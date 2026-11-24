package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il foglio di un esercizio con una posa sola (24/11): le illustrazioni di RepDB della wall ball, del burpee, della corda
 * e delle tenute sono un'immagine, e il foglio non dice «Partenza» e «Arrivo» su una posa che non parte e non arriva.
 * {@code app.js} mette {@code is-one-pose} sul foglio quando la miniatura toccata non ha l'arrivo
 * ({@code AnExerciseShowsItsPhotosTest.theSheetIsFilledFromTheThumb}); qui la cascata dice cosa resta.
 */
class AnExerciseWithOnePoseTest {

    private static final String ONE = "dialog.checkin-dialog.exercise-photo-dialog.is-one-pose";
    private static final String TWO = "dialog.checkin-dialog.exercise-photo-dialog";

    private static String display(Cascade sheet, String dialog, String... inside) {
        List<String> specs = new ArrayList<>(List.of(dialog, "div.checkin-form", "div.exercise-photo-body",
                "div.exercise-zoom"));
        specs.addAll(Arrays.asList(inside));
        Cascade.Winner winner = sheet.winner(Cascade.chain(specs.toArray(String[]::new)), "display",
                Cascade.Context.PHONE);
        return winner == null ? "" : winner.value();
    }

    @Test
    @DisplayName("con una posa sola l'arrivo e le due parole se ne vanno, e l'immagine resta")
    void onePoseHasNoStartOrEnd() throws IOException {
        Cascade sheet = Cascade.app();
        assertThat(display(sheet, ONE, "figure.exercise-zoom-end")).isEqualTo("none");
        assertThat(display(sheet, ONE, "figure.exercise-zoom-start", "figcaption")).isEqualTo("none");
        assertThat(display(sheet, ONE, "figure.exercise-zoom-start")).isNotEqualTo("none");
        assertThat(display(sheet, ONE, "figure.exercise-zoom-start", "img")).isNotEqualTo("none");
        assertThat(display(sheet, TWO, "figure.exercise-zoom-end")).as("con due pose, come prima").isNotEqualTo("none");
        assertThat(display(sheet, TWO, "figure.exercise-zoom-end", "figcaption")).isNotEqualTo("none");
    }
}
