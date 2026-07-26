package app.koraei.config;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Turns the AI integration off when no API key is configured.
 *
 * <p>Spring AI's OpenAI starter builds every model it knows about — chat, embeddings, images,
 * speech, transcription, moderation — and each one refuses to be created without a key. The result
 * is that a missing key stops the entire application from starting, including the parts that have
 * nothing to do with AI.
 *
 * <p>That is the opposite of the intended behaviour (spec §9.10): the coach may be unavailable,
 * but importing files and reading a dashboard must keep working. This runs before the context is
 * built and, when there is no key, disables the model auto-configuration so those beans are never
 * attempted.
 *
 * <p>It also permanently disables the model types the product does not use. Fewer beans, and no
 * chance of accidentally exposing image generation on someone's bill.
 *
 * <p>Registered through {@code META-INF/spring.factories}, which is the only way to hook in this
 * early.
 */
public class AiAutoConfigurationToggle implements EnvironmentPostProcessor {

    private static final String API_KEY_PROPERTY = "spring.ai.openai.api-key";

    /** Model types the application never uses, disabled regardless of the key. */
    private static final String[] UNUSED_MODELS = {
        "spring.ai.model.image",
        "spring.ai.model.audio.speech",
        "spring.ai.model.audio.transcription",
        "spring.ai.model.moderation",
    };

    /** Model types the coach needs, disabled only when there is no key to use them with. */
    private static final String[] COACH_MODELS = {
        "spring.ai.model.chat",
        "spring.ai.model.embedding",
    };

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> overrides = new LinkedHashMap<>();
        for (String model : UNUSED_MODELS) {
            overrides.put(model, "none");
        }

        String apiKey = environment.getProperty(API_KEY_PROPERTY, "");
        if (apiKey.isBlank()) {
            for (String model : COACH_MODELS) {
                overrides.put(model, "none");
            }
        }

        // addFirst: these must win over anything in application.properties.
        environment.getPropertySources().addFirst(new MapPropertySource("koraei-ai-toggle", overrides));
    }
}
