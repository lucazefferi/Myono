package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il bordo del riquadro «Alimentazione» della home è quello delle altre carte (07/11, Luca, con la cattura della Home: <i>«il
 * bordo della card alimentazione rendilo identico al bordo delle altre card»</i>). Dal 05/11 era un grigio chiaro suo,
 * {@code --food-frame} (<i>«Contorno del Box nutrizione fallo grigio chiaro per tutte le palette»</i>), e prima il colore di
 * dettaglio. Chiesto alla cascata, sulla catena vera, contro il bordo che vince su «In programma».
 */
class TheFoodBoxHasTheCardFrameTest {

    @Test
    @DisplayName("il bordo del riquadro «Alimentazione» è quello di «In programma», e il grigio suo non c'è più")
    void theFrameIsTheCardOne() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> box = Cascade.chain("html", "body", "main.app-shell", "div#nutrition[data-on-home]",
                "section.nutrition-today");
        List<Cascade.El> card = Cascade.chain("html", "body", "main.app-shell", "section#sezione-programma.card.home-section");
        assertThat(css.winner(box, "border", Cascade.Context.PHONE).value())
                .isEqualTo(css.winner(card, "border", Cascade.Context.PHONE).value());

        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        assertThat(sheet).as("il gettone del grigio è andato con lui").doesNotContain("--food-frame");
    }
}
