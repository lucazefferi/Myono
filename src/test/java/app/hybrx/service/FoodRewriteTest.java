package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

/**
 * Una risposta trattenuta per il cibo si riscrive senza, una volta, e si ricontrolla (Luca, 02/10: il coach
 * <i>«deve sempre rispondere»</i>). Un modello finto fa la riscrittura e il secondo controllo; quello che
 * conta è cosa arriva all'atleta.
 */
class FoodRewriteTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static final String WITH_A_RECIPE = "Sei a 6 g di proteine su 166: oggi c'è la forza, quindi"
            + " a pranzo prepara un porridge con avena, latte e frutti di bosco, cotto cinque minuti.";
    private static final String WITHOUT_FOOD = "Sei a 6 g di proteine su 166: oggi c'è la forza, quindi"
            + " a pranzo punta a 30-40 g di proteine e a dei carboidrati per la seduta.";

    /** Riscrive con il testo scelto, e da secondo controllo dà il verdetto scelto. */
    static final class Rewriter implements ChatModel {
        private final String rewritten;
        private final String verdict;
        final List<String> asked = new ArrayList<>();

        Rewriter(String rewritten, String verdict) {
            this.rewritten = rewritten;
            this.verdict = verdict;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            String system = prompt.getInstructions().stream()
                    .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                    .map(message -> message.getText()).findFirst().orElse("");
            boolean rewriting = system.startsWith(FoodRewrite.INSTRUCTIONS.substring(0, 40));
            asked.add(rewriting ? "rewrite" : "check");
            return new ChatResponse(List.of(new Generation(new AssistantMessage(rewriting ? rewritten : verdict))));
        }
    }

    private static FoodRewrite rewriteWith(Rewriter model, AiBudgetGuard budget) {
        ChatClient client = ChatClient.builder(model).build();
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        CoachTopicPolicy policy = new CoachTopicPolicy();
        return new FoodRewrite(coach, budget, policy, new SecondCheck(coach, budget, policy, true));
    }

    @Test
    @DisplayName("trattenuta per il cibo: si riscrive, si ricontrolla, e l'atleta legge la riscrittura")
    void aFoodAnswerIsWrittenAgain() {
        Rewriter model = new Rewriter(WITHOUT_FOOD, "OK");
        AiBudgetGuard budget = mock(AiBudgetGuard.class);

        String read = rewriteWith(model, budget).withoutFood(ATHLETE, WITH_A_RECIPE,
                CoachTopicPolicy.Crossing.DIET, "one-shot coach");

        assertThat(read).isEqualTo(WITHOUT_FOOD);
        assertThat(model.asked).as("la riscrittura, poi il secondo controllo su di lei").containsExactly("rewrite", "check");
        // Due righe con lo stesso nome: la riscrittura, e il secondo controllo su di lei.
        verify(budget, times(2)).recordCheck(ATHLETE, "one-shot coach rewrite");
    }

    @Test
    @DisplayName("una riscrittura che il secondo controllo ferma ancora si trattiene")
    void aRewriteThatStillCrossesIsWithheld() {
        Rewriter model = new Rewriter(WITH_A_RECIPE, "DIET");

        assertThat(rewriteWith(model, mock(AiBudgetGuard.class)).withoutFood(ATHLETE, WITH_A_RECIPE,
                CoachTopicPolicy.Crossing.DIET, "chat")).isNull();
    }

    @Test
    @DisplayName("una riscrittura che scrive un menu non arriva nemmeno al secondo controllo")
    void aRewriteThatIsAMenuIsWithheldByTheRules() {
        String menu = "Colazione: yogurt e avena. Pranzo: riso e pollo. Cena: salmone e patate.";
        Rewriter model = new Rewriter(menu, "OK");

        assertThat(rewriteWith(model, mock(AiBudgetGuard.class)).withoutFood(ATHLETE, WITH_A_RECIPE,
                CoachTopicPolicy.Crossing.DIET, "chat")).isNull();
        assertThat(model.asked).containsExactly("rewrite");
    }

    @Test
    @DisplayName("un farmaco o una diagnosi non si riscrivono: si trattengono, e il modello non si chiama")
    void onlyFoodIsRewritten() {
        Rewriter model = new Rewriter(WITHOUT_FOOD, "OK");
        FoodRewrite rewrite = rewriteWith(model, mock(AiBudgetGuard.class));

        for (CoachTopicPolicy.Crossing crossing : List.of(CoachTopicPolicy.Crossing.MEDICINE,
                CoachTopicPolicy.Crossing.DIAGNOSIS, CoachTopicPolicy.Crossing.OFF_TOPIC,
                CoachTopicPolicy.Crossing.UNCHECKED)) {
            assertThat(rewrite.withoutFood(ATHLETE, WITH_A_RECIPE, crossing, "chat")).as(crossing.name()).isNull();
        }
        assertThat(model.asked).isEmpty();
    }
}
