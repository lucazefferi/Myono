package app.koraei.service;

import java.util.Optional;

import org.springframework.ai.chat.client.ChatClient;

/**
 * Holds the coach's model client, which may not exist.
 *
 * <p>Wrapping it is not ceremony. The client only exists when an API key is configured, and the
 * previous way of expressing that — {@code @ConditionalOnBean(ChatModel.class)} on a {@code @Bean}
 * method in an ordinary {@code @Configuration} — does not work. Spring Boot evaluates those
 * conditions while user configuration is being processed, before auto-configuration has registered
 * the model, so the condition saw nothing and the client was never created. With a valid API key
 * and a perfectly healthy {@code OpenAiChatModel} in the context, the coach still answered "not
 * available right now", forever. {@code @ConditionalOnBean} is documented as safe only inside
 * auto-configuration classes; this one was not one.
 *
 * <p>An {@link org.springframework.beans.factory.ObjectProvider} resolved at bean-creation time has
 * no such ordering problem: every definition is registered by then. The absence is now a value
 * this object carries rather than a condition on whether it exists.
 */
public final class CoachClient {

    private final ChatClient client;
    private final ChatClient toolFree;

    /**
     * @param client   the conversational client, tools attached, or {@code null} when no model is
     *                 available
     * @param toolFree the same model with no tools attached, or {@code null} for the same reason
     */
    public CoachClient(ChatClient client, ChatClient toolFree) {
        this.client = client;
        this.toolFree = toolFree;
    }

    /** The client, or empty when the application is running without an AI provider. */
    public Optional<ChatClient> get() {
        return Optional.ofNullable(client);
    }

    /**
     * The same model with the tool catalogue deliberately left off.
     *
     * <p>For one-shot analyses that have a single input and want a single answer — reading a
     * photograph of a schedule, for one. Tools are worth their cost in a conversation, where the
     * athlete may ask about anything; on a call whose entire input is already in the prompt they
     * are a way for the model to decide, unpredictably, to make several more billed round trips
     * before answering. Cheaper, faster, and one fewer thing that can go wrong mid-request.
     */
    public Optional<ChatClient> withoutTools() {
        return Optional.ofNullable(toolFree);
    }

    public boolean isAvailable() {
        return client != null;
    }
}
