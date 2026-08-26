package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ChatActionButtonsTest {

    private static final Path THREAD =
            Path.of("src/main/resources/templates/fragments/chat-messages.html");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/koraei/controller/ChatController.java");
    private static final Path STYLES =
            Path.of("src/main/resources/static/css/app.css");
    private static final Path ENGLISH =
            Path.of("src/main/resources/messages.properties");
    private static final Path ITALIAN =
            Path.of("src/main/resources/messages_it.properties");

    @Test
    @DisplayName("a live proposal renders two translated server-bound decision buttons")
    void pendingActionHasUnambiguousYesAndNoButtons() throws IOException {
        String thread = Files.readString(THREAD, StandardCharsets.UTF_8);

        assertThat(thread)
                .contains("th:if=\"${hasPendingAction}\"")
                .contains("class=\"chat-action-choices\"")
                .contains("th:hx-post=\"@{/chat/messages}\"")
                .contains("name=\"conversationId\"")
                .contains("name=\"message\"")
                .contains("th:value=\"#{chat.action.confirmYes}\"")
                .contains("th:value=\"#{chat.action.confirmNo}\"");
    }

    @Test
    @DisplayName("buttons appear only while this athlete conversation has a live proposal")
    void controllerUsesTheBoundPendingAction() throws IOException {
        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8);
        assertThat(controller)
                .contains("model.addAttribute(\"hasPendingAction\"")
                .contains("actionTurns.current(userId, conversationId).isPresent()");
    }

    @Test
    @DisplayName("the choices are translated and displayed as compact theme buttons")
    void choicesAreTranslatedAndStyled() throws IOException {
        String english = Files.readString(ENGLISH, StandardCharsets.UTF_8);
        String italian = Files.readString(ITALIAN, StandardCharsets.UTF_8);
        String styles = Files.readString(STYLES, StandardCharsets.UTF_8);

        assertThat(english)
                .contains("chat.action.confirmYes=Yes")
                .contains("chat.action.confirmNo=No");
        assertThat(italian)
                .contains("chat.action.confirmYes=Sì")
                .contains("chat.action.confirmNo=No");
        assertThat(styles)
                .contains(".chat-action-choices {")
                .contains(".chat-action-choices .btn {");
    }
}
