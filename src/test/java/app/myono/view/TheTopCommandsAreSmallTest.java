package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The commands of the header are 36 points, 34 under 375, so the brand keeps «Beta» beside it with the four of Vetro (Luca,
 * 24/12: «diminuisci dimensione icone in alto così logo e beta rimangono affiancati», then «anche su iPhone, sono troppo
 * ingombranti ora»). The finger still gets 44 points of height: the {@code ::after} reaches past the circle.
 */
class TheTopCommandsAreSmallTest {

    private static final Cascade.Context WIDE = new Cascade.Context(390, true, false);

    @Test
    @DisplayName("i comandi della testata sono da 36 punti, 34 sotto i 375, nei due stili; il dito ne prende 44 in altezza")
    void theCommandsLeaveRoomForTheBrand() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("galassia", "bento")) {
            List<Cascade.El> nav = Cascade.chain("html[data-style=" + style + "]", "body", "nav.top");
            assertThat(css.winner(nav, "--cmd", WIDE).value()).as(style).isEqualTo("36px");
            assertThat(css.winner(nav, "--cmd", Cascade.Context.PHONE).value()).as(style + " a 360").isEqualTo("34px");
            List<List<Cascade.El>> commands = new ArrayList<>();
            for (String command : List.of("a.rbtn.top-sync", "a.rbtn.top-chat.only-vetro", "a.rbtn.notif-btn")) {
                List<Cascade.El> chain = new ArrayList<>(nav);
                chain.add(Cascade.El.of(command));
                commands.add(chain);
            }
            List<Cascade.El> palette = new ArrayList<>(nav);
            palette.add(Cascade.El.of("details.appearance"));
            palette.add(Cascade.El.of("summary"));
            commands.add(palette);
            for (List<Cascade.El> command : commands) {
                for (String side : List.of("width", "height", "min-height")) {
                    assertThat(css.winner(command, side, WIDE).value()).as(style + " " + command.getLast() + " " + side)
                            .isEqualTo("var(--cmd)");
                }
                // Inside a rim of one point: 34 + 5 + 5 and 32 + 6 + 6 are the 44 under the finger; sideways, half the gap.
                assertThat(css.winner(command, "inset", WIDE, "::after").value()).isEqualTo("-5px -4px");
                assertThat(css.winner(command, "inset", Cascade.Context.PHONE, "::after").value()).isEqualTo("-6px -3px");
            }
        }
    }
}
