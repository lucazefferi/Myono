package app.koraei.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import app.koraei.service.CoachClient;
import app.koraei.service.AiCoachToolCatalog;
import app.koraei.service.CoachOperations;
import app.koraei.service.CoachTools;

/**
 * That the coach's client is actually built when a model exists.
 *
 * <p>This test exists because it did not, and the absence cost the product its headline feature.
 * The client was declared with {@code @ConditionalOnBean(ChatModel.class)} on a {@code @Bean}
 * method in an ordinary {@code @Configuration}, where that condition is evaluated before
 * auto-configuration has registered the model. It therefore never matched: with a valid API key and
 * a healthy {@code OpenAiChatModel} in the context, the coach reported itself unavailable — in
 * production, permanently, with nothing in the logs above DEBUG to say why.
 *
 * <p>Every existing test passed throughout, because they all exercised the keyless path. The only
 * thing that would have caught it is asserting the bean exists when a model does.
 */
class AiConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(AiConfig.class, StubTools.class);

    @Test
    @DisplayName("with a chat model present, the coach client is built")
    void clientIsBuiltWhenAModelExists() {
        contextRunner
                .withBean(ChatModel.class, () -> mock(ChatModel.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(CoachClient.class);
                    assertThat(context).hasSingleBean(AiCoachToolCatalog.class);
                    CoachClient coach = context.getBean(CoachClient.class);
                    assertThat(coach.isAvailable()).isTrue();
                    assertThat(coach.get()).isPresent();
                });
    }

    @Test
    @DisplayName("with no chat model, the context still starts and the coach is unavailable")
    void contextStartsWithoutAModel() {
        contextRunner.run(context -> {
            // The whole point of the graceful path: no key must never stop the application, it
            // must only stop the chat.
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(CoachClient.class);

            CoachClient coach = context.getBean(CoachClient.class);
            assertThat(coach.isAvailable()).isFalse();
            assertThat(coach.get()).isEmpty();
        });
    }

    /**
     * The real {@link CoachTools} needs half the service layer. The config test supplies a mock of
     * that implementation but wraps it in the real reviewed catalogue, because the catalogue itself
     * is now part of the production security boundary and must not be bypassed by the fixture.
     */
    @Configuration
    static class StubTools {
        @Bean
        CoachTools coachTools() {
            return mock(CoachTools.class);
        }

        @Bean
        CoachOperations coachOperations() {
            return mock(CoachOperations.class);
        }

        @Bean
        AiCoachToolCatalog coachToolCatalog(CoachTools coachTools, CoachOperations coachOperations) {
            return new AiCoachToolCatalog(coachTools, coachOperations);
        }
    }
}
