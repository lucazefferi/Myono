package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The notes under «Nuove osservazioni» speak to the athlete, never about them (Luca, 15/12: «deve sempre dare del Tu
 * mai in terza persona»). Every prompt that writes a note asks for the second person, and none asks for the third.
 */
class TheNotesSpeakToTheAthleteTest {

    @Test
    @DisplayName("every note writer asks for the second person and never for the third")
    void everyWriterSaysYou() throws IOException {
        for (String writer : new String[] {"SelfReportNotes", "NoteMerger", "ChatCompactionService"}) {
            String source = Files.readString(
                    Path.of("src/main/java/app/myono/service/" + writer + ".java"), StandardCharsets.UTF_8);
            assertThat(source).as(writer).contains("second person singular");
            assertThat(source.replace("never in the third person", "")
                            .replace("is in the third person", "")
                            .replace("in the third\n               person", ""))
                    .as(writer)
                    .doesNotContain("in the third person, as a standing fact");
        }
    }
}
