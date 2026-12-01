package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 01/11, con «Myono dice» che sulla scheda del giorno dopo scriveva «non fare prove massimali [...] fai adattare il
 * test e i movimenti dolorosi»: <i>«Deve SEMPRE ricordare all'utente che il giorno della scheda sarà l'app a dirgli come
 * ricalibrare l'allenamento»</i>. La regola sta fra quelle dei commenti (COMMENT_RULES), che entrano nell'impronta del
 * prompt: cambiata, ogni commento scritto con le regole di prima si riscrive.
 *
 * <p>Dal 01/12 la regola dice solo quello che l'app fa davvero. Luca: <i>«Comunque dice sempre che il check-up del giorno
 * proporrà le modifiche ma non è vero non lo fa mai»</i>: la regola faceva promettere «il controllo del mattino propone la
 * modifica con i suoi bottoni», e per la palestra con un dolore il mattino non propone niente (DECISIONI 2026-12-01 (2)).
 */
class TheAppRecalibratesOnTheDayTest {

    @Test
    @DisplayName("le regole dei commenti dicono solo quello che l'app fa per una seduta, mai una proposta che non arriva")
    void theRuleIsWritten() throws IOException {
        String source = Files.readString(Path.of("src/main/java/app/myono/service/DashboardCommentService.java"),
                StandardCharsets.UTF_8);
        String rules = source.substring(source.indexOf("COMMENT_RULES = \"\"\""), source.indexOf("\"\"\";",
                source.indexOf("COMMENT_RULES = \"\"\""))).replaceAll("\\s+", " ");
        assertThat(rules)
                .contains("A SESSION STILL TO COME: SAY WHAT THE APP REALLY DOES FOR IT, AND NOTHING MORE")
                .as("quello che c'è: la schermata della palestra, e la chat che prepara la modifica")
                .contains("the session's own screen offers lighter loads or an alternative")
                .contains("they ask the coach in the chat, who prepares the change for them to confirm")
                .as("e mai la promessa di una proposta che non arriva")
                .contains("NEVER promise that a check, the check-up, a morning card")
                .doesNotContain("the morning check proposes the change")
                .contains("Never tell them to adapt it themselves")
                .as("con le parole della regola 4b, senza «domani»").containsPattern("\"the day of\\s+the session\"");
    }
}
