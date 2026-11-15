package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A question asked on the home page has to reach the chat with the answer.
 *
 * <p>Reported with two screenshots: the card ended with <i>"come stanno i tuoi polpacci dopo
 * l'allenamento di ieri?"</i>, the athlete typed the answer into the box underneath, and the coach
 * replied that it was a Training Coach and not a general search engine. <i>"Ho risposto alla domanda
 * in homepage e la chat ha svarionato, inoltre quando rispondi a una domanda in home deve riportare
 * la domanda originale nella chat sennò si perde la logica."</i>
 *
 * <p>One cause, two failures. The answer travelled alone, so the perimeter saw a sentence about
 * nothing and turned it away — and had it passed, the model would have been handed an answer with
 * no question, which is the same loss one step later. This pins the half that reads the question off
 * the card; {@code CoachTopicPolicyTest} pins the half that stops it being refused.
 */
class CardQuestionTest {

    private static BoxAdvice advice(String html) {
        return new BoxAdvice(html, Instant.now(), LocalDate.now(), false, 1, "facts");
    }

    /** The reported card, as it is actually stored: three paragraphs, a question at the end. */
    @Test
    @DisplayName("the closing question is the last sentence, not the whole card")
    void theQuestionIsTakenFromTheEnd() {
        BoxAdvice card = advice("""
                <p>Hai fatto un buon lavoro finora, ma la settimana non &egrave; ancora completa.</p>
                <p>Hai completato tre sessioni di forza. Domani hai in programma una corsa di 5 km.</p>
                <p>Come stanno i tuoi polpacci dopo l&#39;allenamento di ieri?</p>
                """);

        assertThat(card.closingQuestion())
                .isEqualTo("Come stanno i tuoi polpacci dopo l'allenamento di ieri?");
    }

    /**
     * La chiusura sul dolore (15/11, «Ricorda che non sono un dispositivo medico…») viene prima della domanda finale:
     * scritta in fondo, la domanda non era più l'ultima frase e la risposta sotto il riquadro arrivava senza.
     */
    @Test
    @DisplayName("with the closing on a pain before it, the question is still the last sentence")
    void theClosingSentenceComesBeforeTheQuestion() {
        BoxAdvice card = advice("<p>Fa pensare agli ischiocrurali: ghiaccio se si gonfia.</p><p>"
                + app.myono.service.CoachTopicPolicy.ITALIAN_NOT_A_MEDICAL_DEVICE
                + "</p><p>Come va oggi la coscia sinistra?</p>");

        assertThat(card.closingQuestion()).isEqualTo("Come va oggi la coscia sinistra?");
    }

    /** A card that does not ask anything hands over nothing, and the answer travels as before. */
    @Test
    @DisplayName("a card that ends on a full stop asks nothing")
    void noQuestionNoContext() {
        assertThat(advice("<p>Oggi hai corso 8,5 km. Riposa bene.</p>").closingQuestion()).isNull();
        assertThat(advice(null).closingQuestion()).isNull();
        assertThat(advice("<p>?</p>").closingQuestion())
                .as("a stray mark is not a question anybody can answer")
                .isNull();
    }

    /**
     * And the question is stored as the coach's own turn, before the answer.
     *
     * <p>Read from the source because the ordering is the whole point and no unit of
     * {@code ChatService} can see it: the question has to be written <em>before</em> the history is
     * read, or the model is handed the answer alone all the same and only the screen is fixed.
     */
    @Test
    @DisplayName("the question is written into the thread before the history is read")
    void theQuestionGoesInFirst() throws IOException {
        String source = Files.readString(
                        Path.of("src/main/java/app/myono/service/ChatService.java"),
                        StandardCharsets.UTF_8)
                .replaceAll("(?m)^\\s*//.*$", "");

        int question = source.indexOf("storeMessage(conversation, userId, ChatMessage.Role.ASSISTANT");
        int history = source.indexOf("List<Message> history = recentHistory(conversation, userId);");
        int answer = source.indexOf(
                "storeMessage(conversation, userId, ChatMessage.Role.USER, cleaned)");

        assertThat(question).as("the card's question is stored on the thread").isNotNegative();
        assertThat(question)
                .as("before the history, or the model still never sees it")
                .isLessThan(history)
                .isLessThan(answer);
    }

    /**
     * The same sentence is never written twice in a row.
     *
     * <p>Answering two cards in a row, or a reload, would otherwise put the coach's question into
     * the thread again — which reads as the coach repeating itself for no reason.
     */
    @Test
    @DisplayName("a question already on the thread is not asked again")
    void theQuestionIsNotRepeated() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/myono/service/ChatService.java"),
                        StandardCharsets.UTF_8))
                .contains("!alreadyAsked(conversation, userId, coachQuestion)");
    }
}
