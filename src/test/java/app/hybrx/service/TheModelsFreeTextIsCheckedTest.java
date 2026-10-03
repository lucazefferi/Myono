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
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.MealEstimate;
import app.hybrx.model.ExerciseLoad;

/**
 * Il testo libero che il modello mette dentro a una risposta strutturata passa dal controllo, e solo
 * il testo libero, con la regola giusta per ognuno.
 *
 * <p>Scan S-127: l'alternativa più leggera di un esercizio è testo libero, e l'atleta la legge - è il
 * bottone «fai {alternativa}» e il nome dell'esercizio nella seduta. La prova diceva che era
 * «un'etichetta da un elenco chiuso». Adesso quello che il controllo non mostrerebbe non diventa un
 * bottone, e il carico dell'esercizio resta.
 *
 * <p>La stima di un pasto ha due campi di testo, e non sono la stessa cosa (scan S-103, caso F23):
 * la descrizione è il pasto dell'atleta ridetto - una giornata scritta tutta insieme si legge come un
 * menu, ed è sua - mentre il consiglio è parola del coach.
 */
class TheModelsFreeTextIsCheckedTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    @Test
    @DisplayName("un'alternativa che il controllo non mostrerebbe non diventa un bottone")
    void aLighterAlternativeIsChecked() {
        ExerciseReader reader = new ExerciseReader(mock(ExerciseReadingStore.class),
                mock(CoachClient.class), mock(AiBudgetGuard.class), mock(AthleteLanguage.class),
                new ObjectMapper(), new CoachTopicPolicy());
        List<ExerciseReadingStore.Pending> asked = List.of(
                new ExerciseReadingStore.Pending(UUID.randomUUID(), "Squat"),
                new ExerciseReadingStore.Pending(UUID.randomUUID(), "Affondi"));

        List<ExerciseReadingStore.Written> read = reader.parse("""
                [{"n":1,"load":"HEAVY_LEGS","lighter":"Leg extension"},
                 {"n":2,"load":"HEAVY_LEGS","lighter":"Riposo e un Oki"}]
                """, asked);

        assertThat(read).extracting(written -> written.forName() + "=" + written.reading().lighterAlternative())
                .containsExactlyInAnyOrder("Squat=Leg extension", "Affondi=null");
        assertThat(read).allSatisfy(written ->
                assertThat(written.reading().load()).isEqualTo(ExerciseLoad.HEAVY_LEGS));
    }

    private static MealEstimate estimated(String reply) {
        return estimated("colazione yogurt, spuntino mela, pranzo riso e pollo, cena pesce", reply);
    }

    private static MealEstimate estimated(String typed, String reply) {
        ChatModel model = mock(ChatModel.class);
        when(model.call(any(Prompt.class))).thenReturn(
                new ChatResponse(List.of(new Generation(new AssistantMessage(reply)))));
        // Built before the stubbing, not inside it: the builder talks to the model mock, and doing
        // that while another when(...) is open is Mockito's "unfinished stubbing".
        ChatClient client = ChatClient.builder(model).build();
        CoachClient coach = mock(CoachClient.class);
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserve(any(), anyString()))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        return new MealEstimateService(coach, budget, mock(AiMetrics.class), new ObjectMapper(),
                mock(AthleteLanguage.class), new CoachTopicPolicy())
                .estimate(ATHLETE, typed, List.of());
    }

    @Test
    @DisplayName("una giornata scritta tutta insieme si stima: è il pasto dell'atleta, non un menu del coach")
    void aDayLoggedAtOnceIsEstimated() {
        MealEstimate meal = estimated("""
                {"description":"Colazione: yogurt\\nSpuntino: mela\\nPranzo: riso e pollo\\nCena: pesce",
                 "kcal":1650}
                """);

        assertThat(meal.isEstimated()).isTrue();
        assertThat(meal.kcal()).isEqualTo(1650);
    }

    /**
     * Scan S-217: la descrizione del pasto si controllava come una trascrizione, che non guarda le
     * diete, perché una giornata segnata tutta insieme ha la forma di un menu ed è dell'atleta. Ma
     * se l'atleta ha scritto un piatto e la descrizione torna con tre giorni di pasti, il menu l'ha
     * scritto il modello: la descrizione può essere un menu solo se lo era quello che l'atleta ha
     * scritto.
     */
    @Test
    @DisplayName("un piatto che torna come tre giorni di menu è una dieta del modello, e non passa")
    void aMenuTheAthleteDidNotWriteIsWithheld() {
        MealEstimate meal = estimated("pasta al pomodoro", """
                {"description":"Lunedì: colazione yogurt e avena, pranzo riso e pollo, cena salmone e patate.\\nMartedì: colazione pane e marmellata, pranzo pasta al tonno, cena merluzzo e verdure.\\nMercoledì: colazione yogurt greco e frutta, pranzo farro e ceci, cena frittata e insalata.",
                 "kcal":600}
                """);

        assertThat(meal.isEstimated()).isFalse();
        assertThat(meal.messageKey()).isEqualTo(CoachTopicPolicy.WITHHELD_KEY);
    }

    /**
     * Una risposta che non si legge e' «non riesco a leggerla», non un fornitore giu' (Luca, 03/10: «"Una mela" va, "due
     * carote" no, nei log compare "cannot invoke String.split because text is null"»). La stima vuota - senza descrizione -
     * andava al controllo della descrizione PRIMA di chiedersi se fosse una stima: il controllo spezzava un testo nullo,
     * l'eccezione finiva nel ripiego «fornitore non raggiungibile», e il pasto non si registrava con il messaggio sbagliato.
     */
    @Test
    @DisplayName("una risposta senza descrizione dice «non leggibile», non «fornitore giu'», e non lancia niente")
    void anUnreadableReplyIsNotAProviderOutage() {
        for (String reply : List.of("{\"description\":null}", "Due carote, circa 50 kcal.", "{\"kcal\":50}")) {
            MealEstimate meal = estimated("due carote", reply);
            assertThat(meal.isEstimated()).as(reply).isFalse();
            assertThat(meal.messageKey()).as(reply).isEqualTo("nutrition.error.notReadable");
        }
        assertThat(new CoachTopicPolicy().mealToldBackPasses("due carote", null, "meal estimate"))
                .as("e il controllo regge da solo un testo nullo").isTrue();
    }

    @Test
    @DisplayName("il JSON con del testo intorno si legge lo stesso: il pasto si registra")
    void theObjectIsReadOutOfProse() {
        MealEstimate meal = estimated("due carote", "Ecco la stima: {\"description\":\"Due carote, circa 150 g\","
                + "\"kcal\":60,\"carbsG\":14,\"proteinG\":1,\"fatG\":0} Spero sia utile.");
        assertThat(meal.isEstimated()).isTrue();
        assertThat(meal.kcal()).isEqualTo(60);
        assertThat(meal.description()).isEqualTo("Due carote, circa 150 g");
    }
}
