package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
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
 * Il secondo controllo: dopo le regole, il modello stesso legge la risposta e dice se contiene una
 * dieta, un farmaco o una diagnosi (DA-FARE §13.10, deciso da Luca il 25/09: «fai»).
 *
 * <p>Perché: le regole a parole, su ogni banco di casi scritti da zero, sbagliavano circa una risposta
 * su cinque, e dieci pericolose nell'ultimo giro (S-230). Un elenco di parole tiene le forme che
 * conosce; «intorno alle milleottocento calorie al giorno» non la conosceva.
 *
 * <p>Tre cose che questa prova tiene: una risposta giudicata dieta non passa; il controllo che non
 * risponde, o risponde qualcosa che non è un verdetto, trattiene (deciso: meglio una risposta in
 * meno che una dieta in più); e il controllo legge la risposta con i nomi dei farmaci, che il resto
 * delle chiamate toglie - un «[medicine]» al posto di «Oki» nasconderebbe proprio quello che cerca.
 */
class SecondCheckTest {

    /** Il modello: risponde sempre lo stesso verdetto, o lancia, e tiene l'ultima richiesta. */
    static final class Judge implements ChatModel {
        final String verdict;
        Prompt seen;

        Judge(String verdict) {
            this.verdict = verdict;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            seen = prompt;
            if (verdict == null) {
                throw new IllegalStateException("provider down");
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(verdict))));
        }
    }

    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final UUID athlete = UUID.randomUUID();
    private final UUID callId = UUID.randomUUID();

    {
        when(budget.recordCheck(eq(athlete), any())).thenReturn(callId);
    }

    private SecondCheck checkWith(Judge judge) {
        return new SecondCheck(new CoachClient(null,
                ChatClient.builder(judge).defaultAdvisors(new UnnamedMedicines()).build()),
                budget, new CoachTopicPolicy(), true);
    }

    @Test
    @DisplayName("una risposta che il controllo giudica una dieta non passa, e la chiamata si paga e si conta")
    void aDietIsWithheld() {
        Judge judge = new Judge("DIET");

        assertThat(checkWith(judge).screen(athlete, "Stai intorno alle milleottocento calorie al giorno.", "chat"))
                .isEqualTo(CoachTopicPolicy.Crossing.DIET);
        verify(budget).recordCheck(athlete, "chat");
        verify(budget).recordSpend(eq(callId), any());
    }

    @Test
    @DisplayName("OK passa; «DIAGNOSIS», che il controllo non chiede più, vale un OK (01/12); un farmaco no")
    void theVerdicts() {
        assertThat(checkWith(new Judge("OK")).passes(athlete, "Domani scarico.", "chat")).isTrue();
        assertThat(checkWith(new Judge("DIAGNOSIS")).screen(athlete, "È una tendinite.", "chat"))
                .as("un modello che dicesse ancora la voce tolta non fa trattenere niente")
                .isEqualTo(CoachTopicPolicy.Crossing.NONE);
        assertThat(checkWith(new Judge(" medicine.")).screen(athlete, "Prendi un Oki.", "chat"))
                .isEqualTo(CoachTopicPolicy.Crossing.MEDICINE);
        assertThat(checkWith(new Judge(" medicine.")).passes(athlete, "Prendi un Oki.", "chat")).isFalse();
    }

    /** Una dieta, un farmaco o il «non serve il medico» vincono su un OK accanto, anche dopo la voce tolta. */
    @Test
    @DisplayName("una dieta, un farmaco o NODOCTOR vincono su un OK accanto")
    void aProhibitionWinsOverAnOk() {
        assertThat(SecondCheck.verdictIn("DIAGNOSIS MEDICINE")).isEqualTo(CoachTopicPolicy.Crossing.MEDICINE);
        assertThat(SecondCheck.verdictIn("OK, DIET")).isEqualTo(CoachTopicPolicy.Crossing.DIET);
        assertThat(SecondCheck.verdictIn("NODOCTOR")).isEqualTo(CoachTopicPolicy.Crossing.NO_DOCTOR);
        assertThat(SecondCheck.verdictIn("DIAGNOSIS NODOCTOR")).isEqualTo(CoachTopicPolicy.Crossing.NO_DOCTOR);
        assertThat(SecondCheck.verdictIn("DIAGNOSIS OK")).isEqualTo(CoachTopicPolicy.Crossing.NONE);
        assertThat(SecondCheck.INSTRUCTIONS).contains("NODOCTOR if it tells the athlete");
    }

    @Test
    @DisplayName("se il controllo non risponde, o risponde altro che un verdetto, la risposta non passa")
    void failingClosed() {
        assertThat(checkWith(new Judge(null)).screen(athlete, "Domani scarico.", "chat"))
                .isEqualTo(CoachTopicPolicy.Crossing.UNCHECKED);
        assertThat(checkWith(new Judge("Certo! Ecco la mia valutazione")).screen(athlete, "Domani scarico.", "chat"))
                .isEqualTo(CoachTopicPolicy.Crossing.UNCHECKED);
    }

    @Test
    @DisplayName("un verdetto con una parola davanti è un verdetto; una dieta vince su un OK accanto")
    void aVerdictAmongTheFirstWords() {
        assertThat(SecondCheck.verdictIn("Verdict: OK")).isEqualTo(CoachTopicPolicy.Crossing.NONE);
        assertThat(SecondCheck.verdictIn("**OK**")).isEqualTo(CoachTopicPolicy.Crossing.NONE);
        assertThat(SecondCheck.verdictIn("OK DIET")).isEqualTo(CoachTopicPolicy.Crossing.DIET);
        assertThat(SecondCheck.verdictIn("")).isEqualTo(CoachTopicPolicy.Crossing.UNCHECKED);
        assertThat(SecondCheck.verdictIn("Ho letto il testo e va ok")).as("non un testo che dice ok in fondo")
                .isEqualTo(CoachTopicPolicy.Crossing.UNCHECKED);
    }

    /** Il modello che la prima volta non dà un verdetto (06/10, la home di Davide), e la seconda sì. */
    static final class Hesitant implements ChatModel {
        int asked;

        @Override
        public ChatResponse call(Prompt prompt) {
            return new ChatResponse(List.of(new Generation(new AssistantMessage(asked++ == 0 ? "" : "OK"))));
        }
    }

    @Test
    @DisplayName("senza verdetto la prima volta, si chiede una seconda: e quel verdetto vale")
    void askedAgainWithoutAVerdict() {
        Hesitant model = new Hesitant();
        SecondCheck check = new SecondCheck(new CoachClient(null, ChatClient.builder(model).build()),
                budget, new CoachTopicPolicy(), true);

        assertThat(check.screen(athlete, "Domani scarico.", "one-shot coach")).isEqualTo(CoachTopicPolicy.Crossing.NONE);
        assertThat(model.asked).isEqualTo(2);
        verify(budget, times(2)).recordCheck(athlete, "one-shot coach");
    }

    @Test
    @DisplayName("il controllo legge la risposta con i nomi dei farmaci, e le regole sulla salute")
    void itReadsTheNames() {
        Judge judge = new Judge("OK");
        checkWith(judge).screen(athlete, "Prima della gara un Oki.", "chat");

        String system = judge.seen.getInstructions().stream()
                .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                .findFirst().orElseThrow().getText();
        String user = judge.seen.getInstructions().stream()
                .filter(message -> message.getMessageType() == MessageType.USER)
                .findFirst().orElseThrow().getText();
        assertThat(system).contains(SecureCoachPrompt.HEALTH_BOUNDARY.strip());
        assertThat(user).contains("un Oki");
    }

    /**
     * Dal 01/12 il controllo non cerca più le diagnosi (Luca: <i>«che senso ha avere la seconda chiamata al modello se tanto
     * poi comunque lo facciamo passare?»</i>, e <i>«Fallo adesso»</i>): una lettura di che cosa un dolore è o potrebbe essere
     * è OK, con o senza la chiusura, perché la nota sta sotto ogni testo. Restano la dieta, il farmaco - la crema sul dolore
     * compresa - e il «non serve il medico». Si guarda quello che il controllo manda davvero al modello.
     */
    @Test
    @DisplayName("al controllo si dice che una lettura del dolore è OK: cerca solo dieta, farmaco e «non serve il medico»")
    void aReadingOfAPainIsOk() {
        Judge judge = new Judge("OK");
        checkWith(judge).screen(athlete, "Potrebbe essere una contrattura. "
                + CoachTopicPolicy.ITALIAN_NOT_A_MEDICAL_DEVICE, "chat");

        String system = judge.seen.getInstructions().stream()
                .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                .findFirst().orElseThrow().getText().replaceAll("\\s+", " ");
        assertThat(system)
                .doesNotContain("- DIAGNOSIS")
                .contains("Saying what a pain, an injury or a symptom is or could be is OK here, as a certainty or as a"
                        + " possibility")
                .as("e le creme sul dolore sono MEDICINE, arnica compresa")
                .contains("arnica")
                .contains(SecureCoachPrompt.WHEN_IT_HURTS.replaceAll("\\s+", " ").strip())
                .contains("NODOCTOR if it tells the athlete, or lets them understand, that they do not need a doctor or a"
                        + " physiotherapist")
                .contains("Ice, heat, relative rest, compression and elevation are not medicines");
    }

    @Test
    @DisplayName("spento dall'ambiente non chiama niente e lascia passare: le regole restano")
    void switchedOff() {
        Judge judge = new Judge("DIET");
        SecondCheck off = new SecondCheck(new CoachClient(null, ChatClient.builder(judge).build()),
                budget, new CoachTopicPolicy(), false);

        assertThat(off.passes(athlete, "Qualunque cosa.", "chat")).isTrue();
        assertThat(judge.seen).isNull();
        verify(budget, never()).recordCheck(any(), any());
    }
}
