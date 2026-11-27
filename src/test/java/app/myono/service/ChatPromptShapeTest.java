package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What one chat turn actually sends, held in place by source rather than by a mock.
 *
 * <p>Both properties here were found by capturing a real request body against a stand-in provider
 * and reading it, and neither would have shown up in the interface. That is the point of writing
 * them down: a prompt is behaviour, and the only evidence that it is right is what leaves the
 * process.
 */
class ChatPromptShapeTest {

    private static final Path CHAT_SERVICE =
            Path.of("src/main/java/app/myono/service/ChatService.java");

    private static String source() throws IOException {
        return Files.readString(CHAT_SERVICE, StandardCharsets.UTF_8);
    }

    /**
     * The capture showed the athlete's forty-two characters as {@code messages[1]} and again as
     * {@code messages[2]}.
     *
     * <p>The cause was an ordering: the question was written to the database, the history was then
     * read back <em>from</em> the database with the new row already in it, and the question was
     * appended once more as the closing user turn. Paid for twice on every message, and a model
     * that reads a repeated question as emphasis.
     *
     * <p>Asserting the order, because that is the fix. Reading the history after the insert puts it
     * straight back, and nothing visible would change.
     */
    @Test
    @DisplayName("the history is read before the question is stored, so it is not sent twice")
    void theQuestionIsSentOnce() throws IOException {
        String source = source();

        int historyRead = source.indexOf("List<Message> history = recentHistory(");
        int questionStored = source.indexOf("storeMessage(conversation, userId, ChatMessage.Role.USER");

        assertThat(historyRead).as("recentHistory should be called in ask()").isNotNegative();
        assertThat(questionStored).isNotNegative();
        assertThat(historyRead)
                .as("reading the history after the insert sends the question twice")
                .isLessThan(questionStored);
    }

    /**
     * The other half of the same capture: the prompt held the athlete's name, age, weight, height,
     * goals and nutrition targets, and nothing at all about their training. Every figure was behind
     * a tool, and the rules forbade inventing one, so generic advice was the only permitted answer.
     *
     * <p>Where the block goes is not asserted here any more. This test used to require it in the
     * system message, and that was the defect: the block carries the dates the athlete marked and
     * the titles of their sessions, which are their words. {@link TheRecentTrainingIsTheAthletesDataTest}
     * runs a turn and reads what the model receives.
     */
    @Test
    @DisplayName("the athlete's recent training is part of the prompt, not only of the tools")
    void trainingTravelsWithTheQuestion() throws IOException {
        String source = source();

        // With the day and the hour, since the chat judges a week too: a Wednesday is not a Sunday, and
        // four in the morning is not the evening. Same block as the dashboard headline reads.
        // Letta una volta per il turno (04/10): le stesse sedute vanno nel prompt e nella riga sotto la risposta
        // che dice cosa il coach ha guardato (LookedAt).
        assertThat(source).contains("DashboardSummary summary = dashboard.summaryFor(userId);")
                .contains("prompt.recentTraining(summary, now,");
        // E con le date segnate e il piano della settimana, che la chat non ha mai avuto: il blocco
        // viveva dentro il servizio della home, quindi lo leggevano i cinque riquadri e nessun altro
        // coach. Due schermate della stessa sera - "la gara di domani" sotto l'anello, "la gara di
        // domenica" in chat, con la gara segnata sette giorni dopo.
        assertThat(source)
                .as("le date segnate e il programma, alla chat come ai riquadri")
                .contains("athleteEvents.forThePrompt(userId, now.today(), now.zone())");
    }
    @Test
    @DisplayName("the latest non-expired check-up stays inside the untrusted athlete-data boundary")
    void checkInTravelsAsBoundedContext() throws IOException {
        String source = source();

        int begins = source.indexOf("--- BEGIN ATHLETE DATA ---");
        int checkIn = source.indexOf("prompt.dailyCheckIn(checkIns.recent(userId).orElse(null), now)");
        int appended = source.indexOf("+ checkInBlock");
        int ends = source.indexOf("--- END ATHLETE DATA ---");

        assertThat(checkIn).isNotNegative();
        assertThat(begins).isNotNegative().isLessThan(appended);
        assertThat(appended).isLessThan(ends);
    }


}
