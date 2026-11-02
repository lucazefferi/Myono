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
        // E stirate alla stessa altezza (02/11): a 360 punti una delle due scritte va a capo, e l'altra la segue.
        assertThat(rule(css, ".nutrition-actions")).contains("align-items: stretch;");
    }

    /**
     * Luca, 14/10, con la cattura della home: «Bottone come sto andando finora color dettaglio» e «Testo "+ registra un
     * pasto" in grassetto». Il dettaglio e' il secondo colore di ogni tavolozza ({@code --accent-2}, il 10% del
     * 60/30/10): la tessera del coach e' piena in quello, come quella del pasto e' piena nel principale, e quello che
     * c'e' scritto dentro e' il fondo scuro della tavolozza.
     */
    @Test
    @DisplayName("«Come sto andando finora?» e' piena nel colore di dettaglio, e «Registra un pasto» non e' in grassetto")
    void theCoachIsInTheDetailColourAndTheMealIsBold() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        String ask = rule(css, ".nutrition-actions > .nutrition-ask");

        assertThat(ask).contains("--solid: var(--accent-2);").contains("background: var(--accent-2);")
                .contains("--ink: var(--bg);").contains("--accent-text: var(--bg);").contains("color: var(--bg);");
        // Il grassetto del 14/10 e' tolto il 31/10: solo i titoli lo hanno (Luca, ai mock del §50: «1 no», nemmeno i bottoni).
        assertThat(rule(css, ".nutrition-actions > .meal-log > summary")).contains("font-weight: 400;");
    }

    /**
     * Luca, 28/10, con la cattura della home cerchiata: <i>«Anche registra un pasto in minuscolo, mantieni grassetto per i
     * bottoni interagibili»</i>. «REGISTRA UN PASTO» era nel maiuscolo spaziato dei sommari, accanto a «Come sto andando
     * finora?» scritta come si scrive: due bottoni affiancati con due voci diverse. Ora la stessa: minuscolo, 15 punti, il
     * grassetto della casa (600).
     */
    @Test
    @DisplayName("«Registra un pasto» e' scritta come la domanda accanto: minuscolo, 15 punti, senza grassetto")
    void theMealIsWrittenLikeTheQuestion() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");

        assertThat(rule(css, ".nutrition-actions > .meal-log > summary"))
                .contains("text-transform: none;").contains("letter-spacing: 0;")
                .contains("font-size: 15px;").contains("font-weight: 400;");
        assertThat(rule(css, ".nutrition-actions .nutrition-ask .box-ask-title"))
                .contains("font-size: 15px;").contains("font-weight: 400;");
    }
}
