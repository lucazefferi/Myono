package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un bottone spento non sembra premibile (06/10, Luca: «adesso»). «Avanti» del passo della foto nell'ingresso si spegne
 * mentre la foto parte ({@code hx-disabled-elt}) e restava pieno nell'accento, con il suo bagliore: sembrava premibile.
 * L'aspetto da spento c'era solo per il salva dei fogli ({@code .checkin-submit:disabled}), ed è per questo che sulla
 * dieta diventava grigio e qui no. Ora è una regola della casa per ogni {@code .btn}, chiesta alla cascata sulla
 * catena vera.
 */
class ADisabledButtonDoesNotLookPressableTest {

    private static final String[] PHOTO_STEP = {"html", "body", "main.app-shell", "div.onboarding", "div.step-body",
            "div.avatar-row", "form.avatar-form"};

    private static List<Cascade.El> on(String button) {
        String[] specs = java.util.Arrays.copyOf(PHOTO_STEP, PHOTO_STEP.length + 1);
        specs[PHOTO_STEP.length] = button;
        return Cascade.chain(specs);
    }

    @Test
    @DisplayName("«Avanti» spento nell'ingresso: faccia grigia e piatta, testo spento; acceso resta nell'accento")
    void theDisabledContinueIsGrey() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> off = on("button.btn.btn-primary[disabled]");

        assertThat(css.winner(off, "background", Cascade.Context.PHONE).value()).isEqualTo("var(--surface-2)");
        assertThat(css.winner(off, "box-shadow", Cascade.Context.PHONE).value()).isEqualTo("none");
        assertThat(css.winner(off, "color", Cascade.Context.PHONE).value()).isEqualTo("var(--mut2)");
        assertThat(css.winner(off, "cursor", Cascade.Context.PHONE).value()).isEqualTo("not-allowed");

        List<Cascade.El> on = on("button.btn.btn-primary");
        assertThat(css.winner(on, "background", Cascade.Context.PHONE).value()).isEqualTo("var(--button-face)");
        assertThat(css.winner(on, "--solid", Cascade.Context.PHONE).value()).isEqualTo("var(--accent)");
    }

    @Test
    @DisplayName("anche un secondario spento, e il salva di un foglio, con la stessa regola")
    void everyDisabledButtonIsTheSame() throws IOException {
        Cascade css = Cascade.app();
        assertThat(css.winner(on("button.btn.btn-secondary[disabled]"), "background", Cascade.Context.PHONE).value())
                .isEqualTo("var(--surface-2)");
        assertThat(css.winner(Cascade.chain("html", "body", "main.app-shell", "dialog.checkin-dialog",
                "form.checkin-form", "div.checkin-save-row", "button.btn.btn-primary.checkin-submit[disabled]"),
                "background", Cascade.Context.PHONE).value()).isEqualTo("var(--surface-2)");
    }
}
