package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The commands of the header are 36 points, so the brand keeps «Beta» beside it at 360 (Luca, 24/12: «diminuisci dimensione
 * icone in alto così logo e beta rimangono affiancati», then «anche su iPhone, sono troppo ingombranti ora»). The finger still
 * gets 44 by 44: the {@code ::after} reaches past the circle, half the gap to its neighbour.
 */
class TheTopCommandsAreSmallTest {

    @Test
    @DisplayName("i comandi della testata sono da 36 punti nei due stili, e il dito ne prende 44 per 44")
    void theCommandsLeaveRoomForTheBrand() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("galassia", "bento")) {
            for (String command : List.of("a.rbtn.top-sync", "a.rbtn.top-chat.only-vetro", "a.rbtn.notif-btn")) {
                List<Cascade.El> chain = Cascade.chain("html[data-style=" + style + "]", "body", "nav.top", command);
                for (String side : List.of("width", "height", "min-height")) {
                    assertThat(css.winner(chain, side, Cascade.Context.PHONE).value()).as(style + " " + command + " " + side)
                            .isEqualTo("36px");
                }
                // Inside a rim of one point: 34 + 5 + 5 is the 44; sideways it is half the gap of eight, so two never overlap.
                assertThat(css.winner(chain, "inset", Cascade.Context.PHONE, "::after").value()).isEqualTo("-5px");
            }
            List<Cascade.El> nav = Cascade.chain("html[data-style=" + style + "]", "body", "nav.top");
            assertThat(css.winner(nav, "gap", Cascade.Context.PHONE).value()).as(style + ": 36 + 8 is the 44 of each").isEqualTo("8px");
            assertThat(css.winner(Cascade.chain("html[data-style=" + style + "]", "body", "nav.top", "a.logo"), "margin-right",
                    Cascade.Context.PHONE).value()).as(style + ": the room opens after the brand").isEqualTo("auto");
        }
    }
}
