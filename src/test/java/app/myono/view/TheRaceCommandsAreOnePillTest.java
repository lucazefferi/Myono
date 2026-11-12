package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La penna e la X accanto alla gara, in home, sono la stessa pastiglia (Luca, 29/09: «omologa questi due bottoni»).
 * La X sembrava piatta e piu' piccola: il ritaglio di tre punti che rende la X piu' difficile da prendere
 * ({@code .record-erase .orb-x}) si mangiava il fianco e l'ombra di una tessera grande quanto il bottone. E la penna,
 * misurata dall'interno del bordo del collegamento, stava un punto a sinistra e uno sotto. Letto sulle regole: su
 * queste righe ci sono dei {@code :has()} che {@link Cascade} non sa valutare; le misure (72 x 36 tutte e due, lo
 * stesso filo a destra) le ha prese il controllo col browser.
 */
class TheRaceCommandsAreOnePillTest {

    private static String rule(String css, String selector) {
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(selector) + "\\s*\\{([^}]*)\\}").matcher(css);
        assertThat(m.find()).as("la regola %s", selector).isTrue();
        return m.group(1);
    }

    @Test
    @DisplayName("la X della gara in home non e' ritagliata, e la penna sta sul filo della tessera")
    void onePill() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css")).replaceAll("(?s)/\\*.*?\\*/", "");
        int clip = css.indexOf(".orb-x[data-sheet-close] { clip-path: inset(3px); }");
        int exemption = css.indexOf(".next-workout .record-tile.event-row > .record-erase .orb-x { clip-path: none; }");

        assertThat(exemption).as("l'eccezione c'e', e viene dopo la regola che ritaglia").isGreaterThan(clip).isGreaterThan(0);
        // La penna sul filo della tessera: dal 30/10 si misura dalla riga, come la X (TheRaceTilesLineUpTest lo chiede alla
        // cascata, con la X e l'altezza); qui resta la regola che la mette in cima.
        assertThat(rule(css, ".next-workout .record-tile.event-row .event-row-edit")).contains("top: 0;");
    }
}
