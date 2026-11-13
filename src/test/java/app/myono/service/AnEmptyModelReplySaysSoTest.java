package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

/**
 * Una risposta del modello senza risultato è {@link ModelReply.EmptyReply}, non un {@code NullPointerException}
 * (13/11, SpotBugs): ventidue superfici leggevano il testo a catena, e una risposta vuota finiva nel loro {@code catch}
 * come un errore senza nome. L'eccezione è un {@code IllegalStateException}, quindi lo stesso {@code catch
 * (RuntimeException)} di prima la prende: l'atleta legge la stessa frase.
 */
class AnEmptyModelReplySaysSoTest {

    private static ChatResponse answering(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    @Test
    @DisplayName("il testo, quando c'è")
    void theText() {
        assertThat(ModelReply.text(answering("ciao"))).isEqualTo("ciao");
        assertThat(ModelReply.textOrNull(answering("ciao"))).isEqualTo("ciao");
        assertThat(ModelReply.output(answering("ciao")).getText()).isEqualTo("ciao");
    }

    @Test
    @DisplayName("una risposta senza risultato è EmptyReply, che il catch di ogni superficie già prende")
    void anEmptyAnswerHasAName() {
        ChatResponse empty = new ChatResponse(List.of());
        assertThatThrownBy(() -> ModelReply.text(empty)).isInstanceOf(ModelReply.EmptyReply.class)
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> ModelReply.text(null)).isInstanceOf(ModelReply.EmptyReply.class);
        assertThatThrownBy(() -> ModelReply.output(empty)).isInstanceOf(ModelReply.EmptyReply.class);
    }

    @Test
    @DisplayName("textOrNull: una risposta vuota è null, per chi la tratta già come «niente da dire»")
    void orNull() {
        assertThat(ModelReply.textOrNull(new ChatResponse(List.of()))).isNull();
        assertThat(ModelReply.textOrNull(null)).isNull();
    }
}
