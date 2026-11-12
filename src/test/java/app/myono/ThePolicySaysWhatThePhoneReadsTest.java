package app.myono;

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
 * L'informativa e la richiesta d'accesso di iOS dicono quello che il telefono legge davvero.
 *
 * <p><b>Scan S-032.</b> L'informativa prometteva «fino a 100 riepiloghi allenamento», e il plugin ne
 * legge fino a 500; la frase che iOS mostra chiedendo l'accesso nominava passi e allenamenti e non il
 * sonno, che invece si legge. L'informativa è un impegno preso con l'atleta, e la revisione
 * dell'App Store si ferma proprio su quella frase.
 *
 * <p>Il numero si prende dal plugin, non si scrive qui: il giorno che il tetto cambia nel codice,
 * questa prova dice quale testo va riallineato.
 */
class ThePolicySaysWhatThePhoneReadsTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    private static int mostWorkoutsRead() throws IOException {
        Matcher max = Pattern.compile("const val MAX_WORKOUTS = (\\d+)").matcher(read(
                "mobile/health-plugin/android/src/main/java/app/hybrx/health/HybrxHealthPlugin.kt"));
        assertThat(max.find()).as("il tetto degli allenamenti letti esiste ancora").isTrue();
        return Integer.parseInt(max.group(1));
    }

    @Test
    @DisplayName("l'informativa dice quanti allenamenti il telefono legge, in tutte e due le lingue")
    void thePolicyCountsTheWorkouts() throws IOException {
        int most = mostWorkoutsRead();

        assertThat(read("src/main/resources/templates/legal/privacy-policy-it.html"))
                .contains("fino a " + most + " riepiloghi allenamento");
        assertThat(read("src/main/resources/templates/legal/privacy-policy-en.html"))
                .contains("up to " + most + " summaries of finished workouts");
        assertThat(read("mobile/health-plugin/ios/Sources/HybrxHealth/HybrxHealthPlugin.swift"))
                .as("iOS legge lo stesso numero, piu' uno per sapere se ce n'erano altri")
                .contains("limit: " + (most + 1));
    }

    @Test
    @DisplayName("la richiesta d'accesso di iOS nomina il sonno, che si legge")
    void theIosRequestNamesTheSleep() throws IOException {
        Matcher line = Pattern.compile("NSHealthShareUsageDescription = '([^']*)'")
                .matcher(read("mobile/scripts/prepare.mjs"));
        assertThat(line.find()).isTrue();
        assertThat(line.group(1)).contains("steps").contains("slept").contains("workout");
    }
}
