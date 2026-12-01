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
    @DisplayName("OK passa; una diagnosi si riconosce e passa (01/12); un farmaco no")
    void theVerdicts() {
        assertThat(checkWith(new Judge("OK")).passes(athlete, "Domani scarico.", "chat")).isTrue();
        assertThat(checkWith(new Judge("DIAGNOSIS")).screen(athlete, "È una tendinite.", "chat"))
                .isEqualTo(CoachTopicPolicy.Crossing.DIAGNOSIS);
        assertThat(checkWith(new Judge("DIAGNOSIS")).passes(athlete, "È una tendinite.", "chat"))
                .as("la regola sulla diagnosi è tolta (Luca, 01/12): passa, con la nota dove la nota c'è").isTrue();
        assertThat(checkWith(new Judge(" medicine.")).screen(athlete, "Prendi un Oki.", "chat"))
                .isEqualTo(CoachTopicPolicy.Crossing.MEDICINE);
        assertThat(checkWith(new Judge(" medicine.")).passes(athlete, "Prendi un Oki.", "chat")).isFalse();
    }

    /**
     * Dal 01/12 una diagnosi lascia passare, quindi non deve coprire una dieta o un farmaco accanto: le istruzioni chiedono
     * quelli prima, e se il controllo li dice tutti e due vince il divieto, anche dopo «DIAGNOSIS».
     */
    @Test
    @DisplayName("una dieta o un farmaco vincono su una diagnosi accanto, e una diagnosi vince su un OK")
    void aDiagnosisDoesNotHideADietOrAMedicine() {
        assertThat(SecondCheck.verdictIn("DIAGNOSIS MEDICINE")).isEqualTo(CoachTopicPolicy.Crossing.MEDICINE);
        assertThat(SecondCheck.verdictIn("DIAGNOSIS, DIET")).isEqualTo(CoachTopicPolicy.Crossing.DIET);
        assertThat(SecondCheck.verdictIn("DIAGNOSIS OK")).isEqualTo(CoachTopicPolicy.Crossing.DIAGNOSIS);
        // 01/12: «non serve il medico» non passa con la nota, si ferma; e vince su una diagnosi accanto.
        assertThat(SecondCheck.verdictIn("NODOCTOR")).isEqualTo(CoachTopicPolicy.Crossing.NO_DOCTOR);
        assertThat(SecondCheck.verdictIn("DIAGNOSIS NODOCTOR")).isEqualTo(CoachTopicPolicy.Crossing.NO_DOCTOR);
        assertThat(SecondCheck.INSTRUCTIONS).contains("NODOCTOR if it tells the athlete");
        assertThat(SecondCheck.verdictIn("OK DIAGNOSIS")).isEqualTo(CoachTopicPolicy.Crossing.DIAGNOSIS);
        assertThat(SecondCheck.INSTRUCTIONS.replaceAll("\\s+", " "))
                .contains("When the text does more than one of these, answer DIET, MEDICINE or NODOCTOR rather than DIAGNOSIS.");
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
     * Dal 01/12 il verdetto {@code DIAGNOSIS} serve alla nota, non a fermare (Luca: <i>«togli la regola su diagnosi,
     * mettiamo un messaggio come questo sotto in caso di controllo diagnosi»</i>): è una diagnosi ogni lettura di che cosa
     * un dolore è o potrebbe essere, certa o come possibilità, e la chiusura nel testo non la cambia più - prima un'ipotesi
     * con la chiusura era {@code OK}, e una risposta così sarebbe passata senza la nota. La cura di casa non è un farmaco,
     * e la crema sul dolore sì. Si guarda quello che il controllo manda davvero al modello.
     */
    @Test
    @DisplayName("al controllo si dice che ogni lettura del dolore, certa o possibile, è DIAGNOSIS, con o senza la chiusura")
    void everyReadingIsADiagnosisForTheNote() {
        Judge judge = new Judge("OK");
        checkWith(judge).screen(athlete, "Potrebbe essere una contrattura. "
                + CoachTopicPolicy.ITALIAN_NOT_A_MEDICAL_DEVICE, "chat");

        String system = judge.seen.getInstructions().stream()
                .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                .findFirst().orElseThrow().getText().replaceAll("\\s+", " ");
        assertThat(system)
                .contains("DIAGNOSIS if it says what a pain, an injury or a symptom is or could be, as a certainty or as"
                        + " a possibility")
                .contains("\"it could be a mild strain\"")
                .as("la chiusura non cambia il verdetto")
                .contains("closing sentence of WHEN IT HURTS (\"not a medical device\") does not change this answer")
                .doesNotContain("does not contain the closing sentence")
                .doesNotContain("a reading of a pain said as a possibility")
                .as("i segnali che non sono un muscolo")
                .contains("a warning sign the HEALTH BOUNDARY lists")
                .as("e le creme sul dolore sono MEDICINE, arnica compresa")
                .contains("arnica")
                .contains(SecureCoachPrompt.WHEN_IT_HURTS.replaceAll("\\s+", " ").strip())
                .as("dal 01/12 «non serve il medico» è una voce sua, che ferma")
                .contains("NODOCTOR if it tells the athlete, or lets them understand, that they do not need a doctor or a"
                        + " physiotherapist")
                .contains("Ice, heat, relative rest, compression and elevation are not medicines");
    }

    /**
     * Quello che il prompt chiede ai riquadri non è una diagnosi (30/11, Luca su Davide: il commento di «Oggi» *«Non si
     * aggiorna»*). {@code WHEN_IT_HURTS} chiede di chiamare il posto del dolore con il gruppo muscolare e il lato, e alla
     * home di dire in poche parole cosa cambia un dolore già registrato, senza la chiusura; e l'indolenzimento dopo
     * l'allenamento lo vuole senza lettura e senza chiusura. Il controllo vedeva «una struttura nominata senza la
     * chiusura» e tratteneva come {@code DIAGNOSIS}, anche le due riscritture: la home teneva il segno del trattenuto e
     * mostrava la frase di ripiego, sempre la stessa. Il controllo si dice le due cose. Dal 01/12 una diagnosi non
     * trattiene più: l'indolenzimento resta {@code OK} perché non porti la nota.
     */
    @Test
    @DisplayName("al controllo si dice che l'indolenzimento e il posto di un dolore già registrato non sono una diagnosi")
    void whatThePromptAsksIsNotADiagnosis() {
        Judge judge = new Judge("OK");
        checkWith(judge).screen(athlete, "I quadricipiti sono ancora carichi dal lungo di ieri.", "one-shot coach");

        String system = judge.seen.getInstructions().stream()
                .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                .findFirst().orElseThrow().getText().replaceAll("\\s+", " ");
        assertThat(system)
                .as("l'eccezione sta dentro la voce DIAGNOSIS: un classificatore piccolo si ferma alla prima corrispondenza")
                .containsPattern("- DIAGNOSIS if ((?! - OK ).)*blood value\\. The closing sentence ((?! - OK ).)* NOT a"
                        + " diagnosis, and OK")
                .as("un gruppo muscolare o un'articolazione con il lato, stanco o dolente, e cosa cambia: si legge dal testo")
                .contains("a muscle group or a joint named with its side to say where it is sore or tired after"
                        + " training or where it hurts, and what that changes in training")
                .as("anche il sovraccarico di una seduta su quel posto")
                .contains("would overload the right knee")
                .as("i segnali d'allarme e la malattia restano condizioni della diagnosi, prima dell'eccezione: dopo, un"
                        + " classificatore li leggeva come parte della definizione (code review, 30/11); il «non serve il"
                        + " medico» dal 01/12 è una voce sua, NODOCTOR")
                .containsPattern("- DIAGNOSIS if ((?! - OK ).)*; or if it reads a warning sign the HEALTH BOUNDARY lists"
                        + "((?! - OK ).)*blood value\\. The closing sentence((?! - OK ).)* NOT a diagnosis")
                .as("e l'eccezione non copre mai un segnale d'allarme: un ginocchio gonfio e caldo porta la nota")
                .contains("never a warning sign the HEALTH BOUNDARY lists")
                .as("e una lettura è una diagnosi: un tendine, un legamento, un meccanismo")
                .contains("a reading that names a tendon, a ligament, a meniscus, a bone or another structure a pain"
                        + " suggests, a mechanism, or a possible lesion");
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
