package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Sulla home i pasti e le due righe stanno in «Dettagli alimentazione»</b> (Luca, 30/09: <i>«queste informazioni chiudile
 * dentro una card espandibile "dettagli alimentazione", [che] ha stesse logiche di quelle dell'allenamento previsto»</i>, con la
 * foto della padella filtrata come quelle degli sport). La carta e' fatta come «In programma · oggi»: l'occhiello, il nome, la V
 * che apre, la foto a destra. Sulla pagina del cibo quelle righe sono la pagina e restano aperte. Vista in Chromium a 390, chiusa
 * e aperta.
 */
class TheFoodDetailsFoldOnTheHomeTest {

    @Test
    @DisplayName("sulla home: una carta chiusa con i pasti di oggi nella piega; su /diet, niente carta")
    void onTheHomeOnly() throws Exception {
        String home = new HomePages().render(Map.of());
        String card = TemplatePages.element(home, "nutrition-details");
        assertThat(card).contains("data-photo=\"food\"").contains("Dettagli alimentazione").contains("2 pasti")
                .contains("<details class=\"next-planned-more\">").contains("id=\"pasti\"")
                .contains("data-sheet-open=\"settimana\"").contains("data-sheet-open=\"obiettivi\"");
        assertThat(card.substring(0, card.indexOf("<details"))).as("chiusa: i pasti stanno nella piega").doesNotContain("id=\"pasti\"");

        String diet = BodyPages.render("diet/index", new BodyPages.Diet().get(Map.of()).model());
        assertThat(diet).doesNotContain("nutrition-details").contains("id=\"pasti\"");
    }

    @Test
    @DisplayName("la foto della padella c'e', ed e' posata come quelle degli sport")
    void thePhoto() throws Exception {
        assertThat(Path.of("src/main/resources/static/img/home/alimentazione-oggi.webp")).exists();
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"), StandardCharsets.UTF_8);
        assertThat(css).contains(".week-plan[data-photo=\"food\"]::before { background-image: url('/img/home/alimentazione-oggi.webp');");
    }
}
