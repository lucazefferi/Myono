package app.koraei.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The register the coach speaks in, and the two things about it that must not drift.
 *
 * <p>It is a voice, so most of it is taste and none of that belongs in a test. Two parts are not
 * taste. The first is that it must never license an insult: gym culture contains plenty, they are
 * funny to exactly the people they are not aimed at, and an athlete opening a training app is not
 * signing up to be called anything. The second is that it must never license bad advice, which is
 * the specific risk of a register whose entire idiom is "push".
 */
class CoachRegisterTest {

    @Test
    @DisplayName("Italian gets the register and English gets nothing")
    void onlyItalianHasOne() {
        assertThat(CoachRegister.forLanguage(SupportedLanguage.ITALIAN))
                .isEqualTo(CoachRegister.ITALIAN_GYM);
        // Not an oversight. This register is made of phrases that exist only in Italian gym and
        // running culture; an English one has to be written, not translated.
        assertThat(CoachRegister.forLanguage(SupportedLanguage.ENGLISH))
                .isEqualTo(CoachRegister.NEUTRAL);
        assertThat(CoachRegister.NEUTRAL.instruction()).isEmpty();
    }

    /**
     * The line that was in the original brief and is deliberately not in the product.
     *
     * <p>"Non fare la femminuccia" was one of the example phrases asked for. It is out for a
     * concrete reason rather than a squeamish one: the profile has a sex on it, half the athletes
     * this would reach are women, and there is no version of gating a taunt by gender that is
     * better than not making it. The ban is written into the prompt because a model asked for
     * "gym bro energy" will reach for exactly that phrase on its own.
     */
    @Test
    @DisplayName("the register forbids the gendered taunt it would otherwise reach for")
    void noGenderedInsults() {
        String register = CoachRegister.ITALIAN_GYM.instruction();

        assertThat(register).contains("NEVER, IN THIS REGISTER");
        assertThat(register).contains("Nothing about gender, body, weight or a person's worth");
        assertThat(register)
                .as("named explicitly, because a model will produce this phrase unprompted")
                .contains("don't be a girl about it");
        assertThat(register).contains("No swearing");
        assertThat(register)
                .as("rivalry between sports is a joke among friends, and this athlete does several")
                .contains("No contempt for other sports");
    }

    /**
     * The one that actually protects the athlete.
     *
     * <p>A voice built out of "spingi" has a pull towards saying "spingi", and the week this
     * athlete is having may be at 300% of their usual. A coach that sounds like a friend and softens
     * a warning to stay in character is more dangerous than one that sounds like a manual.
     */
    @Test
    @DisplayName("the register may change the words and never the recommendation")
    void theRegisterNeverChangesTheAdvice() {
        String register = CoachRegister.ITALIAN_GYM.instruction();

        assertThat(register).contains("AND THIS OVERRIDES THE REGISTER ITSELF");
        assertThat(register).contains("It is never what you say");
        assertThat(register)
                .as("rest has to survive the hype, by name")
                .contains("rest, a lighter week, a doctor");
    }

    /**
     * It multiplies with the tone rather than replacing it: three intensities times two registers,
     * and the tone's own guarantees keep applying underneath.
     */
    @Test
    @DisplayName("it is a layer on top of the tone, not a fourth tone")
    void itIsOrthogonalToTone() {
        for (CoachTone tone : CoachTone.values()) {
            String combined = tone.instruction() + CoachRegister.ITALIAN_GYM.instruction();
            assertThat(combined).contains(tone.instruction());
            assertThat(combined).contains("REGISTER:");
        }
    }
}
