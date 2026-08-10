package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The coach's memory holds facts that survive the month, not figures that survive the afternoon.
 *
 * <p>Reported twice in two days with the same note behind both. The nightly job was handed the
 * current week's completion percentage and asked to observe what the figures showed, so it wrote
 * "la percentuale delle sessioni completate questa settimana è del 34%" and stored it in long-term
 * memory — beside "has tibial fasciitis" and "dislocated a collarbone", which are still true next
 * month. Nothing ever took it down, so the coach quoted 34% on the 9th under a tile reading 0%, and
 * again on the 10th under a tile reading 17%. Two of the stored notes even contradicted each other.
 *
 * <p>Three things had to change together, and all three are pinned here: what the job is given, what
 * it is asked for, and what it is allowed to store. The last one is the guarantee — a prompt is
 * guidance, and the cost of one snapshot slipping through is months of it being quoted as current.
 */
class DurableMemoryTest {

    private static final Path JOB = Path.of("src/main/java/app/koraei/service/NightlyJobs.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V36__forget_the_snapshots_in_memory.sql");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * A figure is not a memory.
     *
     * <p>Digits are refused outright rather than judged. A percentage, a count and a distance are
     * all snapshots, and a habit worth keeping for months can always be written without one.
     */
    @Test
    @DisplayName("an observation containing a figure is never stored")
    void figuresAreRefused() {
        assertThat(NightlyJobs.isDurable("La percentuale delle sessioni completate è del 34%."))
                .isFalse();
        assertThat(NightlyJobs.isDurable("Ha corso 16 km.")).isFalse();
        assertThat(NightlyJobs.isDurable("Completed 3 of 5 planned sessions.")).isFalse();
    }

    /**
     * And neither is a sentence tied to the day it was written.
     *
     * <p>Found by reading the rows already in the database rather than by reasoning about them:
     * "Ha corso tre volte questa settimana" contains no digit at all and goes stale just as fast.
     * Both languages the application speaks, because the observation is written in the athlete's.
     */
    @Test
    @DisplayName("an observation tied to this week or today is never stored")
    void sentencesTiedToTheDayAreRefused() {
        assertThat(NightlyJobs.isDurable("Ha corso tre volte questa settimana.")).isFalse();
        assertThat(NightlyJobs.isDurable("Ran three times this week.")).isFalse();
        assertThat(NightlyJobs.isDurable("Si è allenato oggi al mattino.")).isFalse();
        assertThat(NightlyJobs.isDurable("Skipped the gym yesterday.")).isFalse();
        assertThat(NightlyJobs.isDurable("La settimana scorsa ha saltato la palestra.")).isFalse();
    }

    /**
     * What the memory is actually for.
     *
     * <p>These are the sentences worth spending a completion on: still true, and still useful, when
     * the coach reads them in October.
     */
    @Test
    @DisplayName("a habit is stored")
    void habitsAreKept() {
        assertThat(NightlyJobs.isDurable("Preferisce le sessioni al mattino.")).isTrue();
        assertThat(NightlyJobs.isDurable("Tende a saltare la seconda seduta di forza.")).isTrue();
        assertThat(NightlyJobs.isDurable("Running volume has been climbing steadily.")).isTrue();
    }

    /**
     * The percentage is no longer handed over at all.
     *
     * <p>The guard would catch it either way, but a job that asks for an observation about a figure
     * and then throws the answer away spends a completion for nothing, every night, for every
     * athlete. Give it the shape of several weeks and ask for the pattern instead.
     */
    @Test
    @DisplayName("the job is not given this week's percentage to comment on")
    void thePercentageIsNotHandedOver() throws IOException {
        String job = read(JOB);

        assertThat(job)
                .as("the input that produced the sentence in the first place")
                .doesNotContain("Sessions done this week against the ones they planned: ")
                .doesNotContain("This week against their usual week: ");
        assertThat(job)
                .as("and the prompt asks for something that lasts")
                .contains("a HABIT or a TENDENCY")
                .contains("Never a percentage");
    }

    /**
     * And the notes already written are cleared.
     *
     * <p>A fix that only changes what happens next would leave the coach quoting these for as long
     * as the accounts exist. Narrow on purpose: only the machine's own observations, only the ones
     * that are snapshots, and never anything the athlete typed themselves.
     */
    @Test
    @DisplayName("the migration clears the snapshots already in memory, and only those")
    void theOldNotesAreCleared() throws IOException {
        String migration = read(MIGRATION);

        assertThat(migration).contains("DELETE FROM ai_memory");
        assertThat(migration)
                .as("only the machine's own notes: what the athlete wrote is theirs")
                .contains("source = 'INSIGHT'");
        assertThat(migration)
                .as("both halves of the rule, matching the guard in the job")
                .contains("content ~ '[0-9]'")
                .contains("questa settimana");
    }
}
