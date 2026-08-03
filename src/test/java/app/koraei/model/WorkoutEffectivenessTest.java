package app.koraei.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Reading one word out of a model's answer.
 *
 * <p>Worth its own test because it is the only place the coach's output turns into something the
 * application acts on. Everywhere else a reply is text to show; here it is a value to store, so the
 * question "what if it says something else" has a real answer instead of a null pointer.
 */
class WorkoutEffectivenessTest {

    @ParameterizedTest
    @CsvSource({
        "GOOD, GOOD",
        "good, GOOD",
        // The prompt is English and the instruction wrapped around it tells the model to answer in
        // the athlete's language, so the Italian word is an entirely likely reply to the same
        // question. Dropping it would throw away a grade the coach did give.
        "BUONA, GOOD",
        "Ottima, EXCELLENT",
        "SCARSA, POOR",
        "discreta, FAIR",
        "MEDIA, AVERAGE",
        // A model asked for one word usually gives one word and sometimes gives a sentence.
        "'The session was GOOD.', GOOD",
    })
    @DisplayName("the grade is read whichever of the two languages it comes back in")
    void theGradeIsRead(String answer, WorkoutEffectiveness expected) {
        assertThat(WorkoutEffectiveness.readFrom(answer)).contains(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "''",
        "'I cannot grade this session.'",
        // Not "media" inside another word. A substring search would grade a session on a
        // coincidence of spelling, and a wrong grade is worse than none.
        "'Mediamente hai tenuto bene'",
        // Two grades is no grade: which one is meant depends on words this cannot read, and taking
        // the first would take the negated one.
        "'Not POOR, more like GOOD'",
    })
    @DisplayName("anything that is not exactly one grade is no grade")
    void anythingElseIsNoGrade(String answer) {
        assertThat(WorkoutEffectiveness.readFrom(answer)).isEmpty();
    }

    @Test
    @DisplayName("a null answer is handled like any other non-answer")
    void nullIsEmpty() {
        assertThat(WorkoutEffectiveness.readFrom(null)).isEmpty();
    }

    @Test
    @DisplayName("the ladder in the prompt is the ladder in the enum, in the athlete's order")
    void theLadderCannotDriftFromTheEnum() {
        // The prompt lists the words the model may answer with. Written out by hand it would be a
        // second copy of the enum, and a step added here would leave the model unable to say it.
        assertThat(WorkoutEffectiveness.ladder())
                .isEqualTo("POOR, FAIR, AVERAGE, GOOD, EXCELLENT");
        assertThat(WorkoutEffectiveness.values())
                .as("scarsa, discreta, media, buona, ottima - the athlete's own order")
                .containsExactly(WorkoutEffectiveness.POOR, WorkoutEffectiveness.FAIR,
                        WorkoutEffectiveness.AVERAGE, WorkoutEffectiveness.GOOD,
                        WorkoutEffectiveness.EXCELLENT);
    }

    @Test
    @DisplayName("every step has a message key, and it is the one the card asks for")
    void everyStepNamesItsMessageKey() {
        for (WorkoutEffectiveness step : WorkoutEffectiveness.values()) {
            assertThat(step.suffix()).isEqualTo(step.name().toLowerCase(java.util.Locale.ROOT));
        }
    }
}
