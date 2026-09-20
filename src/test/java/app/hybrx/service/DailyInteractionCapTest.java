package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Twenty-five AI interactions per athlete per day, and what counts as one.
 *
 * <p>An interaction is a completion — one call to the model, whatever it produced. A question in
 * the chat, a question under a dashboard box, a note written by hand, a meal read from a
 * photograph, a schedule read from ten photographs: one each.
 *
 * <p>The photo cases are the ones worth a test. "One upload is one interaction however many images
 * it carries" is only true because both vision services put every picture into a single request and
 * record a single ledger entry — a loop calling the model per image would be ten interactions for
 * one upload, and the accounting would break silently, with nothing failing and the athlete's day
 * simply ending sooner. That property lives in the shape of those methods, so this reads them.
 *
 * <p>The number itself is in configuration rather than in Java, so this reads that too: an operator
 * who edits the wrong file has changed nothing, and nothing else would say so.
 */
class DailyInteractionCapTest {

    private static final Path CONFIG = Path.of("src/main/resources/application.properties");

    /** What a ledger row costs the athlete, written the way the photo lane writes it. */
    private static final String LEDGER_WRITE = "budget.reservePhoto(";
    private static final List<Path> VISION = List.of(
            Path.of("src/main/java/app/hybrx/service/ScheduleVisionService.java"),
            Path.of("src/main/java/app/hybrx/service/MealEstimateService.java"));

    @Test
    @DisplayName("the daily allowance is twenty-five interactions")
    void theCapIsTwentyFive() throws IOException {
        assertThat(read(CONFIG)).contains("app.ai.daily-user-call-cap=25");
    }

    @Test
    @DisplayName("the fallback in code agrees with the configuration")
    void theFallbackAgrees() throws IOException {
        // A property that fails to load must not hand out the old allowance of a hundred.
        assertThat(read(Path.of("src/main/java/app/hybrx/service/AiBudgetGuard.java")))
                .contains("${app.ai.daily-user-call-cap:25}");
    }

    @Test
    @DisplayName("an upload of many photographs is one interaction, not one per photograph")
    void oneUploadIsOneInteraction() throws IOException {
        for (Path service : VISION) {
            String source = read(service);

            // Recorded once, at the top level of the method rather than inside anything. The
            // photo lane reserves rather than records since the September 2026 audit (M-7) - one
            // step under the athlete's lock instead of a count and then a write - but what is
            // being guarded is unchanged: one ledger row per upload.
            assertThat(countOf(LEDGER_WRITE, source))
                    .as("%s must record exactly one interaction per upload", service)
                    .isEqualTo(1);

            // And the pictures travel together, which is what makes that one record honest: they
            // are collected into a list and handed to a single prompt.
            assertThat(source)
                    .as("%s must send every image in one request", service)
                    .contains(".media(");
            assertThat(recordingIsInsideALoop(source))
                    .as("%s records the interaction outside any loop over the photos", service)
                    .isFalse();
        }
    }

    /**
     * Whether the ledger write sits inside a {@code for} over anything.
     *
     * <p>Crude on purpose: it looks for a loop opened before the record and not closed by the time
     * it is reached, counting braces. A precise answer needs a parser, and the question here is not
     * subtle — the failure being guarded against is somebody rewriting the method to call the model
     * once per image.
     */
    private static boolean recordingIsInsideALoop(String source) {
        int record = source.indexOf(LEDGER_WRITE);
        int loop = source.lastIndexOf("for (", record);
        if (loop < 0) {
            return false;
        }
        String between = source.substring(loop, record);
        return countOf("{", between) > countOf("}", between);
    }

    private static int countOf(String needle, String haystack) {
        Matcher m = Pattern.compile(Pattern.quote(needle)).matcher(haystack);
        int count = 0;
        while (m.find()) {
            count++;
        }
        return count;
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
