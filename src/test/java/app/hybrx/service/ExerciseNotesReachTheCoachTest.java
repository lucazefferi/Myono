package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * What the athlete writes on an exercise reaches the coach that plans around it.
 *
 * <p>Reported with two screenshots taken minutes apart. One showed an exercise annotated
 * <i>"Impossibile durante convalescenza da lussazione AC"</i>. The other showed the headline under
 * the readiness ring, at the same time, saying <i>"assicurati di completare tutte le 31 serie
 * previste nella scheda A-Forza"</i> — asking for every set of a schedule containing the one
 * movement the athlete had written down that they cannot do.
 *
 * <p>That was not a reasoning failure. The card was handed {@code "A-Forza": 9 exercises, 27 sets}
 * and nothing else: no exercise names, no notes. With that, there is no other sentence to write.
 * <i>"Le note nelle schede servono apposta a quello, deve leggerle e valutarle."</i>
 *
 * <p>So the notes go in the shared context, not into the gym card alone — the sentence that demanded
 * the 31 sets came from the readiness headline, which never mentions schedules at all. A note saying
 * "I cannot do this" is a constraint on the whole coach.
 */
class ExerciseNotesReachTheCoachTest {

    private static final Path BOXES =
            Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java");

    @Test
    @DisplayName("the notes are read out of the schedules and out of the sessions")
    void bothOriginsAreCollected() throws IOException {
        String boxes = read(BOXES);

        assertThat(boxes)
                .as("what is written on an exercise inside a schedule")
                .contains("exercise.notes() == null || exercise.notes().isBlank()")
                .as("and what was written on an exercise while training, which is a different thing")
                .contains("exercise.note() != null && !exercise.note().isBlank()")
                .as("the session ones carry their date, because they are what happened on a day"
                        + " rather than a standing rule")
                .contains("AthleteMoment.stamp(session.startedAt(), zone, today)");
    }

    @Test
    @DisplayName("every card gets them, not only the gym card")
    void theyAreSharedContext() throws IOException {
        String boxes = read(BOXES);
        int shared = boxes.indexOf("appendExerciseNotes(text, userId, now);");
        int perBox = boxes.indexOf("switch (box) {");

        assertThat(shared)
                .as("collected once for every section")
                .isGreaterThan(0);
        assertThat(shared)
                .as("before the per-box branch: the advice that asked for all 31 sets came from the"
                        + " readiness headline, which never mentions a schedule")
                .isLessThan(perBox);
    }

    @Test
    @DisplayName("an annotated exercise bars asking for the whole schedule")
    void theConstraintIsStated() throws IOException {
        String boxes = read(BOXES);

        assertThat(boxes)
                .as("stated beside the notes themselves")
                .contains("A note like this is a CONSTRAINT ON THE SCHEDULE THAT CONTAINS IT")
                .as("and among the rules, because the figure it bears on is often in another"
                        + " section entirely")
                .contains("AN EXERCISE THE ATHLETE HAS ANNOTATED IS AN EXERCISE THEY HAVE ALREADY"
                        + " RULED ON")
                .as("with the way out named, so the coach has something to say instead of the"
                        + " demand it can no longer make")
                .contains("skip it, replace it, count the schedule done without it");
    }

    /**
     * Reading a note costs a query, so only the sessions that have one are opened.
     *
     * <p>The summary carries {@code hasNotes} precisely so the full session does not have to be
     * loaded to find out. Without the filter this would be one read per recent session on every
     * card of the dashboard.
     */
    @Test
    @DisplayName("only sessions that carry a note are read in full")
    void theReadsAreBounded() throws IOException {
        assertThat(read(BOXES))
                .contains("if (!session.hasNotes() || duringSessions.size() >= MAX_EXERCISE_NOTES)")
                .as("and a schedule with forty annotated exercises cannot flood a prompt that every"
                        + " card pays for")
                .contains("MAX_EXERCISE_NOTES = 8");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
