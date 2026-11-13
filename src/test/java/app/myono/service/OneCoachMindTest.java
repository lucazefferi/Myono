package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The dashboard's five sections are five views of one coach, not five coaches.
 *
 * <p>Reported from a real day. The athlete ran eight kilometres in the morning; by the evening one
 * card was suggesting a gym session, another was suggesting five kilometres, and a third was
 * planning both for the following day. Every one of those was defensible from the slice of data its
 * own section could see, and together they were a programme nobody would sign.
 *
 * <p>Two things fix it and both are asserted here. The sections have to be told they are one coach
 * — an instruction, which a model can follow or not — and they have to be given the same facts,
 * which is not optional. Sharing conclusions was not enough: a sentence from another card is not a
 * substitute for knowing that a run happened.
 */
class OneCoachMindTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");

    private static String source() throws IOException {
        return Files.readString(SERVICE, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("every section is told it is one coach with one athlete and one week")
    void theRuleIsStated() throws IOException {
        String source = source();

        assertThat(source).contains("YOU ARE ONE COACH, NOT ONE PER SECTION");
        assertThat(source)
                .as("the specific failure: advising a run on a day the athlete already ran")
                .contains("Never recommend training the athlete has already done today");
    }

    /**
     * The instruction is worth nothing without the fact behind it. A section that cannot see this
     * morning's run cannot avoid recommending one, however firmly it is told to.
     */
    @Test
    @DisplayName("every section is given the same week of real training, both kinds")
    void thefactsAreShared() throws IOException {
        String source = source();

        assertThat(source).contains("appendThisWeek(text, userId, now, MarkedDates.racesOf(marked))");
        assertThat(source).contains("THE LAST 7 DAYS");
        assertThat(source)
                .as("gym and imported activities together: an athlete who lifts and runs is one athlete")
                .contains("history.since(userId, from, zone, MOST_ROWS_LAST_WEEK)");
    }

    /**
     * It goes in the shared preamble, before the per-section switch, so adding a sixth box cannot
     * accidentally produce a section that reasons in isolation again.
     */
    @Test
    @DisplayName("the week is part of the shared context, not of one box's branch")
    void itIsInTheSharedPreamble() throws IOException {
        String source = source();

        int shared = source.indexOf("appendThisWeek(text, userId, now, MarkedDates.racesOf(marked))");
        int perBoxSwitch = source.indexOf("switch (box) {");

        assertThat(shared).isNotNegative();
        assertThat(perBoxSwitch).isNotNegative();
        assertThat(shared).isLessThan(perBoxSwitch);
    }

    /** Load points are gone from the interface; they must not come back through a prompt. */
    @Test
    @DisplayName("no section speaks in load points")
    void noLoadPoints() throws IOException {
        assertThat(source()).doesNotContain("load points\\n").contains("Never mention \\\"load points\\\"");
    }
}
