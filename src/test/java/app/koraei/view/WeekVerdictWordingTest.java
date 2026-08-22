package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.ResourceBundle;
import java.text.MessageFormat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "Restano 1 sedute e 2 giorni", which is not Italian.
 *
 * <p>Reported from production with a screenshot of the home. The verdict under the week strip is
 * built from counts, and the counts reach one on the last day of nearly every week — so the
 * sentence that an athlete sees most often was the broken one.
 *
 * <p>Fixed in the bundle rather than in Java, with {@code MessageFormat}'s choice format, because
 * the agreement is a property of the language and not of the arithmetic: English needs a different
 * split ("1 session" against "1 sessions") and a third language would need a third. A translator
 * editing the bundle can get it right without anybody touching a class.
 *
 * <p>Read through {@link ResourceBundle} and formatted for real, not matched against the pattern:
 * a choice format that is subtly malformed throws at render time and looks fine in a diff.
 */
class WeekVerdictWordingTest {

    private static final Locale IT = Locale.of("it");

    private static String render(Locale locale, String key, Object... arguments) {
        String pattern = ResourceBundle.getBundle("messages", locale).getString(key);
        return new MessageFormat(pattern, locale).format(arguments);
    }

    /** Arguments are (done, planned, sessionsLeft, daysLeft) — see {@code WeekAtAGlance}. */
    @Test
    @DisplayName("one session left reads \"resta 1 seduta\", never \"restano 1 sedute\"")
    void italianAgreesInTheSingular() {
        String una = render(IT, "week.verdict.recoverable", 2, 3, 1, 2);

        assertThat(una).contains("resta 1 seduta").doesNotContain("1 sedute");
        assertThat(una).contains("2 giorni");

        String unGiorno = render(IT, "week.verdict.recoverable", 2, 3, 2, 1);
        assertThat(unGiorno).contains("restano 2 sedute").contains("1 giorno").doesNotContain("1 giorni");
    }

    /** The other three verdicts carry the same counts and had the same fault. */
    @Test
    @DisplayName("every verdict that counts sessions or days agrees with its own number")
    void theOtherVerdictsAgreeToo() {
        assertThat(render(IT, "week.verdict.behind", 1, 4, 1, 1))
                .contains("Resta 1 seduta")
                .contains("solo 1 giorno")
                .doesNotContain("1 sedute")
                .doesNotContain("1 giorni");

        assertThat(render(IT, "week.verdict.on_track", 2, 3, 1, 1))
                .contains("Ne resta 1")
                .contains("1 giorno davanti")
                .doesNotContain("1 giorni");
    }

    /** English splits in a different place, which is the whole reason this lives in the bundles. */
    @Test
    @DisplayName("English agrees on its own terms")
    void englishAgreesToo() {
        assertThat(render(Locale.ENGLISH, "week.verdict.recoverable", 2, 3, 1, 1))
                .contains("1 session")
                .contains("1 day")
                .doesNotContain("1 sessions")
                .doesNotContain("1 days");

        assertThat(render(Locale.ENGLISH, "week.verdict.recoverable", 1, 4, 3, 2))
                .contains("3 sessions")
                .contains("2 days");
    }

    /**
     * And the plural branch still prints the figure.
     *
     * <p>The failure this guards against is a choice format written as {@code 1<restano sedute} —
     * grammatical, and silently missing the number the sentence exists to carry.
     */
    @Test
    @DisplayName("the plural branch keeps the number in it")
    void thePluralStillCounts() {
        assertThat(render(IT, "week.verdict.recoverable", 1, 5, 4, 3))
                .contains("restano 4 sedute")
                .contains("3 giorni");
    }
}
