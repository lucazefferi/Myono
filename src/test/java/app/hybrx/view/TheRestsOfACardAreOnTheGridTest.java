package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il campo del recupero di una scheda propone la griglia delle schede (Luca, 02/11: <i>«I rest nelle schede devono sempre
 * andare a intervalli di 30 secondi, da un minimo di 60»</i> a 300): un elenco solo per pagina, da 60 a 300 ogni 30, e ogni
 * campo del recupero lo nomina - nella scheda che si legge e si modifica, e nella creazione guidata. Il legame fra il campo e
 * l'elenco si prova sui due lati, sulla pagina resa.
 */
class TheRestsOfACardAreOnTheGridTest {

    private static final List<String> GRID = List.of("60", "90", "120", "150", "180", "210", "240", "270", "300");

    private static void proposesTheGrid(String page) {
        Matcher list = Pattern.compile("<datalist id=\"recuperi\">(.*?)</datalist>", Pattern.DOTALL).matcher(page);
        assertThat(list.find()).as("l'elenco dei recuperi").isTrue();
        assertThat(Pattern.compile("value=\"(\\d+)\"").matcher(list.group(1)).results().map(found -> found.group(1)))
                .containsExactlyElementsOf(GRID);
        assertThat(list.find()).as("uno solo per pagina").isFalse();
    }

    @Test
    @DisplayName("la scheda: ogni campo del recupero propone 60, 90 … 300")
    void theCardProposesTheGrid() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.forzaA(), null));

        proposesTheGrid(page);
        List<String> rests = Pattern.compile("<input[^>]*\\.restSeconds\"[^>]*>").matcher(page).results()
                .map(java.util.regex.MatchResult::group).toList();
        assertThat(rests).isNotEmpty().allMatch(field -> field.contains("list=\"recuperi\""));
    }

    @Test
    @DisplayName("la creazione guidata: anche i recuperi delle serie scritte a mano propongono la griglia")
    void theGuidedCreationProposesTheGrid() {
        Map<String, Object> model = new GymPages.Server().newPlan("own");
        String page = GymPages.newPage(model);

        proposesTheGrid(page);
        List<String> rests = Pattern.compile("<input[^>]*data-plan-create-field=\"rest\"[^>]*>").matcher(page).results()
                .map(java.util.regex.MatchResult::group).toList();
        assertThat(rests).isNotEmpty().allMatch(field -> field.contains("list=\"recuperi\""));
    }
}
