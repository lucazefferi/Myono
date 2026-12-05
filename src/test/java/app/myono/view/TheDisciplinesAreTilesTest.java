package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.OnboardingStep;

/**
 * «Cosa alleni?», il mock 42 (taglio 10, 27/09): ogni disciplina è una tessera, e sotto la tessera scelta la sua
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
            String pick = row.substring(row.indexOf("<label class=\"discipline-pick\""), row.indexOf("</label>"));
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

    /**
     * Luca, 04/12: <i>«Le tue discipline in onboarding metti le foto delle attività [...] quelle in bianco e nero, come
     * sfondi delle box, intero»</i>. Ogni tessera porta la foto della sua disciplina, la chiave delle carte della Home
     * ({@code PlannedSessionView.photoOf}), e il foglio di stile dà a ogni chiave la stessa immagine e lo stesso punto della
     * prima carta: due regole, perché quelle dell'ingresso stanno nella sua sezione, e questa prova le tiene uguali.
     */
    @Test
    @DisplayName("ogni tessera ha la foto in bianco e nero della sua disciplina, la stessa della carta della Home")
    void everyTileWearsItsPhoto() throws IOException {
        String main = LayoutPages.main(new OnboardingPages().page(OnboardingStep.SPORTS));
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        for (app.myono.model.SportType sport : app.myono.dto.DisciplineChoice.ONBOARDING_GRID) {
            String photo = app.myono.dto.PlannedSessionView.photoOf(sport);
            assertThat(main).as(sport.name()).contains("<label class=\"discipline-pick\" data-photo=\"" + photo + "\">");
            // Dal 04/12 la stessa immagine della tessera di «Nuovo piano», il modello (Luca: «uguali ovunque»): due regole,
            // tenute uguali da qui. Fino ad allora era quella della prima carta della Home.
            String key = sport.name().toLowerCase(java.util.Locale.ROOT);
            Matcher model = Pattern.compile("\\.plan-tile\\[data-sport=\"" + key + "\"\\] \\{ (background-image: [^;]*;) \\}")
                    .matcher(css);
            assertThat(model.find()).as("la tessera di «Nuovo piano» di " + key).isTrue();
            assertThat(css).as("la foto della tessera " + photo)
                    .contains(".onboarding .discipline-pick[data-photo=\"" + photo + "\"]::before { " + model.group(1) + " }");
        }
        assertThat(css).as("piena, su tutta la tessera").contains(".onboarding .discipline-pick[data-photo]::before {");
    }

    @Test
    @DisplayName("il foglio di stile: tessere in tre colonne, la carta di una non scelta nascosta")
    void theSheetHidesTheUntickedCard() throws IOException {
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(css)
                .contains(".onboarding .discipline:not(:has(.discipline-pick input:checked)) .discipline-body { display: none; }")
                .contains(".onboarding .onboarding-disciplines { display: grid; gap: 16px;");
        // Dal 28/11 tre righe da tre (Davide, sul mock del ridisegno): fino ad allora una colonna, con le carte sotto a ogni
        // tessera; ora le carte stanno sotto alla griglia, una alla volta (app.js, «Le tessere di Cosa alleni»).
        // Dal 04/12 due, come le tessere di «Nuovo piano».
        assertThat(css).as("due colonne")
                .contains(".onboarding .onboarding-disciplines { grid-template-columns: repeat(2, minmax(0, 1fr)); }");
        // I 64 punti della tessera li chiede alla cascata TheDisciplineTileIs64Test: letti da questa regola, una
        // regola scritta dopo li riportava a 40 con la prova verde (verifiche del taglio 10, C4).
    }
}
