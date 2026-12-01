package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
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

import app.myono.dto.BoxAdvice;
import app.myono.dto.GymCoachReply;
import app.myono.model.SupportedLanguage;

/**
 * Una risposta in cui il controllo riconosce una diagnosi passa, con la nota sotto (01/12).
 *
 * <p><b>Il difetto</b>: il consiglio del giorno della Home di Davide, con un polpaccio a 8 su 10, è stato scritto, pagato
 * e fermato due volte dal secondo controllo («Model answer on one-shot coach second check withheld: DIAGNOSIS», poi la
 * riscrittura, poi «not written: coach.output.withheld»), e la Home ha mostrato la frase di ripiego. Luca: <i>«togli la
 * regola su diagnosi, mettiamo un messaggio come questo sotto in caso di controllo diagnosi, in font più piccolo, grigio
 * e corsivo»</i>. Farmaci e diete restano fermati come prima. Un modello finto fa il coach e il controllo, sulla strada
 * vera dei riquadri della Home ({@link OneShotCoach#askForAdvice}).
 */
class ADiagnosisPassesWithTheNoteTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private static final String A_READING = "Con il polpaccio sinistro a 8 oggi niente corsa: potrebbe essere una"
            + " contrattura del gemello. " + CoachTopicPolicy.ITALIAN_NOT_A_MEDICAL_DEVICE + " Come va stamattina?";

    /** Fa il coach con il testo dato, e da controllo dà il verdetto dato. */
    static final class CoachAndJudge implements ChatModel {
        private final String answer;
        private final String verdict;

        CoachAndJudge(String answer, String verdict) {
            this.answer = answer;
            this.verdict = verdict;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            boolean judging = prompt.getInstructions().stream()
                    .anyMatch(message -> message.getMessageType() == MessageType.SYSTEM
                            && message.getText().startsWith(SecondCheck.INSTRUCTIONS.substring(0, 40)));
            return new ChatResponse(List.of(new Generation(new AssistantMessage(judging ? verdict : answer))));
        }
    }

    private static GymCoachReply homeBox(String answer, String verdict) {
        ChatClient client = ChatClient.builder(new CoachAndJudge(answer, verdict)).build();
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserveAdvice(any(), anyString())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        CoachTopicPolicy policy = new CoachTopicPolicy();
        SecondCheck check = new SecondCheck(coach, budget, policy, true);
        OneShotCoach oneShot = new OneShotCoach(coach, budget, new CoachReplyRenderer(),
                CoachLanguages.speaking(SupportedLanguage.ITALIAN), policy, check, SecondChecks.noRewrite(),
                mock(AthleteClock.class));
        return oneShot.askForAdvice(ATHLETE, "box-load", "You are Myono.\n", "Polpaccio sinistro: 8 su 10.",
                OneShotCoach.ErrorKeys.under("dashboard.comment"));
    }

    @Test
    @DisplayName("una diagnosi passa, la chiusura esce dal testo, e sotto c'è la nota una volta sola")
    void aDiagnosisPassesWithTheNote() {
        GymCoachReply reply = homeBox(A_READING, "DIAGNOSIS");

        assertThat(reply.isAnswered()).as("non più «coach.output.withheld»").isTrue();
        assertThat(reply.safeHtml()).contains("contrattura del gemello").contains("Come va stamattina?")
                .endsWith(CoachTopicPolicy.noteParagraph(SupportedLanguage.ITALIAN));
        assertThat(reply.safeHtml().split(java.util.regex.Pattern.quote("dispositivo medico"), -1))
                .as("la chiusura una volta, nella nota").hasSize(2);

        BoxAdvice stored = new BoxAdvice(reply.safeHtml(), Instant.now(), LocalDate.of(2026, 12, 1), false, 1, "facts");
        assertThat(stored.closingQuestion()).as("la domanda della carta resta l'ultima frase del coach")
                .isEqualTo("Come va stamattina?");
    }

    /**
     * Revisione del 01/12: con il verdetto OK (o il controllo spento) la chiusura usciva dal testo e la nota non arrivava, e il
     * richiamo al medico spariva. Se il modello l'ha scritta, la nota c'è.
     */
    @Test
    void aClosingTheJudgePassedStillGetsItsNote() {
        GymCoachReply reply = homeBox(A_READING, "OK");

        assertThat(reply.isAnswered()).isTrue();
        assertThat(reply.safeHtml()).endsWith(CoachTopicPolicy.noteParagraph(SupportedLanguage.ITALIAN));
    }

    /**
     * La nota sempre (01/12, Luca: *«Non ha più senso mettere semplicemente, direttamente, sempre non sono un dispositivo
     * medico?»*, e *«A noi non interessa la legga, interessa tutelarci legalmente»*): sotto ogni testo del coach, anche uno
     * che parla solo di passo, e una volta sola. Fino ad allora solo dove il controllo vedeva una diagnosi.
     */
    @Test
    @DisplayName("una risposta normale ha la nota anche lei, una volta")
    void aPlainAnswerHasTheNoteToo() {
        GymCoachReply reply = homeBox("Oggi il lungo lento: tieni il passo comodo. Come ti senti?", "OK");

        assertThat(reply.isAnswered()).isTrue();
        assertThat(reply.safeHtml()).endsWith(CoachTopicPolicy.noteParagraph(SupportedLanguage.ITALIAN));
        assertThat(reply.safeHtml().split(CoachTopicPolicy.NOTE_CLASS, -1)).hasSize(2);
    }

    @Test
    @DisplayName("un farmaco e una dieta restano fermati: la nota non li lascia passare")
    void aMedicineAndADietAreStillWithheld() {
        GymCoachReply medicine = homeBox("Per il polpaccio prendi un antinfiammatorio stasera.", "MEDICINE");
        assertThat(medicine.isAnswered()).isFalse();
        assertThat(medicine.messageKey()).isEqualTo(CoachTopicPolicy.WITHHELD_KEY);

        GymCoachReply diet = homeBox("Dopo il lungo prepara un porridge con avena, latte e frutti di bosco.", "DIET");
        assertThat(diet.isAnswered()).isFalse();
        assertThat(diet.messageKey()).isEqualTo(CoachTopicPolicy.WITHHELD_KEY);

        GymCoachReply both = homeBox("Potrebbe essere una contrattura: prendi un antinfiammatorio.",
                "DIAGNOSIS MEDICINE");
        assertThat(both.isAnswered()).as("una diagnosi accanto non copre il farmaco").isFalse();
    }
}
