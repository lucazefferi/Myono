package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.RecordForm;
import app.myono.dto.RecordRow;
import app.myono.model.RecordMeasure;

/**
 * Tre richieste di Luca della sera del 05/10, con le catture: l'anello delle calorie sul netto, il microfono nel campo
 * del pasto, e la distanza più lunga in chilometri e centinaia di metri.
 */
class TheEveningFixesOfTheFifthTest {

    private static final Path CARD = Path.of("src/main/resources/templates/fragments/nutrition-card.html");

    @Test
    @DisplayName("la barra delle calorie misura le effettive, cioè tolte le attive")
    void theRingIsTheNet() throws Exception {
        // «Deve considerare le calorie effettive cioè sottratte le attive»: l'anello diceva 101% accanto a 2130 / 2300. Dal
        // 01/12 l'anello è la barra larga sotto il numero (il mock del box), e la regola è la stessa.
        String card = Files.readString(CARD).replaceAll("(?s)<!--.*?-->", "");
        assertThat(card).contains("bar=${nutritionBalance.netBar(nutrition.targets().kcal())}")
                .contains("gap=${nutritionBalance.gapTo(nutrition.targets().kcal())}");
    }

    @Test
    @DisplayName("il campo del pasto ha il suo microfono, che detta e non manda")
    void theMealFieldDictates() throws Exception {
        // «Manca la possibilità di inserimento vocale qua».
        String card = Files.readString(CARD);
        assertThat(card).containsPattern("(?s)<span class=\"meal-field\">.*?<button type=\"button\" class=\"meal-mic\" data-dictate hidden");
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"));
        assertThat(js).contains("button[data-dictate][hidden]").contains("(nativeVoice && nativeVoice.Recognition) || window.SpeechRecognition\n    || window.webkitSpeechRecognition");
    }

    @Test
    @DisplayName("la distanza più lunga si scrive in km e centinaia di metri, e si legge in km")
    void theLongestIsInKilometres() {
        // «Distanza più lunga due box con placeholder "km" unità e "m" in centinaia».
        assertThat(RecordForm.metresFrom("", "32", "500")).isEqualTo("32500");
        assertThat(RecordForm.metresFrom(null, "12", "")).isEqualTo("12000");
        assertThat(RecordForm.metresFrom("1500", "3", "")).as("la casella dei metri, quella del nuoto, vince").isEqualTo("1500");
        assertThat(RecordForm.metresFrom("", "dodici", null)).as("illeggibile, non dodici metri").isEqualTo("?");
        assertThat(RecordForm.metresFrom("", "", "")).isEmpty();
        assertThat(RecordForm.metresFrom("", "0", "0")).isNull();

        RecordRow longest = new RecordRow("records.longest", null, "32500 m", null, null, null,
                BigDecimal.valueOf(32500), RecordMeasure.DISTANCE);
        assertThat(longest.valueFor(Locale.ITALIAN)).isEqualTo("32,5 km");
        assertThat(longest.longestKm()).isEqualTo("32");
        assertThat(longest.longestHundreds()).isEqualTo("500");
    }
}
