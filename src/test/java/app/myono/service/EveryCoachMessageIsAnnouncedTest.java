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
 * Ogni messaggio del coach manda la sua notifica (27/11): i messaggi della chat nascono in {@code ChatService}, in due
 * metodi soli - {@code storeMessage} e {@code fromTheCoach} - e tutti e due chiamano {@code announce}. Un terzo posto che
 * scrivesse un messaggio del coach sarebbe un messaggio senza notifica, e niente andrebbe rosso: questa prova lo vede.
 * È un fatto del sorgente (dove nasce un messaggio), e si legge dal sorgente, senza i commenti.
 */
class EveryCoachMessageIsAnnouncedTest {

    private static final Path SOURCE = Path.of("src/main/java");

    private static String code(Path file) throws IOException {
        return Files.readString(file).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    @Test
    @DisplayName("un messaggio della chat nasce solo in storeMessage e in fromTheCoach, e tutti e due lo annunciano")
    void everyCoachMessageIsAnnounced() throws IOException {
        try (var files = Files.walk(SOURCE)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String code = code(file);
                if (!code.contains("new ChatMessage(")) {
                    continue;
                }
                assertThat(file.getFileName().toString()).as("solo ChatService scrive i messaggi della chat")
                        .isEqualTo("ChatService.java");
                Matcher created = Pattern.compile("new ChatMessage\\(").matcher(code);
                Pattern header = Pattern.compile("\\n    (?:public|private|protected)[^\\n;=]*\\(");
                while (created.find()) {
                    Matcher headers = header.matcher(code.substring(0, created.start()));
                    String last = null;
                    while (headers.find()) {
                        last = headers.group();
                    }
                    assertThat(last).as("il metodo che crea un messaggio").isNotNull()
                            .matches("(?s).*\\b(storeMessage|fromTheCoach)\\($");
                }
                // Il fromTheCoach che crea il messaggio è quello con la nota della diagnosi (01/12): gli altri gli passano il lavoro.
                for (String method : new String[] {"private ChatMessage storeMessage(", "SupportedLanguage note) {"}) {
                    int at = code.indexOf(method);
                    assertThat(at).as(method).isPositive();
                    String body = code.substring(at, code.indexOf("\n    }\n", at));
                    assertThat(body).as("%s annuncia il messaggio", method).contains("announce(");
                }
            }
        }
    }
}
