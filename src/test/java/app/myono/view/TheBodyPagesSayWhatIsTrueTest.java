package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Le frasi delle pagine del corpo e del cibo che dicevano il falso (taglio 6, D10, 26/09).
 *
 * <p>{@code goals.intro} diceva che la home «mostra le sezioni corrispondenti» agli obiettivi: da mesi
 * gli obiettivi non accendono più niente, servono solo a dire se non se n'è scelto nessuno
 * ({@code DashboardController}, «nothingChosenYet»). E la conferma della X di un pasto parlava del
 * «piano nutrizionale di oggi»: è il diario dei pasti, e un piano nutrizionale in questa applicazione è
 * un'altra cosa - quello del nutrizionista. Una frase falsa è peggio di nessuna: chi legge ci agisce.
 */
class TheBodyPagesSayWhatIsTrueTest {

    @Test
    @DisplayName("gli obiettivi non dicono più che la home mostra le loro sezioni")
    void theGoalsDoNotPromiseSections() throws IOException {
        assertThat(bundle("messages_it.properties").getProperty("goals.intro"))
                .doesNotContainIgnoringCase("dashboard").doesNotContainIgnoringCase("sezioni");
        assertThat(bundle("messages.properties").getProperty("goals.intro"))
                .doesNotContainIgnoringCase("dashboard").doesNotContainIgnoringCase("sections");
    }

    @Test
    @DisplayName("togliere un pasto lo toglie dai pasti di oggi, non da un piano")
    void aMealIsNotAPlan() throws IOException {
        assertThat(bundle("messages_it.properties").getProperty("nutrition.entry.deleteConfirm"))
                .doesNotContain("piano").contains("pasti di oggi");
        assertThat(bundle("messages.properties").getProperty("nutrition.entry.deleteConfirm"))
                .doesNotContain("nutrition").contains("today's meals");
    }

    private static Properties bundle(String name) throws IOException {
        Properties messages = new Properties();
        try (var in = Files.newBufferedReader(Path.of("src/main/resources/" + name), StandardCharsets.UTF_8)) {
            messages.load(in);
        }
        return messages;
    }
}
