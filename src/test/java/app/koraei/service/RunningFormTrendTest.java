package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.repository.ActivityQueryRepository.RunningForm;

/**
 * The coach is shown the cadence it keeps talking about.
 *
 * <p>Reported with two screenshots a minute apart. The headline card under the readiness ring said
 * <i>"una cadenza di corsa che è al limite inferiore"</i> and told him to keep it between 170 and 180;
 * the chat, asked directly, read the run and answered 172 steps per minute — <i>"nella norma"</i>.
 * Davide: <i>"continua a parlarmi di cadenza media bassa ma negli ultimi allenamenti era molto meglio,
 * deve verificare a OGNI allenamento TUTTI i dati disponibili e adeguarsi"</i>.
 *
 * <p>The chat was right because it has a tool that reads the workout. The card was wrong because its
 * prompt had never contained a cadence at all — it was repeating a stored note, written back when this
 * application halved every cadence it was given. A note is dated and permanent; the figure had moved
 * and nothing told the card so.
 *
 * <p>Two things are pinned here. The measurements are in the prompt, in the unit the athlete would
 * recognise. And the verdict is decided in arithmetic rather than left to the model, because a model
 * given four numbers and a range will occasionally call them low.
 */
class RunningFormTrendTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final Path RULES =
            Path.of("src/main/java/app/koraei/service/DashboardCommentService.java");
    private static final Path CHAT = Path.of("src/main/java/app/koraei/service/CoachPrompt.java");

    /**
     * The doubling, which is the whole reason this went wrong in the first place.
     *
     * <p>Strava and a Garmin FIT session record cadence per leg: 86 stored is 172 run. Handing 86 to a
     * coach that knows 170–180 is the target produces confident, precise, exactly wrong advice.
     */
    @Test
    @DisplayName("cadence reaches the prompt in steps per minute, counting both feet")
    void theCadenceIsDoubled() {
        StringBuilder text = new StringBuilder();

        RunningFormTrend.appendTo(text, List.of(run("2026-08-18", 86, 8200.0, 2700)), ROME);

        assertThat(text.toString())
                .contains("172 steps per minute")
                .doesNotContain(": 86 steps");
    }

    /**
     * Runs one by one, dated, never averaged.
     *
     * <p>An average is what produced the complaint — one bad run drags a mean down for months, and
     * "cadenza media bassa" is exactly what the card said. Individual dated runs are what let a coach
     * see that the recent ones were better.
     */
    @Test
    @DisplayName("each run is listed with its own date and figure")
    void everyRunIsListed() {
        StringBuilder text = new StringBuilder();

        RunningFormTrend.appendTo(text, List.of(
                run("2026-08-18", 86, 8200.0, 2700),
                run("2026-08-15", 88, 10000.0, 3300),
                run("2026-08-12", 87, 6000.0, 2000)), ROME);

        String prompt = text.toString();
        assertThat(prompt).contains("2026-08-18").contains("2026-08-15").contains("2026-08-12");
        assertThat(prompt).contains("172 steps").contains("176 steps").contains("174 steps");
        assertThat(prompt)
                .as("an average is the shape of the complaint, not the fix")
                .doesNotContain("average cadence").doesNotContain("Average cadence");
    }

    /**
     * The verdict is arithmetic, and it is explicit.
     *
     * <p>The reported case: every run inside the range. The coach is told in words that the cadence is
     * not low and that it may not say otherwise — because the thing it kept doing was saying otherwise.
     */
    @Test
    @DisplayName("runs inside the range are declared not low, in so many words")
    void theVerdictSaysWhenNothingIsWrong() {
        StringBuilder text = new StringBuilder();

        RunningFormTrend.appendTo(text, List.of(
                run("2026-08-18", 86, 8200.0, 2700),
                run("2026-08-15", 88, 10000.0, 3300)), ROME);

        assertThat(text.toString())
                .contains("is NOT low and you may not say that it is");
    }

    /** A cadence that has come up is improvement, not a problem to raise. */
    @Test
    @DisplayName("a run that has climbed back into the range reads as improving")
    void aRecoveredCadenceIsNotAProblem() {
        StringBuilder text = new StringBuilder();

        RunningFormTrend.appendTo(text, List.of(
                run("2026-08-18", 86, 8200.0, 2700),
                run("2026-08-10", 80, 8000.0, 2900)), ROME);

        assertThat(text.toString())
                .contains("Cadence is improving, not a current problem");
    }

    /** And a genuinely low one is still said plainly: this is not a gag, it is a correction. */
    @Test
    @DisplayName("a cadence that really is below the range is reported as below it")
    void alowCadenceIsStillReported() {
        StringBuilder text = new StringBuilder();

        RunningFormTrend.appendTo(text, List.of(run("2026-08-18", 78, 8000.0, 2900)), ROME);

        assertThat(text.toString()).contains("below 170 steps per minute");
    }

    /**
     * Stride comes with it, because the pair is what means something.
     *
     * <p>Low cadence with a long stride is the pattern the rules already name for shin pain. Either
     * figure alone is a number; together they are a reason to change something.
     */
    @Test
    @DisplayName("stride length is derived and included")
    void strideTravelsWithCadence() {
        StringBuilder text = new StringBuilder();

        RunningFormTrend.appendTo(text, List.of(run("2026-08-18", 86, 8200.0, 2700)), ROME);

        // 172 steps a minute over 45 minutes is 7740 steps; 8200 m over that is 1.06 m.
        assertThat(text.toString()).contains("stride 1.06 m");
    }

    /** Nothing measured means nothing said, rather than a section about a missing figure. */
    @Test
    @DisplayName("an athlete with no cadence at all gets no block")
    void nothingMeasuredIsSilence() {
        StringBuilder text = new StringBuilder();

        RunningFormTrend.appendTo(text, List.of(), ROME);
        RunningFormTrend.appendTo(text, null, ROME);

        assertThat(text.toString()).isEmpty();
    }

    /**
     * And the rule that decides which of the two wins when they disagree.
     *
     * <p>Rule 8 says the athlete's notes override everything, which is right for an injury and wrong
     * for a number. Without rule 16 the measurements would sit in the prompt underneath an instruction
     * to prefer the note that contradicts them.
     */
    @Test
    @DisplayName("the rules say a measurement beats a note about a measurement")
    void theRuleIsWrittenDown() throws IOException {
        String rules = Files.readString(RULES, StandardCharsets.UTF_8);

        assertThat(rules)
                .contains("A MEASUREMENT BEATS A NOTE ABOUT A MEASUREMENT")
                .contains("THE\n               MEASUREMENT IS WHAT IS TRUE");
        assertThat(rules)
                .as("and the measurements are placed before the notes, so they are read first")
                .containsSubsequence("appendRunningFormTrend(text, userId);",
                        "appendNotes(text, userId);");
        assertThat(Files.readString(CHAT, StandardCharsets.UTF_8))
                .as("the chat carries the same rule: one coach, one stance on stale readings")
                .contains("NOTES ARE DATED, FIGURES ARE NOT");
    }

    /**
     * The stored advice is thrown away once, so the change is visible without waiting for a run.
     *
     * <p>Advice is written and kept until something makes it stale, so every card in production still
     * held the sentence the old prompt produced. Asked for in those words: <i>"forza aggiornamento per
     * vedere le modifiche in tempo reale"</i>.
     */
    @Test
    @DisplayName("the migration clears the stored advice so the next visit rewrites it")
    void theOldAdviceIsCleared() throws IOException {
        String migration = Files.readString(
                Path.of("src/main/resources/db/migration/"
                        + "V47__rewrite_the_advice_with_the_figures.sql"),
                StandardCharsets.UTF_8);

        assertThat(migration).contains("DELETE FROM dashboard_comments");
        assertThat(migration)
                .as("deleted rather than marked stale: a row that has spent its writes for the day "
                        + "would keep showing the old sentence until tomorrow")
                .doesNotContain("SET stale");
    }

    private static RunningForm run(String day, int cadencePerLeg, Double metres, Integer seconds) {
        Instant at = LocalDate.parse(day).atTime(7, 30).atZone(ROME).toInstant();
        return new RunningForm(at, cadencePerLeg, metres, seconds);
    }
}
