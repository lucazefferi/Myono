package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * One coach across every card and the chat, agreeing about what time it is.
 *
 * <p>Four things were reported together, and they turned out to be one fault seen from four sides:
 * <i>"i consigli non sono aggiornati, alcuni parlano di ieri come fosse oggi, altri chiedono come
 * stanno i polpacci dopo l'allenamento di oggi pur essendo le 9 del mattino, il coach nutrizionale
 * non sa gli allenamenti fatti, le note che ho inserito non vengono minimamente menzionate né
 * considerate"</i>.
 *
 * <p>Each half of it is pinned below, because each has its own way of coming back: a timestamp
 * printed raw, a section that does not say the athlete did not train today, an eating card told
 * about calories but not about the session that burned them, and a cache that only ever noticed
 * training.
 */
class CoachInUnisonTest {

    private static final Path BOXES =
            Path.of("src/main/java/app/myono/service/DashboardCommentService.java");
    private static final Path CHAT = Path.of("src/main/java/app/myono/service/CoachPrompt.java");

    @Test
    @DisplayName("every prompt opens on the athlete's own clock")
    void nowComesFirst() throws IOException {
        String boxes = read(BOXES);
        int now = boxes.indexOf("AthleteMoment.appendNow(text");
        int athlete = boxes.indexOf("appendAthlete(text, userId, now);");

        assertThat(now).as("the box prompts state the local time").isGreaterThan(0);
        assertThat(now)
                .as("and state it before anything that could be read as 'today' - it used to sit"
                        + " twenty lines down, inside the block about the week")
                .isLessThan(athlete);

        assertThat(read(CHAT))
                .as("the chat says the day and time through TrainingWeekPosition, so it needs only"
                        + " the key to the markings - it pays for this prompt on every message")
                .contains("AthleteMoment.appendDateKey(when);");
    }

    @Test
    @DisplayName("no timestamp reaches the model as a bare instant")
    void timestampsAreLocalAndCounted() throws IOException {
        assertThat(read(BOXES))
                .as("the session line carries local time and how long ago")
                .contains("AthleteMoment.stamp(session.startTime(), zoneOf, todayOf)")
                .as("and not the instant, which prints as UTC")
                .doesNotContain("append(session.startTime()).append('\\n')");

        assertThat(read(CHAT))
                .as("the chat dated sessions in UTC, which moves anything after 22:00 UTC to the"
                        + " day before for an athlete in Italy")
                .doesNotContain("row.startTime().atZone(ZoneOffset.UTC)")
                .contains("AthleteMoment.stamp(row.startTime(), zone, today)");
    }

    @Test
    @DisplayName("a day with no training says so, instead of leaving it to be inferred")
    void theCardKnowsTheAthleteHasNotTrained() throws IOException {
        assertThat(read(BOXES))
                .as("this is the branch that produced \"come stanno i polpacci dopo l'allenamento"
                        + " di oggi\" at nine in the morning")
                .contains("THIS WORKOUT WAS NOT TODAY: it was ")
                .as("with how long ago it was, worked out here rather than by the model")
                .contains("java.time.temporal.ChronoUnit.DAYS.between(day, today)");
    }

    @Test
    @DisplayName("the eating card is told what was trained, not only what is planned")
    void nutritionKnowsTheTraining() throws IOException {
        String boxes = read(BOXES);
        int done = boxes.indexOf("appendTrainingBehind(text, userId, now);");
        int planned = boxes.indexOf("appendTrainingStillPlanned(text, userId);\n                text");

        assertThat(done)
                .as("it had the calories burned today and the sessions still to come, and nothing"
                        + " about last night's hour of lifting - which is what decides breakfast")
                .isGreaterThan(0);
        assertThat(boxes)
                .contains("Trained today and yesterday, which is what this eating has to cover");
        if (planned > 0) {
            assertThat(done).as("what was done before what is planned").isLessThan(planned);
        }
    }

    @Test
    @DisplayName("a note and the day both make the advice stale")
    void theAdviceFollowsMoreThanTraining() throws IOException {
        String boxes = read(BOXES);

        assertThat(boxes)
                .as("a note is the one thing that overrides every recommendation, so advice written"
                        + " before it cannot be left standing")
                .contains("shortDigest(notesFingerprint(userId, reads))")
                .as("closing or reopening a note counts as much as writing one")
                .contains("note.updatedAt() == null ? note.createdAt() : note.updatedAt()")
                .as("and the day moves the advice on its own, which is what \"aggiornare tutti i"
                        + " consigli all'orario locale\" asked for; the day and no longer its third"
                        + " (27/11), with the prompt saying the text holds for the rest of the day")
                .contains("+ \"-\" + now.today();")
                .contains("+ AthleteMoment.HOLDS_FOR_THE_DAY");
        // E l'ora viene dall'istante unico, non da una lettura sua. Quando ogni blocco leggeva
        // l'orologio per conto proprio erano venti letture per un prompt, nessuna dichiarata come
        // IL riferimento - ed e' cosi' che due coach hanno detto due giorni diversi nella stessa
        // sera.
        assertThat(boxes)
                .as("un istante solo, letto all'inizio e passato a tutti")
                .contains("AthleteNow now = clock.now(userId);");
    }

    @Test
    @DisplayName("the rules name the markings the prompts now carry")
    void theRulesAndTheDataAgree() throws IOException {
        assertThat(read(BOXES))
                .as("a rule about markings that the prompt does not print is a rule about nothing")
                .contains("(YESTERDAY, 1 day ago)")
                .contains("WHEN SOMETHING HAPPENED IS GIVEN TO YOU, NEVER INFERRED")
                .as("and the notes have to be visible in the answer, not merely binding on it")
                .contains("THE NOTES ARE NOT DECORATION");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
