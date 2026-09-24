package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SportType;
import app.hybrx.service.PlannedSessionService.Adherence;

/**
 * The coach may only say about an athlete what their record says first.
 *
 * <p>Reported from production with two screenshots a day apart: <i>"tende a interrompere
 * frequentemente le sessioni di allenamento"</i> and, the next day, <i>"tende a saltare le sessioni di
 * corsa dopo un aumento significativo del volume settimanale"</i>. Davide had run on the Sunday and
 * was running again that evening as planned — <i>"non dovrebbe rilevare che salto la corsa"</i>.
 *
 * <p>The old job handed the model a list of weekly kilometres and asked what habit it revealed, with
 * "tends to skip the second strength session of the week" as the worked example. No session data
 * reached the model at all, so a claim about skipped sessions had nothing to be false against and the
 * model filled the shape it had been shown.
 *
 * <p>What is pinned here is the gate that replaced it: the facts are counted first, and an empty
 * result means the coach says nothing and no completion is bought. Silence on a week with no habit in
 * it is the correct output and the one the old job could not produce.
 */
class HabitEvidenceTest {

    /**
     * The reported athlete. Three runs a week, all of them done.
     *
     * <p>Nothing here supports "tende a saltare le sessioni di corsa", so nothing about skipping can
     * be written — and because the evidence is not empty, what the coach does have is the true
     * opposite.
     */
    @Test
    @DisplayName("an athlete who does every session is never described as skipping them")
    void thereportedCaseProducesTheOppositeFact() {
        HabitEvidence evidence = HabitEvidence.of(
                Map.of(SportType.RUNNING, new Adherence(12, 0)), List.of());

        assertThat(evidence.isEmpty()).isFalse();
        assertThat(evidence.facts()).singleElement().asString()
                .contains("Every one of the 12 running sessions")
                .doesNotContain("did not happen");
        assertThat(evidence.coversAdherence())
                .as("so the guard on the answer knows the subject was covered")
                .isTrue();
    }

    /** And when sessions genuinely are missed, the count says so plainly. */
    @Test
    @DisplayName("a third or more missed is a habit worth writing down")
    void missedSessionsAreReported() {
        HabitEvidence evidence = HabitEvidence.of(
                Map.of(SportType.RUNNING, new Adherence(12, 5)), List.of());

        assertThat(evidence.facts()).singleElement().asString()
                .contains("12 running sessions")
                .contains("5 did not happen");
        assertThat(evidence.coversAdherence()).isTrue();
    }

    /**
     * A fortnight is not a habit.
     *
     * <p>Both halves matter. Too few sessions to judge says nothing, and a couple missed out of many
     * says nothing either — the athlete who misses one run in twelve is not somebody who skips runs,
     * and writing it into a memory read for months would be the same overclaiming in a smaller size.
     */
    @Test
    @DisplayName("too little evidence, or too little missed, produces nothing")
    void thinEvidenceSaysNothing() {
        assertThat(HabitEvidence.of(Map.of(SportType.RUNNING, new Adherence(3, 2)), List.of())
                .isEmpty())
                .as("two missed out of three is a fortnight with a cold in it")
                .isTrue();
        assertThat(HabitEvidence.of(Map.of(SportType.RUNNING, new Adherence(12, 1)), List.of())
                .isEmpty())
                .as("one in twelve is not a tendency, and not perfect either")
                .isTrue();
        assertThat(HabitEvidence.of(Map.of(), List.of()).isEmpty())
                .as("an athlete who plans nothing has no adherence to have a habit about")
                .isTrue();
    }

    /**
     * The volume trend needs a direction held all the way and a real change of size.
     *
     * <p>Either condition alone is met by noise: four weeks creeping up by a kilometre are monotonic
     * and mean nothing, and one big week after three flat ones is a big week, not a direction.
     */
    @Test
    @DisplayName("a trend is four weeks the same way and a fifth of movement")
    void theTrendNeedsBothConditions() {
        assertThat(facts(List.of(20.0, 24.0, 28.0, 33.0))).singleElement().asString()
                .contains("risen in each of the last 4 weeks");
        assertThat(facts(List.of(40.0, 33.0, 28.0, 22.0))).singleElement().asString()
                .contains("fallen in each of the last 4 weeks");

        assertThat(facts(List.of(30.0, 30.5, 31.0, 31.5)))
                .as("monotonic, but a kilometre and a half is not a direction")
                .isEmpty();
        assertThat(facts(List.of(20.0, 19.0, 20.0, 40.0)))
                .as("a big week at the end is a big week")
                .isEmpty();
        assertThat(facts(List.of(20.0, 24.0, 33.0)))
                .as("three weeks is not a month")
                .isEmpty();
        assertThat(facts(List.of(0.0, 8.0, 16.0, 24.0)))
                .as("a blank week makes every ratio meaningless")
                .isEmpty();
    }

    /** Only the most recent four weeks are read, whatever came before them. */
    @Test
    @DisplayName("the trend is about the last four weeks, not the whole history")
    void onlyTheRecentWeeksCount() {
        assertThat(facts(List.of(90.0, 80.0, 20.0, 24.0, 28.0, 33.0))).singleElement().asString()
                .contains("risen");
    }

    /**
     * The evidence goes to the model one line at a time, and that is the whole prompt.
     *
     * <p>What makes the fix a fix rather than better wording: the model is given the counted facts and
     * nothing else, so there is nothing left for it to infer a personality from.
     */
    @Test
    @DisplayName("the prompt is the facts and nothing but the facts")
    void thePromptIsTheEvidence() {
        HabitEvidence evidence = HabitEvidence.of(
                Map.of(SportType.RUNNING, new Adherence(12, 5)), List.of(20.0, 24.0, 28.0, 33.0));

        assertThat(evidence.facts()).hasSize(2);
        assertThat(evidence.asPrompt()).isEqualTo(String.join("\n", evidence.facts()));
    }

    /**
     * No evidence means no call at all, not a call that is thrown away.
     *
     * <p>Read from the job's source, because the saving is the control flow rather than a value: the
     * old version asked for an observation about every active athlete every night, and this is the
     * line that stops it.
     *
     * <p>The hour is read from two files on purpose. It used to be the fallback inside the
     * annotation; since 2026-09-17 the default lives in {@code application.properties} and the
     * annotation only names the property, so that one line is the only place the schedule is
     * written down. Two files, one rule — so both are asserted, or the pair can drift with nothing
     * going red.
     */
    @Test
    @DisplayName("the job buys no completion for an athlete with nothing to say about them")
    void nothingToSayCostsNothing() throws IOException {
        String job = Files.readString(
                Path.of("src/main/java/app/hybrx/service/NightlyJobs.java"), StandardCharsets.UTF_8);

        assertThat(job)
                .contains("HabitEvidence evidence = evidenceFor(athlete);")
                .contains("if (evidence.isEmpty()) {");
        assertThat(job.indexOf("if (evidence.isEmpty()) {"))
                .as("and the gate comes before the budget is spent")
                .isLessThan(job.indexOf("budget.reserveService(athlete, \"insight\")"));
        assertThat(job)
                .as("the hour is a property now, so the annotation must read it and not a literal")
                .contains("@Scheduled(cron = \"${app.ai.insight-cron}\", zone = \"Europe/Rome\")");
        assertThat(Files.readString(
                        Path.of("src/main/resources/application.properties"), StandardCharsets.UTF_8))
                .as("nightly again, because the gate above is what stopped the inventing")
                .contains("app.ai.insight-cron=${APP_AI_INSIGHT_CRON:0 0 3 * * *}");
    }

    /**
     * Nightly is only safe because both halves of the old failure are cured at the source.
     *
     * <p>The job ran every night, invented a habit every night, and two near-identical ones turned
     * up a day apart. Moving it to Monday made them stop, and that was the right thing to do at the
     * time — but it treated the symptom: asking less often makes an ungrounded answer rarer, not
     * grounded. Going back to nightly is therefore only defensible while <b>both</b> of the real
     * cures are in place: nothing is asked without counted facts (the gate above), and a claim
     * already written is not written again in different words.
     *
     * <p>Pinned together, in one test, on purpose. Either of them being quietly removed would leave
     * a nightly job with the exact shape of the one that produced the complaint, and nothing would
     * fail until somebody read their own memory list.
     */
    @Test
    @DisplayName("the two cures that make a nightly job safe are both still there")
    void nightlyRestsOnTheGateAndOnTheDeduplication() throws IOException {
        String job = Files.readString(
                Path.of("src/main/java/app/hybrx/service/NightlyJobs.java"), StandardCharsets.UTF_8);
        String memory = Files.readString(
                Path.of("src/main/java/app/hybrx/service/MemoryService.java"), StandardCharsets.UTF_8);

        assertThat(job)
                .as("the facts are counted before anything is asked")
                .contains("if (evidence.isEmpty()) {");
        assertThat(job)
                .as("and what gets written goes through the duplicate check, never a bare save")
                .contains("memory.rememberIfNew(athlete, written, MemorySource.INSIGHT)")
                .doesNotContain("memory.remember(athlete");
        assertThat(memory)
                .as("which compares by embedding, so the same claim in other words is caught")
                .contains(".findSimilar(userId, embedding, DUPLICATE_DISTANCE, DUPLICATES_LOOKED_AT)");
    }

    private static List<String> facts(List<Double> weeklyKm) {
        return HabitEvidence.of(Map.of(), weeklyKm).facts();
    }
}
