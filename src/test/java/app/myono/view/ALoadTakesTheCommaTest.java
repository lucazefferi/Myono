package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.SetFields;
import app.myono.dto.TextLimits;

/**
 * Il carico di una serie si scrive con la virgola, in ogni modulo che scrive una serie (26/09).
 *
 * <p>Misurato in Chromium con la pagina e il browser in italiano: «62,5» scritto con la tastiera in un
 * campo {@code type="number"} diventava 625 - la virgola non entrava, e il campo restava valido. Nel
 * tracker si salvava da solo all'uscita, sotto i 1000: un carico decuplicato in silenzio. I campi del
 * carico sono di testo, con {@code inputmode="decimal"} per la tastiera e la forma del server come
 * {@code pattern}; il server legge virgola e punto ({@code SetFields.weightKg}). Il tracker lo prova
 * {@code EveryTrackerFieldValidatesOnItsWayOutTest}; qui la scheda e la creazione guidata. Gli altri campi decimali dell'applicazione (il peso, il profilo, gli obiettivi) restano
 * numerici: sono in DA-FARE §23.
 */
class ALoadTakesTheCommaTest {

    private static List<String> loads(String html, String marker) {
        Matcher tag = Pattern.compile("<input\\b[^>]*" + Pattern.quote(marker) + "[^>]*>").matcher(html);
        List<String> found = new ArrayList<>();
        while (tag.find()) {
            found.add(tag.group());
        }
        return found;
    }

    private static void takesTheComma(List<String> fields) {
        assertThat(fields).isNotEmpty();
        assertThat(fields).allSatisfy(field -> assertThat(field)
                .contains("type=\"text\"")
                .contains("inputmode=\"decimal\"")
                .contains("pattern=\"" + SetFields.WEIGHT_PATTERN + "\"")
                .contains("maxlength=\"" + TextLimits.SET_WEIGHT + "\"")
                .containsPattern("title=\"[^\"]*virgola")
                .doesNotContain("type=\"number\"")
                .doesNotContain("step="));
    }

    /** La scheda, che dal 05/10 si modifica dove si legge: la scatola è la lettura, quindi scrive con la virgola. */
    @Test
    @DisplayName("la scheda: il carico di ogni serie è testo con la forma del server, scritto con la virgola")
    void theSheet() {
        String page = GymPages.planPage(new GymPages.Server().open(GymPages.daLeggere(), null));

        List<String> fields = loads(page, ".weightKg\"");
        takesTheComma(fields);
        assertThat(fields.stream().filter(f -> f.contains("value=\"62,5\"")))
                .as("il valore come si legge").isNotEmpty();
    }

    @Test
    @DisplayName("la creazione guidata: lo stesso campo")
    void theGuidedCreation() {
        takesTheComma(loads(GymPages.newPage(new GymPages.Server().newPlan(null)),
                "data-plan-create-field=\"weight\""));
    }
}
