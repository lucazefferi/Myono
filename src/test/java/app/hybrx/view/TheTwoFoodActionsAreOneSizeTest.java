package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * «Registra un pasto» e «Come sto andando finora?» sono alti uguali (Luca, 29/09: «questi due bottoni devono
 * essere grandi uguali»; erano 64 e 82 a 360 punti). Una misura sola, {@code --azione-cibo}, sul contenuto di
 * tutte e due, e nessuna imbottitura verticale diversa intorno. Letto sulle regole: su queste tessere ci sono
 * dei {@code :has()} che {@link Cascade} non sa valutare. La misura a schermo (64 e 64, a 360 e a 412) l'ha
 * presa il controllo col browser.
 */
class TheTwoFoodActionsAreOneSizeTest {

    private static String rule(String css, String selector) {
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{([^}]*)\\}").matcher(css);
        assertThat(m.find()).as("la regola %s", selector).isTrue();
        return m.group(1);
    }

    @Test
    @DisplayName("la stessa altezza sul contenuto delle due tessere, e zero imbottitura verticale sulla tessera del bottone")
    void oneHeightForBoth() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(rule(css, ".nutrition-actions > .meal-log > summary")).contains("min-height: var(--azione-cibo);");
        assertThat(rule(css, ".nutrition-actions .nutrition-ask button.box-ask-tile"))
                .contains("min-height: var(--azione-cibo);").contains("padding: 0;");
        assertThat(rule(css, ".nutrition-actions > .nutrition-ask")).contains("padding: 0 16px;");
        assertThat(rule(css, ".nutrition-actions > .meal-log")).contains("padding: 0 16px;");
    }

    /**
     * Luca, 14/10, con la cattura della home: «Bottone come sto andando finora color dettaglio» e «Testo "+ registra un
     * pasto" in grassetto». La tessera del coach era il nero all'80% delle cifre; ora ha la faccia di «Dettagli
     * alimentazione», che e' quella di {@code .card}: il velo dell'accento in alto a sinistra sopra al metallo, con il
     * suo fianco e la sua ombra.
     */
    @Test
    @DisplayName("«Come sto andando finora?» ha la faccia di «Dettagli alimentazione», e «Registra un pasto» e' in grassetto")
    void theCoachWearsTheDetailsFaceAndTheMealIsBold() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        String card = rule(css, ".card");
        String ask = rule(css, ".nutrition-actions > .nutrition-ask");

        assertThat(ask).contains("--solid: var(--surface);")
                .contains("box-shadow: var(--edge-lit), var(--lift-edge), var(--shadow-card);");
        assertThat(ask.replaceAll("\\s+", " "))
                .contains(background(card));
        assertThat(rule(css, ".nutrition-actions > .meal-log > summary")).contains("font-weight: 700;");
    }

    /** Lo sfondo di una regola, su una riga sola: la tessera lo deve ripetere uguale. */
    private static String background(String block) {
        Matcher m = Pattern.compile("background:([^;]*);").matcher(block);
        assertThat(m.find()).as("lo sfondo della carta").isTrue();
        return "background:" + m.group(1).replaceAll("\\s+", " ") + ";";
    }
}
