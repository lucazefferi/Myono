package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * I km del tapis roulant scritti a mano (lotto 1b dei moduli in esecuzione, 10/10): la pagina dice «non sono possibili»
 * sotto il campo prima dell'invio, con le soglie del server. Una regola in due posti, e una prova che li tiene insieme
 * (CLAUDE.md, «No duplicates»): se il server cambia una soglia e lo script no, la pagina lascerebbe partire km che il
 * server rifiuta, o fermerebbe km che il server accetta. A decidere resta il server.
 */
class TheTypedKilometresHaveTheServersLimitsTest {

    @Test
    @DisplayName("le soglie dei km a mano in run.js sono quelle di LiveWorkoutService")
    void theScriptUsesTheServersLimits() throws IOException {
        String script = Files.readString(Path.of("src/main/resources/static/js/run.js"));
        Matcher typed = Pattern.compile(
                "var TYPED = \\{ fastestRun: ([0-9.]+), fastestRide: ([0-9.]+), longest: ([0-9]+),").matcher(script);
        assertThat(typed.find()).as("le soglie in run.js").isTrue();

        assertThat(Double.parseDouble(typed.group(1))).isEqualTo(LiveWorkoutService.FASTEST_RUN_MPS);
        assertThat(Double.parseDouble(typed.group(2))).isEqualTo(LiveWorkoutService.FASTEST_RIDE_MPS);
        assertThat(Integer.parseInt(typed.group(3))).isEqualTo(LiveWorkoutService.LONGEST_DISTANCE_M);
    }

    @Test
    @DisplayName("la forma dei km in run.js sta nel limite del campo: cifre, separatore e decimali fanno TextLimits.TYPED_KM")
    void theShapeFitsTheFieldsLimit() throws IOException {
        // Due regole sullo stesso campo (scan del lotto 1b, architetto): il maxlength della pagina e la forma dello script.
        String script = Files.readString(Path.of("src/main/resources/static/js/run.js"));
        Matcher shape = Pattern.compile("var TYPED_SHAPE = /\\^\\\\d\\{1,(\\d)\\}\\(\\[\\.,\\]\\\\d\\{1,(\\d)\\}\\)\\?\\$/;")
                .matcher(script);
        assertThat(shape.find()).as("la forma in run.js").isTrue();
        assertThat(Integer.parseInt(shape.group(1)) + 1 + Integer.parseInt(shape.group(2)))
                .isEqualTo(app.myono.dto.TextLimits.TYPED_KM);
    }
}
