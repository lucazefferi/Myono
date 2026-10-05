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

/**
 * <b>Il nome di un record di palestra offre il catalogo</b> (05/10, lotto 6, §7.1 punto 4). Il modulo del record ha una
 * casella sola per il nome di palestra, Hyrox, nuoto e «altro»: il menu a tendina degli esercizi si accende solo per la
 * palestra, e lo dice l'opzione dell'area ({@code RecordArea.namesAnExercise}), non lo script. Un legame fra due file si
 * prova sui due lati: la pagina resa, e lo script che legge quegli attributi.
 */
class AGymRecordNameOffersTheCatalogueTest {

    @Test
    @DisplayName("solo l'opzione della palestra accende il catalogo, e lo script lo legge da lei")
    void onlyTheGymOptionLightsTheCatalogue() throws IOException {
        HistoryPages.Storico storico = new HistoryPages.Storico();
        String page = storico.render(storico.get("/storico/record"));

        Matcher option = Pattern.compile("<option[^>]*value=\"(\\w+)\"[^>]*>").matcher(page);
        int areas = 0;
        while (option.find()) {
            if (!option.group(0).contains("data-measure")) {
                continue;
            }
            areas++;
            assertThat(option.group(0).contains("data-catalog=\"true\"")).as(option.group(1))
                    .isEqualTo("gym".equals(option.group(1)));
        }
        assertThat(areas).as("le cinque aree").isEqualTo(5);
        assertThat(page).containsPattern("<input id=\"rec-label\"[^>]*data-record-label")
                .containsPattern("<input id=\"rec-label\"[^>]*data-catalog-suggest=");

        String script = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        assertThat(script).contains("input[data-record-label]")
                .contains("toggleAttribute('data-catalog-field', scelta.dataset.catalog === 'true')");
    }
}
