package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The sentence under the readiness ring: what it must not repeat, and what it must ask.
 *
 * <p>Two complaints, one cause. <i>"Le risposte e i consigli sono ancora troppo generici, spesso
 * uguali al giorno prima"</i> — and nothing was broken. A section rewritten daily, from inputs that
 * barely move between a Tuesday and a Wednesday, with the same instruction, produces the same
 * sentence: correctly. Repetition was a missing input, not a failing model. It had never been told
 * what it had already said.
 *
 * <p>And <i>"deve sempre contenere una domanda finale"</i>. There is a line to answer it directly
 * under that text, and the answer is the only route by which the coach ever learns what no watch
 * records — whether a calf still hurts, how a session actually felt. A headline that ends in a full
 * stop is a coach that never asks anything.
 *
 * <p>Read off the prompt's source. The wording of an instruction to a model is not something a
 * behavioural test can pin without spending a call per assertion on a non-deterministic answer; what
 * can be pinned, and is worth pinning, is that the instruction is still in the prompt at all. Each
 * one of these was absent once and each absence had a symptom on somebody's phone.
 */
class DailyAdviceQuestionTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/koraei/service/DashboardCommentService.java");

    @Test
    @DisplayName("the headline is told what it said yesterday, and told not to say it again")
    void itKnowsWhatItAlreadySaid() throws IOException {
        String source = read();

        assertThat(source).as("the previous text has to reach the prompt")
                .contains("WHAT YOU ALREADY TOLD THEM UNDER THIS SAME SECTION");
        assertThat(source).as("with the rule that makes it useful")
                .contains("DO NOT WRITE THAT AGAIN");
        assertThat(source)
                .as("and the way out is depth, not novelty: an invented difference is worse than a"
                        + " repetition")
                .contains("take it a layer deeper");
    }

    @Test
    @DisplayName("the headline ends with one question, and the notes decide what about")
    void itAlwaysAsksSomething() throws IOException {
        String source = read();

        assertThat(source).contains("END WITH EXACTLY ONE QUESTION");
        assertThat(source)
                .as("an open note about a complaint outranks everything else: only the athlete"
                        + " knows whether it still holds")
                .contains("WHAT TO ASK ABOUT");
        assertThat(source)
                .as("and with nothing open, the day still opens with a check-in")
                // Spezzata a meta' dalla concatenazione nel sorgente: cerco il pezzo che sta
                // tutto su una riga, non la frase intera.
                .contains("changed since yesterday that bears on their training");
    }

    @Test
    @DisplayName("notes carry their age, because the question depends on it")
    void notesCarryTheirAge() throws IOException {
        String source = read();

        assertThat(source).as("days, computed here rather than left to the model's arithmetic")
                .contains("days ago");
        assertThat(source).as("and the timelines that say when a note is worth asking about")
                .contains("four to six weeks");
    }

    /** Not only rest and recovery: the other half of coaching is what to do and how. */
    @Test
    @DisplayName("the headline is asked to judge the training, not only the recovery")
    void itJudgesTheTrainingItself() throws IOException {
        assertThat(read())
                .as("it kept saying only when to stop")
                .contains("AND NOT ONLY REST AND RECOVERY");
    }

    private static String read() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }
}
