package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.dto.ChatReply;
import app.myono.model.AppSection;
import app.myono.model.ChatMessage;
import app.myono.repository.ChatMessageRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;

/**
 * A meal said in chat is offered to the meal sheet by the server (21/12). The coach answered «Registra che ho mangiato
 * due banane e 50 g di proteine in polvere» with «Ho aggiunto … al riepilogo», and nothing was added: it has no way to
 * log a meal. Luca: <i>«deve mandare alla scheda alimentazione col testo chiesto dall'utente già inserito»</i>, and
 * <i>«Anche se utente scrive "ho mangiato un panino" chat deve proporgli "registro il panino nel monitor nutrizionale?"»</i>.
 */
class AMealSaidInChatIsOfferedTest {

    @Test
    @DisplayName("le frasi di un pasto mangiato danno il pasto, con le parole dell'atleta e senza il comando")
    void theMealIsReadFromTheSentence() {
        assertThat(MealMention.of("ho mangiato un panino")).contains("un panino");
        assertThat(MealMention.of("Registra che ho mangiato due banane e 50 g di proteine in polvere"))
                .contains("due banane e 50 g di proteine in polvere");
        assertThat(MealMention.of("Ho appena mangiato pasta al pomodoro nel monitor per favore"))
                .contains("pasta al pomodoro");
        assertThat(MealMention.of("registra il pasto: riso e pollo, 150 g")).contains("riso e pollo, 150 g");
        assertThat(MealMention.of("A pranzo ho preso un'insalata")).contains("un'insalata");
        assertThat(MealMention.of("I just ate two eggs and toast")).contains("two eggs and toast");
    }

    @Test
    @DisplayName("una domanda, un «non ho mangiato» o un «ho mangiato troppo» non sono un pasto da registrare")
    void aQuestionIsNotAMeal() {
        assertThat(MealMention.of("cosa ho mangiato ieri?")).isEmpty();
        assertThat(MealMention.of("ho mangiato un panino, va bene prima della corsa?")).isEmpty();
        assertThat(MealMention.of("non ho mangiato niente")).isEmpty();
        assertThat(MealMention.of("oggi ho mangiato troppo")).isEmpty();
        assertThat(MealMention.of("come mi alleno domani")).isEmpty();
        assertThat(MealMention.of("registra la corsa di ieri")).isEmpty();
    }

    @Test
    @DisplayName("il pasto detto ha la risposta del server, senza il modello: la domanda, il link a «Registra un pasto» e il segno del messaggio")
    void theServerOffersTheMeal() {
        ASpokenTurnDecidesNothingTest chat = new ASpokenTurnDecidesNothingTest();
        when(chat.renderer.toSafeHtml(any())).thenAnswer(call -> call.getArgument(0));
        ChatService service = chat.service();
        ResourceBundleMessageSource sentences = new ResourceBundleMessageSource();
        sentences.setBasename("messages");
        sentences.setDefaultEncoding("UTF-8");
        sentences.setFallbackToSystemLocale(false);
        service.setUndo(null, sentences);

        ChatReply reply = service.ask(chat.athlete, chat.conversationId, "ho mangiato un panino", List.of(), null, true,
                null, false);

        assertThat(reply.isAnswered()).isTrue();
        assertThat(chat.model.seen).as("il modello non è stato chiamato").isNull();
        ArgumentCaptor<ChatMessage> saved = ArgumentCaptor.forClass(ChatMessage.class);
        verify(chat.messages, atLeastOnce()).save(saved.capture());
        ChatMessage asked = saved.getAllValues().stream().filter(m -> m.getRole() == ChatMessage.Role.USER)
                .findFirst().orElseThrow();
        ChatMessage answer = saved.getAllValues().get(saved.getAllValues().size() - 1);
        assertThat(answer.getRole()).isEqualTo(ChatMessage.Role.ASSISTANT);
        assertThat(answer.getContent()).contains("Registro «un panino» nel monitor nutrizionale?");
        assertThat(answer.offeredSections()).containsExactly(AppSection.MEAL_LOG);
        assertThat(answer.mealFrom()).isEqualTo(asked.getId());
    }

    @Test
    @DisplayName("il foglio del pasto si riempie solo dal messaggio dello stesso atleta, nominato da una risposta del coach")
    void theSheetIsTypedOnlyForTheAthlete() {
        UUID athlete = UUID.randomUUID();
        UUID someoneElse = UUID.randomUUID();
        UUID conversation = UUID.randomUUID();
        ChatMessage asked = new ChatMessage(UUID.randomUUID(), conversation, athlete, ChatMessage.Role.USER,
                "ho mangiato un panino");
        ChatMessage reply = new ChatMessage(UUID.randomUUID(), conversation, athlete,
                ChatMessage.Role.ASSISTANT, "Registro «un panino»?");
        reply.offerSections(List.of(AppSection.MEAL_LOG));
        reply.offerMealFrom(asked.getId());
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.findByIdAndUserId(reply.getId(), athlete)).thenReturn(Optional.of(reply));
        when(messages.findByIdAndUserId(asked.getId(), athlete)).thenReturn(Optional.of(asked));
        when(messages.findByIdAndUserId(any(), org.mockito.ArgumentMatchers.eq(someoneElse))).thenReturn(Optional.empty());
        MealMention meals = new MealMention(messages);

        assertThat(meals.typedFor(athlete, reply.getId())).contains("un panino");
        assertThat(meals.typedFor(someoneElse, reply.getId())).as("un altro atleta non legge niente").isEmpty();
        assertThat(meals.typedFor(athlete, asked.getId())).as("solo una risposta del coach nomina il pasto").isEmpty();
        assertThat(meals.typedFor(athlete, null)).isEmpty();
    }
}
