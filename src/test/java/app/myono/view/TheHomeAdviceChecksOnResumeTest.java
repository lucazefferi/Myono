package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Davide, 19/11: il consiglio fermo alle 23 di ieri. Tornata visibile dopo un minuto, la home rifa' la richiesta di sempre
 * del riquadro della condizione ({@code /dashboard/comment/load?auto=true}, l'indirizzo che il riquadro scrive da se').
 */
class TheHomeAdviceChecksOnResumeTest {

    @Test
    @DisplayName("al ritorno nell'app, dopo un minuto, il riquadro «Oggi» richiede il consiglio con la richiesta automatica")
    void theBoxAsksAgainOnResume() throws Exception {
        String js = Files.readString(Path.of("src/main/resources/static/js/app.js"), StandardCharsets.UTF_8);
        int at = js.indexOf("Il consiglio della carta «Oggi» si ricontrolla al ritorno nell'app");
        assertThat(at).isPositive();
        String rule = js.substring(at);

        assertThat(rule).contains("var RITORNO_MS = 60000;")
                .contains("document.getElementById('comment-load')")
                .contains("window.htmx.ajax('POST', '/dashboard/comment/load?auto=true'")
                .contains("riquadro.classList.contains('htmx-request')");
        // L'indirizzo e' quello che il riquadro scrive da se' (box-comment.html), e il riquadro ha quell'id.
        String template = Files.readString(Path.of("src/main/resources/templates/fragments/box-comment.html"),
                StandardCharsets.UTF_8);
        assertThat(template).contains("th:id=\"'comment-' + ${box.id()}\"")
                .contains("@{'/dashboard/comment/' + ${box.id()}(auto=true)}");
    }
}
