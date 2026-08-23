package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.ResourceBundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * "Restano 1 sedute", which is not Italian.
 *
 * <p>Reported from production with a screenshot of the home. The verdict under the week strip counts
 * things, and a count reaches one on the last day of nearly every week — so the sentence an athlete
 * sees most often was the broken one.
 *
 * <p>Fixed in the bundle rather than in Java, with {@code MessageFormat}'s choice format, because
 * the agreement is a property of the language and not of the arithmetic: English needs a different
 * split ("1 session" against "1 sessions") and a third language would need a third. A translator
 * editing the bundle can get it right without anybody touching a class.
 *
 * <p>Read through {@link ResourceBundle} and formatted for real, not matched against the pattern:
 * a choice format that is subtly malformed throws at render time and looks fine in a diff.
 *
 * <p>The keys changed when the page went down to one verdict — the counts are now per discipline
 * rather than per calendar row — and the fault they guard against did not, so the test followed the
 * keys.
 */
class WeekVerdictWordingTest {

    private static final Locale IT = Locale.of("it");

    private static String render(Locale locale, String key, Object... arguments) {
        String pattern = ResourceBundle.getBundle("messages", locale).getString(key);
        return new MessageFormat(pattern, locale).format(arguments);
    }

    /** Arguments are (sessionsLeft, the discipline's own name). */
    @Test
    @DisplayName("one session left reads \"1 seduta\", never \"1 sedute\"")
    void italianAgreesInTheSingular() {
        assertThat(render(IT, "week.verdict.left.sessions", 1, "palestra"))
                .contains("1 seduta di palestra")
                .doesNotContain("1 sedute");

        assertThat(render(IT, "week.verdict.left.sessions", 3, "palestra"))
                .as("and the plural branch still prints the figure - a choice written as"
                        + " \"1<sedute di {1}\" is grammatical and silently loses the number")
                .contains("3 sedute di palestra");
    }

    /** English splits in a different place, which is the whole reason this lives in the bundles. */
    @Test
    @DisplayName("English agrees on its own terms")
    void englishAgreesToo() {
        assertThat(render(Locale.ENGLISH, "week.verdict.left.sessions", 1, "gym"))
                .contains("1 session of gym")
                .doesNotContain("1 sessions");

        assertThat(render(Locale.ENGLISH, "week.verdict.left.sessions", 2, "gym"))
                .contains("2 sessions of gym");
    }

    /** Kilometres do not agree with anything, but they still have to name their discipline. */
    @Test
    @DisplayName("the distance line carries both its figure and its sport")
    void theDistanceLineNamesItsSport() {
        assertThat(render(IT, "week.verdict.left.km", "7,0", "corsa")).isEqualTo("7,0 km di corsa");
        assertThat(render(Locale.ENGLISH, "week.verdict.left.km", "7.0", "running"))
                .isEqualTo("7.0 km of running");
    }

    /**
     * And the finished week is the sentence the athlete themselves picked.
     *
     * <p>It was on the page already, printed by the card below the strip, next to a contradicting
     * one printed by the strip: <i>"e' corretto quello sotto"</i>. Kept word for word so the fix is
     * the one that was asked for.
     */
    @Test
    @DisplayName("a met week keeps the wording that was chosen for it")
    void theCompleteWeekKeepsItsWords() {
        assertThat(render(IT, "week.verdict.complete"))
                .isEqualTo("La settimana è completa. Tutto il resto è in più.");
    }
}
