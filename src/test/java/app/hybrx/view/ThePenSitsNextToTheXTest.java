package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La penna di una data a nove punti dalla X, come condividi nello storico (24/10, Luca, sulla pagina «Gare, eventi e
 * obiettivi»: <i>«avvicina i bottoni modifica e elimina come fatto per lo storico»</i>, e dai mock la A).
 *
 * <p>Fra le due tessere da 27 passavano 27 punti: i dieci di {@code --destructive-gap} fra i due bersagli da 44, piu' i
 * diciassette che ogni bersaglio lascia attorno alla sua tessera. La tessera e il segno della penna si spostano di
 * diciotto punti verso la X, dentro al collegamento che e' tutta la riga; i bersagli restano dove sono, e l'aria fra loro
 * pure. Sulla gara della home la penna e la X sono due pastiglie una sopra l'altra, e non si spostano.
 */
class ThePenSitsNextToTheXTest {

    private static final List<Cascade.El> PEN = Cascade.chain("html", "body", "main.app-shell", "section#gare.card",
            "ul.record-list", "li.record-tile.event-row", "a.record-open", "span.event-row-end.event-row-edit");

    private static final List<Cascade.El> HOME = Cascade.chain("html", "body", "main.app-shell", "div.next-workout",
            "ul.record-list", "li.record-tile.event-row", "a.record-open", "span.event-row-end.event-row-edit");

    @Test
    @DisplayName("la tessera e il segno della penna stanno a nove punti dalla X; il bersaglio resta dov'e'")
    void thePenIsNineFromTheX() throws IOException {
        Cascade css = Cascade.app();
        for (String part : List.of("::before", "::after")) {
            Cascade.Winner moved = css.winner(PEN, "translate", Cascade.Context.PHONE, part);
            assertThat(moved).as("la penna, %s", part).isNotNull();
            assertThat(moved.value()).as("la penna, %s", part).isEqualTo("18px 0");
            Cascade.Winner home = css.winner(HOME, "translate", Cascade.Context.PHONE, part);
            assertThat(home == null ? null : home.value()).as("la gara della home, %s", part).isIn(null, "none");
        }
        Cascade.Winner target = css.winner(PEN, "translate", Cascade.Context.PHONE);
        assertThat(target == null ? null : target.value()).as("il bersaglio").isIn(null, "none");
    }

    /**
     * Sulla regola e non sulla cascata: il margine di un {@code .btn} lo tocca anche {@code :where(.btn + p, ...)}, un
     * selettore fra fratelli che {@link Cascade} non sa valutare - e si ferma, invece di saltarlo.
     */
    @Test
    @DisplayName("«Piani di allenamento» non tocca la carta delle gare")
    void thePlansButtonHasAir() throws IOException {
        String css = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css).contains(".programme-to-plans { display: block; margin: 16px 0 14px; text-align: center; }");
    }
}
