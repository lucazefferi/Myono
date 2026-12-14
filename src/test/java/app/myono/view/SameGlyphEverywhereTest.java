package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La casa e la persona sono disegnate in tre posti, e il disegno è lo stesso.
 *
 * <p>Il menu laterale ha un'icona per ogni voce, e per la home e il profilo le prende dal frammento
 * delle icone. Gli stessi due glifi aprono le stesse due pagine dalla barra in basso e dalla
 * testata, dove sono scritti in linea con un tratto più spesso, perché stanno su un tasto più
 * grande. Tre copie di un tracciato sono tre copie che prima o poi divergono — la casa del menu
 * col tetto a punta e quella della barra col tetto piatto — quindi il tracciato si confronta, e
 * lo spessore del tratto no.
 */
class SameGlyphEverywhereTest {

    private static final Path ICONE = Path.of("src/main/resources/templates/fragments/icons.html");
    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");

    private static final String CASA = "<path d=\"M3 10.5 12 3l9 7.5\"/><path d=\"M5.5 9.5V20h13V9.5\"/>";
    private static final String PERSONA =
            "<circle cx=\"12\" cy=\"8\" r=\"3.4\"/><path d=\"M4.5 20a7.5 7.5 0 0 1 15 0\"/>";

    @Test
    @DisplayName("la casa e la persona del menu sono quelle della barra e della testata")
    void theSameGlyphInEveryPlace() throws IOException {
        String icone = Files.readString(ICONE, StandardCharsets.UTF_8);
        String layout = Files.readString(LAYOUT, StandardCharsets.UTF_8);

        assertThat(caso(icone, "home")).as("la casa del menu").contains(CASA);
        assertThat(caso(icone, "person")).as("la persona del menu").contains(PERSONA);
        // The top bar's person became the notifications' flame on 14/12; the bottom bar keeps the house.
        assertThat(layout).as("la casa della barra in basso").contains(CASA);
    }

    /**
     * Le due icone della barra delle azioni (02/11) stanno anche da sole, da riusare fuori dalla pagina (Luca: «ricreare in
     * svg in modo da poterle riutilizzare»): ogni tracciato del file è quello dell'icona del frammento.
     */
    @Test
    @DisplayName("il pasto e l'attività del frammento sono i due file SVG")
    void theActionIconsAreTheFiles() throws IOException {
        String icone = Files.readString(ICONE, StandardCharsets.UTF_8);
        for (String[] pair : new String[][] {{"meal", "icona-pasto.svg"}, {"add-activity", "icona-attivita.svg"}}) {
            String file = Files.readString(Path.of("docs/lavoro/mock-mobile/azioni", pair[1]), StandardCharsets.UTF_8);
            java.util.regex.Matcher d = java.util.regex.Pattern.compile("\\sd=\"([^\"]+)\"").matcher(file);
            int paths = 0;
            while (d.find()) {
                paths++;
                assertThat(caso(icone, pair[0])).as("%s: %s", pair[1], d.group(1)).contains(d.group(1));
            }
            assertThat(paths).as(pair[1]).isGreaterThan(1);
        }
    }

    private static String caso(String icone, String nome) {
        int at = icone.indexOf("th:case=\"'" + nome + "'\"");
        assertThat(at).as("l'icona " + nome + " esiste").isPositive();
        return icone.substring(at, icone.indexOf("</svg>", at));
    }
}
