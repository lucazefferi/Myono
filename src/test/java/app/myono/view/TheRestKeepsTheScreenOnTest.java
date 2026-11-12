package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Durante la scheda in esecuzione lo schermo resta acceso</b> (02/11, Luca, con la cattura della scheda: <i>«Durante il
 * riposo l'app non deve mai andare in standby e il telefono non deve calare luminosità e bloccarsi autonomamente»</i>, poi
 * <i>«deve rimanere acceso sempre durante la scheda di esecuzione, non solo nel riposo»</i>). Finche' la pagina ha la testata
 * di una seduta che corre, per la strada di casa ({@code myonoSchermoAcceso}: nell'app il pezzo nativo, nel browser il Wake
 * Lock); non la carta «in corso» della home, che porta lo stesso segno ma non e' la scheda.
 */
class TheRestKeepsTheScreenOnTest {

    private static final String RUNNING = ".session-top .session-counter[data-session-running]";

    @Test
    @DisplayName("lo script tiene acceso lo schermo finché c'è la testata di una seduta che corre, e lo richiede tornando")
    void theRunningWorkoutHoldsTheScreen() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        int at = code.indexOf("document.querySelector('" + RUNNING + "')");
        assertThat(at).as("il segno della scheda che corre").isPositive();
        String module = code.substring(code.lastIndexOf("(function ()", at), code.indexOf("})();", at));
        assertThat(module).contains("window.myonoSchermoAcceso(corre);")
                .contains("document.body.addEventListener('htmx:afterSwap', guarda);")
                .contains("window.myonoPagina.quando(guarda);")
                .contains("window.myonoSchermoAcceso(true);");
    }

    @Test
    @DisplayName("il segno lo porta la testata del tracker e non la carta «in corso» della home")
    void theSignIsTheTrackersHead() throws Exception {
        String tracker = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/templates/fragments/workout-tracker.html")).replaceAll("(?s)<!--.*?-->", "");
        int top = tracker.indexOf("<div class=\"card session-top\"");
        assertThat(top).isPositive();
        assertThat(tracker.indexOf("data-session-running=", top)).isGreaterThan(top);
        String card = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/templates/fragments/running-workout.html")).replaceAll("(?s)<!--.*?-->", "");
        assertThat(card).doesNotContain("session-top");
    }
}
