package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il bordo del riquadro «Alimentazione» della home è grigio chiaro in ogni tavolozza (05/11, Luca, con la cattura del riquadro
 * dal bordo blu: <i>«Contorno del Box nutrizione fallo grigio chiaro per tutte le palette»</i>, e poi <i>«Bordo un po' meno
 * chiaro»</i>). Era il colore di dettaglio
 * ({@code --accent-2}), che cambia con la tavolozza: ora è un gettone suo di {@code :root}, che nessuna tavolozza ridefinisce.
 * Chiesto alla cascata, sulla catena vera.
 */
class TheFoodBoxHasAGreyFrameTest {

    @Test
    @DisplayName("il bordo del riquadro «Alimentazione» è --food-frame, grigio chiaro, e nessuna tavolozza lo cambia")
    void theFrameIsGreyInEveryPalette() throws Exception {
        Cascade css = Cascade.app();
        List<Cascade.El> box = Cascade.chain("html", "body", "main.app-shell", "div#nutrition[data-on-home]",
                "section.nutrition-today");
        assertThat(css.winner(box, "border", Cascade.Context.PHONE).value()).isEqualTo("1px solid var(--food-frame)");

        String sheet = Files.readString(Path.of("src/main/resources/static/css/app.css")).replace("\r\n", "\n");
        Matcher declared = Pattern.compile("--food-frame:\\s*([^;]+);").matcher(sheet);
        assertThat(declared.find()).isTrue();
        assertThat(declared.group(1).strip()).isEqualTo("#a3a8b0");
        assertThat(declared.find()).as("dichiarato una volta sola, in :root: nessuna tavolozza lo ridefinisce").isFalse();
    }
}
