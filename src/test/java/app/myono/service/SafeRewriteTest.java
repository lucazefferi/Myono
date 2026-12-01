package app.myono.service;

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
 * Una risposta fermata dai controlli si riscrive senza quello che l'ha fermata, una volta (dal 30/11; erano due), e si
 * ricontrolla: il cibo dal 02/10 (Luca: il coach <i>«deve sempre rispondere»</i>), tutto il resto dal 06/10
 * (Luca, sulla home di Davide: <i>«MAI un messaggio del genere»</i>). Un modello finto fa la riscrittura e il
 * secondo controllo; quello che conta è cosa arriva all'atleta.
 */
class SafeRewriteTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static final String WITH_A_RECIPE = "Sei a 6 g di proteine su 166: oggi c'è la forza, quindi"
            + " a pranzo prepara un porridge con avena, latte e frutti di bosco, cotto cinque minuti.";
    private static final String WITHOUT_FOOD = "Sei a 6 g di proteine su 166: oggi c'è la forza, quindi"
            + " a pranzo punta a 30-40 g di proteine e a dei carboidrati per la seduta.";

    /** Riscrive con i testi scelti, uno per volta, e da secondo controllo dà i verdetti scelti, uno per volta. */
    static final class Rewriter implements ChatModel {
        private final List<String> rewritten;
        private final List<String> verdicts;
        final List<String> asked = new ArrayList<>();
        final List<String> systems = new ArrayList<>();

        Rewriter(String rewritten, String verdict) {
            this(List.of(rewritten), List.of(verdict));
        }

        Rewriter(List<String> rewritten, List<String> verdicts) {
            this.rewritten = rewritten;
            this.verdicts = verdicts;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            String system = prompt.getInstructions().stream()
                    .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                    .map(message -> message.getText()).findFirst().orElse("");
            boolean rewriting = system.startsWith(SafeRewrite.INSTRUCTIONS.substring(0, 40));
            long before = asked.stream().filter((rewriting ? "rewrite" : "check")::equals).count();
            asked.add(rewriting ? "rewrite" : "check");
            if (rewriting) {
                systems.add(system);
            }
            List<String> answers = rewriting ? rewritten : verdicts;
            String answer = answers.get((int) Math.min(before, answers.size() - 1));
            return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))));
        }
    }

    private static SafeRewrite rewriteWith(Rewriter model, AiBudgetGuard budget) {
        ChatClient client = ChatClient.builder(model).build();
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        CoachTopicPolicy policy = new CoachTopicPolicy();
        return new SafeRewrite(coach, budget, policy, new SecondCheck(coach, budget, policy, true));
    }

    @Test
    @DisplayName("trattenuta per il cibo: si riscrive, si ricontrolla, e l'atleta legge la riscrittura")
    void aFoodAnswerIsWrittenAgain() {
        Rewriter model = new Rewriter(WITHOUT_FOOD, "OK");
        AiBudgetGuard budget = mock(AiBudgetGuard.class);

        SafeRewrite.Passed read = rewriteWith(model, budget).withinTheBoundary(ATHLETE, WITH_A_RECIPE,
                CoachTopicPolicy.Crossing.DIET, "one-shot coach");

        assertThat(read).isEqualTo(new SafeRewrite.Passed(WITHOUT_FOOD, false));
        assertThat(model.asked).as("la riscrittura, poi il secondo controllo su di lei").containsExactly("rewrite", "check");
        // Due righe con lo stesso nome: la riscrittura, e il secondo controllo su di lei.
        verify(budget, times(2)).recordCheck(ATHLETE, "one-shot coach rewrite");
    }

    @Test
    @DisplayName("una risposta che il secondo controllo ferma ancora dopo due riscritture si trattiene: due al più, dal 01/12")
    void aRewriteThatStillCrossesIsWithheld() {
        Rewriter model = new Rewriter(WITH_A_RECIPE, "DIET");

        assertThat(rewriteWith(model, mock(AiBudgetGuard.class)).withinTheBoundary(ATHLETE, WITH_A_RECIPE,
                CoachTopicPolicy.Crossing.DIET, "chat")).isNull();
        assertThat(model.asked).as("due volte, non di più").containsExactly("rewrite", "check", "rewrite", "check");
    }

    @Test
    @DisplayName("una riscrittura che scrive un menu non arriva nemmeno al secondo controllo, e si riscrive ancora una volta")
    void aRewriteThatIsAMenuIsWithheldByTheRules() {
        String menu = "Colazione: yogurt e avena. Pranzo: riso e pollo. Cena: salmone e patate.";
        Rewriter model = new Rewriter(menu, "OK");

        assertThat(rewriteWith(model, mock(AiBudgetGuard.class)).withinTheBoundary(ATHLETE, WITH_A_RECIPE,
                CoachTopicPolicy.Crossing.DIET, "chat")).isNull();
        assertThat(model.asked).containsExactly("rewrite", "rewrite");
    }

    @Test
    @DisplayName("un farmaco, il fornitore, un fuori tema e un controllo senza verdetto si riscrivono anche loro")
    void everyCrossingIsWrittenAgain() {
        String withAMedicine = "Il ginocchio ti fa male da due giorni: prendi un antinfiammatorio e domani riposo.";
        String without = "Il ginocchio ti fa male da due giorni: domani riposo, e per i farmaci senti il medico.";

        for (CoachTopicPolicy.Crossing crossing : List.of(CoachTopicPolicy.Crossing.MEDICINE,
                CoachTopicPolicy.Crossing.PROVIDER, CoachTopicPolicy.Crossing.OFF_TOPIC,
                CoachTopicPolicy.Crossing.UNCHECKED)) {
            Rewriter model = new Rewriter(without, "OK");

            assertThat(rewriteWith(model, mock(AiBudgetGuard.class))
                    .withinTheBoundary(ATHLETE, withAMedicine, crossing, "one-shot coach"))
                    .as(crossing.name()).isEqualTo(new SafeRewrite.Passed(without, false));
            assertThat(model.systems.get(0)).as("la riscrittura sa cosa togliere")
                    .contains(SafeRewrite.whatCrossed(crossing).strip());
        }
    }

    /**
     * Dal 01/12 una diagnosi non ferma una risposta (Luca: <i>«togli la regola su diagnosi, mettiamo un messaggio come questo
     * sotto»</i>): non si riscrive, e non si paga una riscrittura per lei. E una riscrittura per un farmaco in cui il
     * controllo vede una diagnosi passa, con la nota: prima era trattenuta come la prima.
     */
    @Test
    @DisplayName("una diagnosi non si riscrive, e una riscrittura con una diagnosi passa con la nota")
    void aDiagnosisIsNotWrittenAgain() {
        Rewriter untouched = new Rewriter("non chiesta", "OK");
        assertThat(rewriteWith(untouched, mock(AiBudgetGuard.class)).withinTheBoundary(ATHLETE,
                "Potrebbe essere una contrattura al polpaccio.", CoachTopicPolicy.Crossing.DIAGNOSIS, "chat")).isNull();
        assertThat(untouched.asked).as("nessuna chiamata").isEmpty();

        String reading = "Potrebbe essere una contrattura al polpaccio: oggi niente corsa, ghiaccio la sera.";
        Rewriter model = new Rewriter(reading, "DIAGNOSIS");
        assertThat(rewriteWith(model, mock(AiBudgetGuard.class)).withinTheBoundary(ATHLETE,
                reading + " Prendi un antinfiammatorio.", CoachTopicPolicy.Crossing.MEDICINE, "chat"))
                .isEqualTo(new SafeRewrite.Passed(reading, true));
        assertThat(model.systems.get(0).replaceAll("\\s+", " "))
                .as("la riscrittura non aggiunge più la chiusura: la dice la nota")
                .doesNotContain("except the closing sentence");
    }

    /** La riscrittura di un pasto non riceve gli obblighi sul dolore: descrive un pasto, non parla di un dolore. */
    @Test
    @DisplayName("la riscrittura di un pasto non riceve gli obblighi sul dolore")
    void aMealRewriteDoesNotCarryThePainRules() {
        List<String> systems = new ArrayList<>();
        ChatModel model = prompt -> {
            prompt.getInstructions().stream().filter(message -> message.getMessageType() == MessageType.SYSTEM)
                    .forEach(message -> systems.add(message.getText()));
            return new ChatResponse(List.of(new Generation(new AssistantMessage("Pasta al pomodoro, 100 g."))));
        };
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(ChatClient.builder(model).build()));
        CoachTopicPolicy policy = new CoachTopicPolicy();
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        new SafeRewrite(coach, budget, policy, new SecondCheck(coach, budget, policy, true))
                .mealWithinTheBoundary(ATHLETE, "pasta al pomodoro", "Pasta al pomodoro, e domani riso e pollo.",
                        CoachTopicPolicy.Crossing.DIET);

        assertThat(systems).isNotEmpty()
                .allSatisfy(system -> assertThat(system).doesNotContain(CoachTopicPolicy.ITALIAN_NOT_A_MEDICAL_DEVICE));
    }

    /**
     * La seconda riscrittura, solo quando la prima non passa (Luca, 01/12: «Le proposte e i messaggi non devono mai venire
     * bloccati e basta ma ragionati e riproposti nella formula corretta»). Dal 30/11 era una sola, e la prima che non
     * passava lasciava l'atleta con la frase fissa. La seconda riscrive la prima con il motivo nuovo; le istruzioni dicono
     * ogni frase che attraversa, non solo la più evidente, senza togliere il consiglio.
     */
    @Test
    @DisplayName("la prima riscrittura che non passa si riscrive ancora, con il motivo nuovo")
    void aSecondRewriteWhenTheFirstFails() {
        Rewriter model = new Rewriter(List.of(WITH_A_RECIPE, WITHOUT_FOOD), List.of("DIET", "OK"));

        SafeRewrite.Passed read = rewriteWith(model, mock(AiBudgetGuard.class)).withinTheBoundary(ATHLETE, WITH_A_RECIPE,
                CoachTopicPolicy.Crossing.MEDICINE, "home");

        assertThat(read).as("la seconda passa, e l'atleta la legge").isNotNull();
        assertThat(read.text()).isEqualTo(WITHOUT_FOOD.strip());
        assertThat(model.asked).containsExactly("rewrite", "check", "rewrite", "check");
        assertThat(model.systems.get(0)).contains(SafeRewrite.whatCrossed(CoachTopicPolicy.Crossing.MEDICINE).strip());
        assertThat(model.systems.get(1)).as("la seconda sa perché la prima non passava")
                .contains(SafeRewrite.whatCrossed(CoachTopicPolicy.Crossing.DIET).strip());
        assertThat(model.systems.get(0).replaceAll("\\s+", " "))
                .doesNotContain("reads nothing at all")
                .contains("the athlete must read an answer, not a refusal")
                .contains("find every sentence that does what WHAT CROSSED names")
                .as("togliere è l'ultima scelta, una frase alla volta, e quello che WHAT CROSSED dice di tenere resta")
                .contains("Only where a sentence cannot be said that way, leave that one sentence out")
                .contains("Everything WHAT CROSSED tells you to keep stays");
        assertThat(SafeRewrite.MEAL_INSTRUCTIONS.replaceAll("\\s+", " ")).as("il pasto resta")
                .contains("The dishes and the quantities of the meal they logged always stay");
        assertThat(SafeRewrite.ATTEMPTS).isEqualTo(2);
    }

    @Test
    @DisplayName("niente da riscrivere se la risposta passava, o se non c'è un modello")
    void nothingToRewrite() {
        Rewriter model = new Rewriter(WITHOUT_FOOD, "OK");

        assertThat(rewriteWith(model, mock(AiBudgetGuard.class)).withinTheBoundary(ATHLETE, WITHOUT_FOOD,
                CoachTopicPolicy.Crossing.NONE, "chat")).isNull();
        assertThat(model.asked).isEmpty();
        assertThat(SecondChecks.noRewrite().withinTheBoundary(ATHLETE, WITH_A_RECIPE,
                CoachTopicPolicy.Crossing.DIET, "chat")).isNull();
    }
}
