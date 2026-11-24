package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.service.ExerciseCatalog;

/**
 * La citazione di RepDB (24/11): le illustrazioni degli esercizi nostri vengono da lì, e la licenza le permette nell'app,
 * anche a pagamento, con «un collegamento visibile - "Exercise data by RepDB (repdb.co)" - nella schermata delle
 * informazioni, nel README o nel piè di pagina del sito». Il README del repository privato non lo vede nessuno: sta nel
 * piè di pagina dell'app, con la frase della licenza in tutte e due le lingue. Un legame fra due file, il catalogo e il
 * guscio, provato sui due lati: con un'illustrazione nel catalogo, la citazione c'è.
 */
class TheDrawingsSayWhereTheyComeFromTest {

    @Test
    @DisplayName("con le illustrazioni di RepDB nel catalogo, il piè di pagina dice da dove vengono, con il collegamento")
    void theFooterCreditsRepDb() throws IOException {
        assertThat(new ExerciseCatalog(app.myono.TestJson.mapper()).all())
                .anyMatch(exercise -> exercise.illustration() != null);

        String layout = Files.readString(Path.of("src/main/resources/templates/layout.html"), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        int from = layout.indexOf("<footer class=\"site-footer\"");
        assertThat(from).isNotNegative();
        String footer = layout.substring(from, layout.indexOf("</footer>", from)).replaceAll("(?s)<!--.*?-->", "");
        assertThat(footer).contains("th:text=\"#{footer.exerciseData}\"")
                .containsPattern("<a href=\"https://repdb\\.co\"[^>]*th:text=\"#\\{footer\\.exerciseDataSource\\}\"");

        for (Locale language : List.of(Locale.ITALIAN, Locale.ENGLISH)) {
            ResourceBundle words = ResourceBundle.getBundle("messages", language);
            assertThat(words.getString("footer.exerciseData") + " " + words.getString("footer.exerciseDataSource"))
                    .as("la frase della licenza, in %s", language).isEqualTo("Exercise data by RepDB (repdb.co)");
        }
    }
}
