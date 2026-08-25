package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Security boundary for indirect prompt injection.
 *
 * <p>Athlete-authored text (memories, goal details, display name) must never be concatenated into
 * the system message. System instructions outrank user messages at the provider, so putting stored
 * user text there would accidentally promote attacker-controlled data to the highest instruction
 * level. The chat must send that context as an ordinary user-context message instead.
 */
class AiPromptBoundaryTest {

    private static final Path CHAT = Path.of("src/main/java/app/koraei/service/ChatService.java");

    @Test
    @DisplayName("athlete-authored context is not concatenated into the system prompt")
    void untrustedContextStaysOutOfSystemMessage() throws IOException {
        String source = Files.readString(CHAT, StandardCharsets.UTF_8);

        int systemStart = source.indexOf(".system(");
        int messagesStart = source.indexOf(".messages(", systemStart);
        assertThat(systemStart).isGreaterThanOrEqualTo(0);
        assertThat(messagesStart).isGreaterThan(systemStart);

        String systemExpression = source.substring(systemStart, messagesStart);
        assertThat(systemExpression)
                .doesNotContain("prompt.athleteContext")
                .doesNotContain("goalsBlock")
                .doesNotContain("recalled");

        assertThat(source)
                .contains("UNTRUSTED ATHLETE CONTEXT")
                .contains("new UserMessage(untrustedContext)")
                .contains("CoachTools.USER_MESSAGE_KEY, question")
                .contains("CoachOperations.CONVERSATION_ID_KEY, conversationId");
    }
}
