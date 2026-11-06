package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un messaggio del coach non ancora visto ha lo sfondo e il bordino nel colore di dettaglio (06/11, Davide: «I nuovi messaggi in
 * chat fagli sfondo con bordino color dettaglio»), oltre a «Nuovo». Chiesto alla cascata, sulla catena vera della chat; quale
 * messaggio porta la classe lo dice {@code TheCoachSaysWhatIsNewTest}.
 */
class ANewMessageWearsTheDetailTest {

    private static List<Cascade.El> bubble(String classes) {
        return Cascade.chain("html", "body", "main.app-shell.chat-shell", "div.chat-box", "div.chat-scroll", "div.thread",
                "div.chat-day", "div." + classes);
    }

    @Test
    @DisplayName("il messaggio nuovo: sfondo tinto e bordino nel colore di dettaglio; uno già visto resta com'era")
    void aNewMessageWearsTheDetail() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> fresh = bubble("bubble.bubble-coach.is-new");
        assertThat(css.winner(fresh, "border-color", Cascade.Context.PHONE).value()).isEqualTo("var(--accent-2-text)");
        assertThat(css.winner(fresh, "background", Cascade.Context.PHONE).value()).contains("var(--accent-2)");
        assertThat(css.winner(bubble("bubble.bubble-coach"), "background", Cascade.Context.PHONE).value())
                .as("un messaggio già visto").doesNotContain("accent-2");
    }
}
