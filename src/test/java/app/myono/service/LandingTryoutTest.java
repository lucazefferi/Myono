package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.LandingTry;
import app.myono.dto.LandingTry.Answer;
import app.myono.dto.LandingTry.Calves;
import app.myono.model.BodyPlace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The card a visitor tries on the landing answers with the rules of the app. The nine answers are written out one by one because
 * the words of the page say them («una ripetuta in meno», «5 punti in meno»): the day a rule moves this goes red, and the words
 * of {@code landing.try.says.*} are read again before the numbers are changed here.
 */
class LandingTryoutTest {

    private static final LandingTry CARD = LandingTryout.card();

    @Test
    @DisplayName("the nine answers: condition, band, what is left of the session, what the night alone takes off")
    void theNineAnswers() {
        assertThat(CARD.answers()).extracting(LandingTryoutTest::said).containsExactly(
                "FULL FINE: 90 ready, 5 x 1000 in 60, night -0, says night.FULL",
                "FULL SORE: 78 good, 4 x 1000 in 48, night -0, says calves.SORE",
                "FULL HURTING: 69 good, rest, night -0, says calves.HURTING",
                "SHORT FINE: 85 ready, 5 x 1000 in 60, night -5, says night.SHORT",
                "SHORT SORE: 73 good, 4 x 1000 in 48, night -5, says calves.SORE",
                "SHORT HURTING: 64 good, rest, night -5, says calves.HURTING",
                "SHORTER FINE: 80 ready, 5 x 1000 in 60, night -10, says night.SHORTER",
                "SHORTER SORE: 68 good, 4 x 1000 in 48, night -10, says calves.SORE",
                "SHORTER HURTING: 59 caution, rest, night -10, says calves.HURTING");
    }

    private static String said(Answer answer) {
        return "%s %s: %d %s, %s, night -%d, says %s".formatted(answer.night(), answer.calves(), answer.score(), answer.band(),
                answer.rest() ? "rest" : answer.repeats() + " x 1000 in " + answer.minutes(), answer.points(), answer.says());
    }

    /** The page is drawn with the ticks and the arc of the first answer, and landing.js only puts them out. */
    @Test
    @DisplayName("no answer is higher than the one the page opens on")
    void theFirstIsTheHighest() {
        assertThat(CARD.answers()).allMatch(answer -> answer.score() <= CARD.first().score());
        assertThat(CARD.dial().score()).isEqualTo(CARD.first().score());
    }

    @Test
    @DisplayName("the silhouette has the calves that hurt, with the number of the question, and no injury")
    void theCalvesHurt() {
        assertThat(CARD.figure().sores()).singleElement().satisfies(sore -> {
            assertThat(sore.place()).isEqualTo(BodyPlace.CALF);
            assertThat(sore.intensity()).isEqualTo(Calves.SORE.pain());
            assertThat(sore.injury()).isFalse();
        });
    }
}
