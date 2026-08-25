package app.koraei.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import app.koraei.service.CoachClient;
import app.koraei.service.AiCoachToolCatalog;

/**
 * Wires the coach's model client (spec §9.2).
 *
 * <p>Without an API key there is no chat model, and so no client. The application still starts and
 * every other feature works — the chat simply reports the coach unavailable. That matters for local
 * development, for tests, and for the day a key is rotated badly.
 */
@Configuration
public class AiConfig {

    /**
     * Builds the client the coach talks through.
     *
     * <p>The reviewed tool catalogue is attached here, once, so no caller can accidentally offer
     * the model a different set of capabilities. In particular the application may contain methods
     * for editing or resolving notes, but only {@link AiCoachToolCatalog} is exposed to the model.
     *
     * <p>The model arrives through an {@link ObjectProvider} rather than as a direct parameter
     * guarded by {@code @ConditionalOnBean}. That annotation is only reliable inside
     * auto-configuration classes; here it was evaluated while user configuration was being
     * processed, before Spring AI had registered the model, so it always saw nothing and this bean
     * was never created. A valid API key and a healthy {@code OpenAiChatModel} in the context still
     * produced a coach that answered "not available right now" — see {@link CoachClient}. An
     * ObjectProvider is resolved when this method runs, by which point every bean definition
     * exists, so the answer is simply correct.
     *
     * <p>Two clients over the same model: one with the tools, one without. See
     * {@link CoachClient#withoutTools()} for why a one-shot analysis should not be offered a tool
     * catalogue it can spend money exploring.
     */
    @Bean
    CoachClient coachClient(ObjectProvider<ChatModel> chatModel, AiCoachToolCatalog toolCatalog) {
        ChatModel model = chatModel.getIfAvailable();
        if (model == null) {
            return new CoachClient(null, null);
        }
        return new CoachClient(
                ChatClient.builder(model).defaultTools(toolCatalog).build(),
                ChatClient.builder(model).build());
    }
}
