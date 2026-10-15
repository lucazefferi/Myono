package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.Cadence;

/**
 * Cadence, and the doubling that decides whether the advice about it is right or exactly wrong.
 *
 * <p>Reported by Davide from the chat: he asked the coach to read his cadence and was told it had no
 * access to the figure. That was a true answer to a real gap — the number was in the database and on
 * the dashboard's comment about the same run, and the chat's tools, which are a second path to the
 * same coach, handed over date, sport, distance, duration, pace and heart rate and nothing else.
 *
 * <p>Two things are pinned here and they are pinned for different reasons. The doubling, because a
 * device stores 88 for a runner turning over at 176 and a coach handed 88 against a 170–180 target
 * gives confident, precise, harmful advice. And the fact that both surfaces read the same class,
 * because the previous state of this code — one surface with the figure and one without — is exactly
 * what a duplicated conversion produces.
 */
class RunningFormTest {

    private static String read(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    /** Per leg in, per runner out. */
    @Test
    @DisplayName("a stored 88 is 176 steps a minute")
    void cadenceIsDoubled() {
        assertThat(Cadence.stepsPerMinute(88)).isEqualTo(176);
        assertThat(Cadence.stepsPerMinute(85)).isEqualTo(170);
    }

    /** Nothing recorded is nothing said. A zero here would be reported as a cadence of zero. */
    @Test
    @DisplayName("a missing or impossible cadence produces no figure at all")
    void nothingIsInvented() {
        assertThat(Cadence.stepsPerMinute(null)).isNull();
        assertThat(Cadence.stepsPerMinute(0)).isNull();
        assertThat(Cadence.stepsPerMinute(-3)).isNull();
    }

    /**
     * The stride, from the three figures it actually needs.
     *
     * <p>10 km in 50 minutes at 176 steps a minute is 8800 steps, so 1.136 m a step.
     */
    @Test
    @DisplayName("the stride is distance divided by the steps taken")
    void strideIsDerived() {
        Double stride = RunningForm.strideMetres(176, 10_000.0, 3000);

        assertThat(stride).isNotNull();
        assertThat(RunningForm.strideLabel(stride)).isEqualTo("1.14");
    }

    /** And a stride computed from a distance nobody recorded is a number invented for a prompt. */
    @Test
    @DisplayName("a missing distance or duration produces no stride")
    void aStrideNeedsAllThree() {
        assertThat(RunningForm.strideMetres(176, null, 3000)).isNull();
        assertThat(RunningForm.strideMetres(176, 10_000.0, null)).isNull();
        assertThat(RunningForm.strideMetres(176, 0.0, 3000)).isNull();
        assertThat(RunningForm.strideMetres(null, 10_000.0, 3000)).isNull();
    }

    /**
     * Both surfaces read it, and neither does the arithmetic itself: {@link Cadence} does, for them
     * and for the workout page.
     *
     * <p>The gap Davide found was not a missing feature: it was one conversion written in one place
     * and needed in two. A copy of it in the tools would pass every test above and still be a second
     * thing to keep in step.
     */
    @Test
    @DisplayName("the dashboard comment and the chat's tools share this one conversion")
    void oneConversionForBothCoaches() throws IOException {
        assertThat(read("src/main/java/app/hybrx/service/DashboardCommentService.java"))
                .contains("Cadence.stepsPerMinute(session.avgCadence())")
                .contains("RunningForm.strideMetres(");
        assertThat(read("src/main/java/app/hybrx/service/CoachTools.java"))
                .contains("Cadence.asRead(row.sportType(), row.avgCadence())")
                .contains("shape.put(\"cadenceStepsPerMinute\", read);");
    }

    /**
     * The chat can only use a figure it is told about.
     *
     * <p>A model picks a tool by reading its description, and "recent training" did not sound like
     * somewhere cadence would be. The AI catalogue owns that description now — and names what
     * genuinely is not there, so the honest refusal stays honest.
     */
    @Test
    @DisplayName("the AI tool says it carries cadence, and says what it does not carry")
    void theToolAdvertisesWhatItHas() throws IOException {
        String catalog = read("src/main/java/app/hybrx/service/AiCoachToolCatalog.java");

        assertThat(catalog).contains("cadenceStepsPerMinute (both feet) and strideLengthMetres");
        assertThat(catalog)
                .as("since 14/10 the watch's running dynamics are stored (V163), and the tool says so: until 15/10"
                        + " it told the model that no source carried them, and the coach repeated it")
                .contains("runningForm - \"\n            + \"ground contact time, vertical oscillation and vertical ratio")
                .doesNotContain("are NOT available");
    }

    /**
     * Cycling cadence is per crank, so it is passed through rather than doubled; every sport on foot
     * is per leg, trail included - which this test used to pin the other way, «only running is
     * doubled», and a trail run's 82 reached the coach as 82 rpm (04/10). Called for real in
     * {@code TheCoachReadsEveryWorkoutTest}; here only the unit's single source.
     */
    @Test
    @DisplayName("the unit comes from the sport: per leg on foot, per crank on a bike")
    void cyclingIsLeftAlone() throws IOException {
        assertThat(read("src/main/java/app/hybrx/service/CoachTools.java"))
                .contains("switch (Cadence.unitFor(row.sportType()))")
                .contains("case RPM -> shape.put(\"avgCadenceRpm\", read);")
                .doesNotContain("if (!SportType.RUNNING.id().equals(row.sportType()))");
    }
}
