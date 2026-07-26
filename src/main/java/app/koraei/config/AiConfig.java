package app.koraei.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import app.koraei.service.CoachTools;

/**
 * Wires the coach's model client (spec §9.2).
 *
 * <p>The bean is conditional on a chat model existing, which in practice means an API key being
 * configured. Without one the application still starts and every other feature works — the chat
 * simply reports that the coach is unavailable. That matters for local development, for tests,
 * and for the day a key is rotated badly.
 */
@Configuration
public class AiConfig {

    /**
     * Builds the client the coach talks through.
     *
     * <p>The tool catalogue is attached here, once, so no caller can accidentally offer the model
     * a different set of capabilities than the one that has been reviewed.
     */
    @Bean
    @ConditionalOnBean(ChatModel.class)
    @ConditionalOnMissingBean
    ChatClient coachChatClient(ChatModel chatModel, CoachTools coachTools) {
        return ChatClient.builder(chatModel)
                .defaultTools(coachTools)
                .build();
    }
}
