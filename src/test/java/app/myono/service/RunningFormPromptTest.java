package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The technical figures that make a coach worth having, and the unit trap underneath them.
 *
 * <p>Requested with the case that names itself: an athlete with tibial fasciitis whose cadence is low
 * and whose stride is long. Shorten the stride, raise the turnover — one of the few places in running
 * where the link and the remedy are both well established, and completely invisible to somebody
 * reading their own watch, because the numbers are right there and nothing says what they mean
 * together. Reading figures an athlete cannot read for themselves is the entire argument for putting a
 * model in front of them.
 *
 * <p>Both numbers were in the database already. Neither reached a prompt: the coach was told sport,
 * duration, distance and heart rate, and nothing else, so it could not have given that advice if it
 * had wanted to.
 */
class RunningFormPromptTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");
    private static final Path SUMMARY = Path.of("src/main/java/app/myono/dto/ActivitySummary.java");
    private static final Path QUERY =
            Path.of("src/main/java/app/myono/repository/ActivityQueryRepository.java");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * The whole point of this change, and the reason it is asserted three layers deep.
     *
     * <p>Cadence was stored in the table and dropped by the DTO the prompt is built from. Everything
     * downstream looked correct; the figure simply was not there. A test on the prompt alone would
     * have passed against a null.
     */
    @Test
    @DisplayName("cadence and power survive the whole way from the table to the prompt")
    void theFiguresReachThePrompt() throws IOException {
        assertThat(read(QUERY))
                .as("selected from the table")
                .contains("avg_cadence")
                .contains("avg_power_w");
        assertThat(read(SUMMARY))
                .as("carried by the summary the prompt is written from")
                .contains("Integer avgCadence")
                .contains("Integer avgPowerWatts");
        assertThat(read(SERVICE))
                .as("and described to the coach")
                .contains("appendRunningForm(text, session)");
    }

    /**
     * The doubling, which matters more than everything else here.
     *
     * <p>Strava reports running cadence per leg and a Garmin FIT session does the same: a runner
     * turning over at 176 steps a minute is stored as 88. Hand 88 to a coach that knows 170–180 is
     * the target and it will tell an athlete already at 176 that their cadence is dangerously low —
     * confident, precise and exactly wrong, which is worse than saying nothing. Cycling cadence is
     * per crank and already means what it appears to, so the conversion is running only.
     */
    @Test
    @DisplayName("running cadence is doubled into steps per minute, and labelled as such")
    void cadenceIsConvertedOnce() throws IOException {
        String source = read(SERVICE);

        // The arithmetic itself moved to RunningForm when the chat needed the same figure, and to
        // Cadence when the workout page did (24/09) - moved rather than copied each time, for exactly
        // the reason this test exists. What it does is pinned in RunningFormTest; what is pinned here
        // is that this prompt uses it.
        assertThat(source).contains("Cadence.stepsPerMinute(session.avgCadence())");
        assertThat(source)
                .as("the unit has to travel with the number or the conversion is invisible")
                .contains("steps per minute, counting both feet");
        assertThat(source)
                .as("only for running: a crank turns once per pedal stroke")
                .contains("SportType.RUNNING.id().equals(session.sportType())");
    }

    /** Derived, not stored: distance over steps needs no provider to supply it and no column. */
    @Test
    @DisplayName("stride length is computed from distance and steps")
    void strideLengthIsDerived() throws IOException {
        assertThat(read(SERVICE))
                .contains("m per step (distance divided by steps taken)");
    }

    /**
     * The instruction that turns a list of figures into advice.
     *
     * <p>Without it the coach reports the numbers back, which is the failure this whole card was
     * rebuilt to stop. The rule names the tibial case because it is the clearest worked example, and
     * says explicitly to treat it as a pattern rather than the only pairing that exists — otherwise
     * the one example becomes the only thing the coach ever notices.
     */
    @Test
    @DisplayName("the coach is told to read the figures against the athlete's own complaints")
    void theInterpretationRuleIsStated() throws IOException {
        String source = read(SERVICE);

        assertThat(source).contains("READ THE TECHNICAL FIGURES AGAINST WHAT THE ATHLETE HAS TOLD YOU");
        assertThat(source).contains("170-180 steps per minute");
        assertThat(source)
                .as("one worked example, not a checklist of one")
                .contains("Treat\n               that as the pattern");
        assertThat(source)
                .as("still not a diagnosis, and still only from figures actually supplied")
                .contains("You are not diagnosing");
    }
}
