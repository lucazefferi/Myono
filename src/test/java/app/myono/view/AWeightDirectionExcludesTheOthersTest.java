package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.GoalsForm;
import app.myono.model.AthleteGoal;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Dimagrire, prendere peso e mantenere si escludono, sulla pagina e non solo nel server (28/11, Davide, sulla cattura
 * dell'ingresso con le quattro tessere accese: «prendere perdere o peso uguale escludono automaticamente le altre due»).
 * Le tre caselle portano {@code data-weight-direction}, e lo script le spegne a vicenda; la ricomposizione no.
 */
class AWeightDirectionExcludesTheOthersTest {

    @Test
    @DisplayName("le tre direzioni del peso, e nient'altro, sono segnate come direzioni")
    void theThreeDirectionsAreMarked() {
        assertThat(Arrays.stream(AthleteGoal.values()).filter(goal -> new GoalsForm.Row(goal, false).isWeightDirection()))
                .containsExactlyInAnyOrderElementsOf(AthleteGoal.weightDirections())
                .doesNotContain(AthleteGoal.BODY_RECOMPOSITION);
    }

    @Test
    @DisplayName("le due pagine scrivono il segno, e lo script lo ascolta")
    void bothPagesCarryTheMarkAndTheScriptReadsIt() throws IOException {
        String mark = "th:attr=\"data-weight-direction=${row.weightDirection} ? 'true' : null\"";
        assertThat(read("src/main/resources/templates/onboarding/goals.html")).contains(mark);
        assertThat(read("src/main/resources/templates/fragments/goal-row.html")).contains(mark);
        assertThat(read("src/main/resources/static/js/app.js"))
                .contains("picked.hasAttribute('data-weight-direction')")
                .contains("querySelectorAll('input[data-weight-direction]')");
    }

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }
}
