package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.OnboardingStep;

/**
 * «La tua settimana tipo», il mock 42 (taglio 10, 27/09): ogni disciplina è una tessera, e sotto la tessera scelta la sua
 * carta - sedute, km, livello.
 *
 * <p>Tre cose la tengono in piedi, e ognuna saltata la rompe senza un errore: la casella è DENTRO l'etichetta (la
 * tessera intera la spunta, e senza script funziona); la carta di una disciplina non scelta la nasconde il foglio di
 * stile, quindi i suoi campi <b>non portano vincoli del browser</b> - un campo nascosto e invalido ferma «Avanti»
 * senza una parola (critica della pagina, E1-E3); e la tessera è in una colonna, nell'ordine della tastiera
 * (T10-D23: il 3+2 del mock chiede un ordine a schermo diverso da quello del markup).
 */
class TheDisciplinesAreTilesTest {

    @Test
    @DisplayName("ogni disciplina: un'etichetta con la casella, l'icona, il nome e la spunta, e la sua carta")
    void everyDisciplineIsATile() {
        String main = LayoutPages.main(new OnboardingPages().page(OnboardingStep.SPORTS));
        Matcher tile = Pattern.compile("(?s)<li class=\"discipline\">(.*?)</li>").matcher(main);
        int tiles = 0;
        while (tile.find()) {
            tiles++;
            String row = tile.group(1);
            String pick = row.substring(row.indexOf("<label class=\"discipline-pick\">"), row.indexOf("</label>"));
            assertThat(pick).contains("type=\"checkbox\"").contains("class=\"ico")
                    .contains("class=\"discipline-pick-name\"").contains("class=\"discipline-pick-tick\"");
            String card = row.substring(row.indexOf("<div class=\"discipline-body card\">"));
            // Nessun vincolo del browser nella carta che si nasconde: solo maxlength, il resto lo guarda il server.
            Matcher input = Pattern.compile("<input[^>]*>").matcher(card);
            while (input.find()) {
                assertThat(input.group()).as("un campo nella carta che si nasconde")
                        .doesNotContain(" required").doesNotContain(" min=").doesNotContain(" max=")
                        .doesNotContain(" step=").doesNotContain(" pattern=").doesNotContain("type=\"number\"");
            }
        }
        assertThat(tiles).as("le discipline ci sono").isGreaterThanOrEqualTo(5);
    }

    @Test
    @DisplayName("il foglio di stile: tessere in una colonna, la carta di una non scelta nascosta")
    void theSheetHidesTheUntickedCard() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css)
                .contains(".onboarding .discipline:not(:has(.discipline-pick input:checked)) .discipline-body { display: none; }")
                .contains(".onboarding .onboarding-disciplines { display: grid; gap: 10px;");
        assertThat(css).as("una colonna: niente colonne della griglia sulle tessere")
                .doesNotContainPattern("\\.onboarding-disciplines[^{]*\\{[^}]*grid-template-columns");
        // I 64 punti della tessera li chiede alla cascata TheDisciplineTileIs64Test: letti da questa regola, una
        // regola scritta dopo li riportava a 40 con la prova verde (verifiche del taglio 10, C4).
    }
}
