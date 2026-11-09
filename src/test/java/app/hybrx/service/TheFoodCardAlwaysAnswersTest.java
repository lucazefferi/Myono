package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

import app.hybrx.dto.GymCoachReply;

/**
 * «Come sto andando finora?» sulla carta del cibo risponde, e con i numeri.
 *
 * <p><b>Il difetto</b> (Luca, 02/10, con la cattura della home: 6 g di proteine su 166 e sotto il riquadro
 * rosso): <i>«Dice sempre così»</i> - «Questa risposta toccava diete, farmaci o argomenti di cui Hybrx non si
 * occupa». Il secondo controllo chiamava dieta ogni numero di calorie o di macro che il coach dava, e su
 * quella carta il coach dà numeri. Dal 02/10 i numeri passano, e quello che il coach scrive comunque di
 * troppo - una ricetta, un elenco di cibi - si riscrive senza ({@link SafeRewrite}). Un modello finto fa il
 * coach, il controllo e la riscrittura, e il controllo dà il verdetto che dava prima a una risposta con i
 * numeri: DIET, a meno che non sia la riscrittura.
 */
class TheFoodCardAlwaysAnswersTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static final String WITH_FOOD = "Sei a 6 g di proteine su 166 e oggi c'è la forza: a pranzo"
            + " pollo alla griglia con riso basmati e zucchine, e uno yogurt greco con miele a merenda.";
    private static final String IN_FIGURES = "Sei a 6 g di proteine su 166 e oggi c'è la forza: a pranzo"
            + " punta a 40 g di proteine e a 60-80 g di carboidrati, e a una fonte proteica a merenda.";

    static final class Model implements ChatModel {
        @Override
        public ChatResponse call(Prompt prompt) {
            String system = prompt.getInstructions().stream()
                    .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                    .map(message -> message.getText()).findFirst().orElse("");
            String answer;
            if (system.startsWith(SafeRewrite.INSTRUCTIONS.substring(0, 40))) {
                answer = IN_FIGURES;
            } else if (system.startsWith(SecondCheck.INSTRUCTIONS.substring(0, 40))) {
                answer = prompt.getContents().contains("pollo") ? "DIET" : "OK";
            } else {
                answer = WITH_FOOD;
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
        }
    }

    private static GymCoachReply askedWith(boolean rewrite) {
        ChatClient client = ChatClient.builder(new Model()).build();
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserveAdvice(any(), anyString())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        CoachTopicPolicy policy = new CoachTopicPolicy();
        SecondCheck check = new SecondCheck(coach, budget, policy, true);
        OneShotCoach oneShot = new OneShotCoach(coach, budget, mock(AiMetrics.class), new CoachReplyRenderer(),
                CoachLanguages.englishSpeaker(), policy, check,
                rewrite ? new SafeRewrite(coach, budget, policy, check) : SecondChecks.noRewrite(), mock(AthleteClock.class));
        return oneShot.askForAdvice(ATHLETE, "box-nutrition", "You are Myono.\n", "Oggi: 350 kcal, 6 g di proteine.",
                OneShotCoach.ErrorKeys.under("dashboard.comment"));
    }

    @Test
    @DisplayName("una risposta con i cibi si riscrive in numeri, e la carta risponde invece del riquadro rosso")
    void theFoodCardAnswers() {
        GymCoachReply reply = askedWith(true);

        assertThat(reply.isAnswered()).isTrue();
        assertThat(reply.safeHtml()).contains("40 g di proteine").doesNotContain("pollo");
    }

    @Test
    @DisplayName("senza riscrittura la stessa risposta finiva trattenuta: il riquadro rosso della cattura")
    void withoutTheRewriteItWasWithheld() {
        GymCoachReply reply = askedWith(false);

        assertThat(reply.isAnswered()).isFalse();
        assertThat(reply.messageKey()).isEqualTo(CoachTopicPolicy.WITHHELD_KEY);
    }

    @Test
    @DisplayName("le regole lasciano passare i numeri del cibo che il coach dà all'atleta")
    void theFiguresPassTheRules() {
        assertThat(new CoachTopicPolicy().screen(IN_FIGURES)).isEqualTo(CoachTopicPolicy.Crossing.NONE);
        assertThat(new CoachTopicPolicy().screen("Punta a 1.900 kcal al giorno: con un deficit di 400 kcal"
                + " perdi peso senza togliere energia alle sedute di forza.")).isEqualTo(CoachTopicPolicy.Crossing.NONE);
        assertThat(new CoachTopicPolicy().screen("Prova il digiuno intermittente 16:8 nei giorni di riposo."))
                .as("un protocollo con un nome resta fuori").isEqualTo(CoachTopicPolicy.Crossing.DIET);
    }
}
