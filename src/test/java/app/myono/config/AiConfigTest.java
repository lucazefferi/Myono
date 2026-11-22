package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import app.myono.service.CoachClient;
import app.myono.service.CoachLongView;
import app.myono.service.AiCoachToolCatalog;
import app.myono.service.CoachOperations;
import app.myono.service.CoachTools;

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
                    assertThat(coach.get()).isPresent();
                });
    }

    /**
     * Both clients take the medicines out of the athlete's words (scan S-104). Through the bean the
     * application builds, not through a client made in the test: the rule is only as good as the
     * line in {@code AiConfig} that attaches it.
     */
    @Test
    @DisplayName("both of the coach's clients send the athlete's words with the medicines unnamed")
    void bothClientsUnnameTheMedicines() {
        List<Prompt> sent = new ArrayList<>();
        ChatModel model = mock(ChatModel.class);
        // Il client di Spring AI 2 parte dai default del modello: un modello vero li ha sempre.
        when(model.getOptions()).thenReturn(org.springframework.ai.chat.prompt.ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenAnswer(call -> {
            sent.add(call.getArgument(0));
            return new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
        });
        contextRunner
                .withBean(ChatModel.class, () -> model)
                .run(context -> {
                    CoachClient coach = context.getBean(CoachClient.class);
                    coach.get().orElseThrow().prompt().user("prendo l'Oki").call().content();
                    coach.withoutTools().orElseThrow().prompt().user("prendo l'Oki").call().content();
                });

        assertThat(sent).hasSize(2).allSatisfy(prompt ->
                assertThat(prompt.getUserMessage().getText()).isEqualTo("prendo l'[medicine]"));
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

        /**
         * Il finto di {@code CoachOperations} eredita il suo {@code @Autowired setPlanFeatures} (22/11, lotto 6), e Spring
         * lo chiama anche su un oggetto di un metodo {@code @Bean}: senza questa, il contesto non parte.
         */
        @Bean
        app.myono.service.PlanFeatures planFeatures() {
            return app.myono.service.PlanFeatures.everything();
        }

        @Bean
        CoachLongView coachLongView() {
            return mock(CoachLongView.class);
        }

        @Bean
        AiCoachToolCatalog coachToolCatalog(CoachTools coachTools, CoachOperations coachOperations,
                CoachLongView coachLongView) {
            return new AiCoachToolCatalog(coachTools, coachOperations, coachLongView,
                    org.mockito.Mockito.mock(app.myono.service.CoachGestures.class));
        }
    }
}
