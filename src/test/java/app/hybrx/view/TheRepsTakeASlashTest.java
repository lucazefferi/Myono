package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le ripetizioni di una scheda si scrivono come sul foglio: «8/10», «3-5», «30″» (01/11). Un tester, dopo la scheda letta
 * dalle foto: <i>«prima di salvarla definitivamente, nella sezione ripetizioni da il limite di scrivere solo numeri, quindi
 * non da la possibilità di inserire "/"»</i>. Il campo era di testo e il server avrebbe salvato «8/10», ma portava
 * {@code inputmode="numeric"}: su iPhone il tastierino delle cifre, che la barra non ce l'ha. Nella scheda salvata lo
 * stesso campo aveva già la tastiera intera.
 *
 * <p>Il tracker tiene il tastierino di proposito: lì si scrive quante ripetizioni si sono fatte, un numero.
 */
class TheRepsTakeASlashTest {

    private static List<String> fields(String html, String marker) {
        Matcher tag = Pattern.compile("<input\\b[^>]*" + Pattern.quote(marker) + "[^>]*>").matcher(html);
        List<String> found = new ArrayList<>();
        while (tag.find()) {
            found.add(tag.group());
        }
        return found;
    }

    private static void takesASlash(List<String> fields) {
        assertThat(fields).isNotEmpty();
        assertThat(fields).allSatisfy(field -> assertThat(field)
                .contains("type=\"text\"")
                .as("niente tastierino: la barra non c'è").doesNotContain("inputmode=\"numeric\"")
                .doesNotContain("inputmode=\"decimal\"").doesNotContain("pattern="));
    }

    @Test
    @DisplayName("la creazione guidata e la scheda letta dalle foto: le ripetizioni con la tastiera intera")
    void theGuidedCreation() {
        takesASlash(fields(GymPages.newPage(new GymPages.Server().newPlan(null)), "data-plan-create-field=\"reps\""));
    }

    @Test
    @DisplayName("la scheda salvata: lo stesso campo")
    void theSheet() {
        takesASlash(fields(GymPages.planPage(new GymPages.Server().open(GymPages.daLeggere(), null)), ".reps\""));
    }
}
