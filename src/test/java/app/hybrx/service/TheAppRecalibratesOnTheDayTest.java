package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Luca, 01/11, con «Hybrx dice» che sulla scheda del giorno dopo scriveva «non fare prove massimali [...] fai adattare il
 * test e i movimenti dolorosi»: <i>«Deve SEMPRE ricordare all'utente che il giorno della scheda sarà l'app a dirgli come
 * ricalibrare l'allenamento»</i>. La regola sta fra quelle dei commenti (COMMENT_RULES), che entrano nell'impronta del
 * prompt: cambiata, ogni commento scritto con le regole di prima si riscrive.
 */
class TheAppRecalibratesOnTheDayTest {

    @Test
    @DisplayName("le regole dei commenti dicono che il giorno della seduta la ricalibra l'app, e mai «fai adattare»")
    void theRuleIsWritten() throws IOException {
        String source = Files.readString(Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java"),
                StandardCharsets.UTF_8);
        String rules = source.substring(source.indexOf("COMMENT_RULES = \"\"\""), source.indexOf("\"\"\";",
                source.indexOf("COMMENT_RULES = \"\"\"")));
        assertThat(rules)
                .contains("A SESSION STILL TO COME IS RECALIBRATED BY THE APP, ON ITS DAY - SAY SO, EVERY TIME")
                .contains("the app itself will tell them how to recalibrate it")
                .contains("Never tell them to adapt it themselves")
                .as("con le parole della regola 4b, senza «domani»").containsPattern("\"the day of the\\s+session\"");
    }
}
