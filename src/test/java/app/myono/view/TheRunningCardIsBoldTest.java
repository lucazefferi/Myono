package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La carta dell'allenamento in corso sulla Home, in grassetto (Luca, 15/11, guardando le catture della palestra in corso e
 * della registrazione dal vivo: <i>«Grassetta un po' il tutto perché si deve vedere bene, io stesso prima non lo
 * vedevo»</i>; alla domanda su cosa: «La carta in Home»).
 *
 * <p>L'occhiello (lo stato, il nome dello sport o della scheda), il tempo grande e «Torna all'allenamento» hanno il
 * secondo peso di Jost, 500, che e' il grassetto della casa ({@code TwoWeightsPerFontTest}: due pesi, e nessun file per
 * un 600 o un 700). Vale per le due carte, che hanno le stesse classi ({@code running-workout :: one} e
 * {@code live-draft :: home}), e nei due stili. <b>Non nel tracker</b>: la testata dell'allenamento ({@code .session-top})
 * usa le stesse classi del contatore e resta com'era - le regole stanno sotto {@code .running-workout}.
 *
 * <p>Si chiede alla cascata, non a una regola ({@code src/test/CLAUDE.md}): una regola scritta dopo, con un altro
 * selettore, la batterebbe e una prova che cerca la dichiarazione resterebbe verde.
 */
class TheRunningCardIsBoldTest {

    private static final Cascade.Context PHONE = Cascade.Context.PHONE;

    private static List<Cascade.El> home(String style, String... inside) {
        List<String> specs = new ArrayList<>(List.of("html[data-style=" + style + "]", "body", "main.app-shell",
                "section.condition-card", "a.running-workout.session-counter"));
        specs.addAll(List.of(inside));
        return Cascade.chain(specs.toArray(String[]::new));
    }

    private static List<Cascade.El> tracker(String style, String... inside) {
        List<String> specs = new ArrayList<>(List.of("html[data-style=" + style + "]", "body", "main.app-shell",
                "div.card.session-top.is-running", "div.session-counter"));
        specs.addAll(List.of(inside));
        return Cascade.chain(specs.toArray(String[]::new));
    }

    @Test
    @DisplayName("sulla Home l'occhiello, il tempo e «Torna all'allenamento» della carta in corso sono in grassetto, nei due stili")
    void theHomeCardIsBold() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("bento", "galassia")) {
            for (String part : List.of("span.session-counter-eyebrow", "span.session-counter-time",
                    "span.running-workout-since", "span.running-workout-back")) {
                Cascade.Winner weight = css.winner(home(style, part), "font-weight", PHONE);
                assertThat(weight).as(style + " " + part).isNotNull();
                assertThat(weight.value()).as(style + " " + part).isEqualTo("500");
            }
        }
    }

    @Test
    @DisplayName("la carta rimasta aperta e non in corso ha lo stesso peso: e' la stessa carta, piu' quieta nel colore")
    void theStaleCardToo() throws IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> stale = Cascade.chain("html[data-style=bento]", "body", "main.app-shell", "section.condition-card",
                "a.running-workout.session-counter.running-workout-stale", "span.running-workout-since");
        assertThat(css.winner(stale, "font-weight", PHONE).value()).isEqualTo("500");
    }

    @Test
    @DisplayName("nel tracker il tempo in testata resta com'era: le stesse classi, non la stessa carta")
    void theTrackerIsNotTouched() throws IOException {
        Cascade css = Cascade.app();
        for (String style : List.of("bento", "galassia")) {
            Cascade.Winner time = css.winner(tracker(style, "span.session-counter-time"), "font-weight", PHONE);
            assertThat(time).as(style).isNotNull();
            assertThat(time.value()).as(style + ": il peso del testo").isEqualTo("400");
            assertThat(time.selector()).as(style).doesNotContain("running-workout");
        }
    }
}
