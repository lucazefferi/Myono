package app.myono.service;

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
 * The AI interactions an athlete has - since 22/11 the plan's (lotto 4) - and what counts as one.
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
            Path.of("src/main/java/app/myono/service/ScheduleVisionService.java"),
            Path.of("src/main/java/app/myono/service/MealEstimateService.java"));

    /**
     * Dal 22/11 i numeri sono per piano (lotto 4, {@link PlanCaps}): le domande al giorno del Pro, e le cinque a settimana
     * del Gratuito; dal 24/11 il Pro ne ha 25, e il Premium non c'è più. I numeri interi li tiene {@code AthletePlanCapsTest};
     * qui che il file li dica.
     */
    @Test
    @DisplayName("dal 28/11 le domande non si contano: zero per il Pro e per il Gratuito, e conta la spesa")
    void theCapIsThePlans() throws IOException {
        assertThat(read(CONFIG)).contains("app.ai.pro.daily-user-call-cap=0")
                .contains("app.ai.free.weekly-question-cap=0").doesNotContain("app.ai.premium.");
    }

    /**
     * A property that fails to load must not hand out a different allowance: every default written in {@link PlanCaps}
     * is the value of the file.
     */
    @Test
    @DisplayName("the fallback in code agrees with the configuration")
    void theFallbackAgrees() throws IOException {
        String config = read(CONFIG);
        Matcher fallback = Pattern.compile("\\$\\{(app\\.ai\\.[\\w.-]+):([^}]+)}")
                .matcher(read(Path.of("src/main/java/app/myono/service/PlanCaps.java")));
        int seen = 0;
        while (fallback.find()) {
            Matcher line = Pattern.compile("(?m)^" + Pattern.quote(fallback.group(1)) + "=(?:\\$\\{[A-Z_]+:)?([^}\\s]+)")
                    .matcher(config);
            assertThat(line.find()).as("%s is in application.properties", fallback.group(1)).isTrue();
            assertThat(line.group(1)).as(fallback.group(1)).isEqualTo(fallback.group(2));
            seen++;
        }
        assertThat(seen).as("the defaults are found: ten since 24/11, without the Premium").isGreaterThanOrEqualTo(10);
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
