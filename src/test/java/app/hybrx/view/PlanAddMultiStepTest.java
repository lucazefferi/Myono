package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PlanAddMultiStepTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");
    private static final Path JS = Path.of("src/main/resources/static/js/app.js");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il form multi-step resta sotto gli esercizi gia' presenti")
    void theListStaysVisibleAboveTheWizard() throws IOException {
        String markup = read(BUILDER);
        int list = markup.indexOf("id=\"plan-exercise-list\"");
        int wizard = markup.indexOf("data-plan-add-multistep");

        assertThat(list).isGreaterThanOrEqualTo(0);
        assertThat(wizard).isGreaterThan(list);
        assertThat(markup)
                .contains("data-plan-add-step=\"1\"")
                .contains("data-plan-add-step=\"2\"")
                .contains("data-plan-add-step=\"3\"");
    }

    @Test
    @DisplayName("le serie sono uno scroll compatto, non un campo numerico libero")
    void setsAreAScrollPicker() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .contains("class=\"plan-add-set-wheel\" name=\"sets\" size=\"5\"")
                .doesNotContain("<input type=\"number\" name=\"sets\"");
    }

    @Test
    @DisplayName("il passo esercizio e' un nome libero, senza ricerca")
    void exerciseIsAPlainNameField() throws IOException {
        String markup = read(BUILDER);

        assertThat(markup)
                .contains("type=\"text\" name=\"name\"")
                .doesNotContain("Cerca esercizio")
                .doesNotContain("Search exercise");
    }

    @Test
    @DisplayName("lo script guida avanti e indietro e torna al primo passo dopo l'aggiunta")
    void javascriptEnhancesThePlainForm() throws IOException {
        String script = read(JS);

        assertThat(script)
                .contains("data-plan-add-next")
                .contains("data-plan-add-back")
                .contains("reportValidity")
                .contains("document.addEventListener('reset'")
                .contains("htmx:afterSwap");
    }

    @Test
    @DisplayName("il selettore serie resta piccolo e scrollabile")
    void wheelHasItsCompactStyle() throws IOException {
        String sheet = read(CSS);

        assertThat(sheet)
                .contains(".plan-add-set-wheel")
                .contains("height: 150px;")
                .contains("overflow-y: auto;");
    }
}
