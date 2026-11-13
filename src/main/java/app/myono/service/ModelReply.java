package app.myono.service;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

/**
 * Il testo di una risposta del modello, letto in un posto solo (13/11, SpotBugs NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE).
 *
 * <p>Spring AI dichiara che una risposta può arrivare senza risultato ({@code getResult()} è {@code @Nullable}), e
 * diciannove superfici leggevano la risposta a catena ({@code response.getResult().getOutput().getText()}, in ventidue punti). Una risposta vuota diventava un
 * {@code NullPointerException}, che il {@code catch} di ogni superficie trasformava già in «il servizio non risponde»:
 * il comportamento era giusto per caso, e nel registro c'era un errore che non diceva niente. Ora una risposta vuota
 * è {@link EmptyReply}, con il suo nome, e finisce nello stesso {@code catch}.
 */
public final class ModelReply {

    private ModelReply() {
    }

    /** Il modello ha risposto senza un risultato o senza un messaggio: per chi chiama è come un fornitore che non risponde. */
    public static final class EmptyReply extends IllegalStateException {
        EmptyReply() {
            super("the model answered with no result");
        }
    }

    /** Il messaggio della risposta, o {@link EmptyReply} se non c'è. */
    public static AssistantMessage output(ChatResponse response) {
        if (response == null) {
            throw new EmptyReply();
        }
        Generation result = response.getResult();
        if (result == null) {
            throw new EmptyReply();
        }
        AssistantMessage output = result.getOutput();
        if (output == null) {
            throw new EmptyReply();
        }
        return output;
    }

    /** Il testo della risposta (che può essere nullo, come prima), o {@link EmptyReply} se la risposta non ha un messaggio. */
    public static String text(ChatResponse response) {
        return output(response).getText();
    }

    /** Il testo, o null quando la risposta è vuota: per chi tratta già una risposta vuota come «niente da dire». */
    public static String textOrNull(ChatResponse response) {
        if (response == null) {
            return null;
        }
        Generation result = response.getResult();
        if (result == null) {
            return null;
        }
        AssistantMessage output = result.getOutput();
        return output == null ? null : output.getText();
    }
}
