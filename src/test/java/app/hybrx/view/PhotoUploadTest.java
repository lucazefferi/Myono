package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.service.ScheduleVisionService;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The two things that make a photo upload look broken when it is not.
 *
 * <p>"The photo upload in the nutrition section does not work" was reported, and the upload worked
 * perfectly: the file travelled, the model read it, the meal was logged. What did not happen was
 * anything visible. The script that reports which files were chosen looked for
 * {@code .magic-fill-form}, which is the schedule scanner's class and not the meal form's, so
 * tapping the camera and picking a plate changed nothing on screen at all. A control that gives no
 * sign of having worked is indistinguishable from a dead one.
 *
 * <p>These are properties of a stylesheet-and-script arrangement rather than of any Java class,
 * which is why this test reads the files. What it pins is the contract between them: every form
 * that takes a file has somewhere to report it, and the script finds that place without being told
 * about each form by name.
 */
class PhotoUploadTest {

    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");
    private static final Path NUTRITION =
            Path.of("src/main/resources/templates/fragments/nutrition-card.html");
    private static final Path PLAN_LIST =
            Path.of("src/main/resources/templates/plan/list.html");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** Block and line comments removed, so an assertion reads the script and not its commentary. */
    private static String withoutComments(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)^\\s*//.*$", " ");
    }

    /**
     * Both forms that accept a photograph carry the element that reports the choice. The meal form
     * keeps it as a sibling and the schedule importer keeps it inside; either is fine, and the point
     * is that neither is missing.
     */
    @Test
    @DisplayName("every form that takes a photo has somewhere to say which one was chosen")
    void everyUploadFormReportsItsChoice() throws IOException {
        for (Path fragment : new Path[] {NUTRITION, PLAN_LIST}) {
            String markup = read(fragment);
            assertThat(markup)
                    .as("%s has a file input", fragment.getFileName())
                    .contains("type=\"file\"");
            assertThat(markup)
                    .as("%s has no element to report the chosen file", fragment.getFileName())
                    .contains("magic-fill-chosen");
        }
    }

    /**
     * The regression itself. Scoping the lookup to one form's class is what broke the other one, so
     * the script must find the form generically and then look both inside it and just after it.
     */
    @Test
    @DisplayName("the script finds that element for any form, not just the scanner's")
    void theScriptIsNotScopedToOneForm() throws IOException {
        // Comments stripped first: this file explains the bug it fixes, and the explanation quotes
        // the call that caused it. An assertion that cannot tell code from prose would fail on the
        // sentence describing why it exists.
        String script = withoutComments(read(SCRIPT));

        assertThat(script)
                .as("scoping the lookup to .magic-fill-form is the bug this test exists for")
                .doesNotContain("closest('.magic-fill-form')")
                .doesNotContain("closest(\".magic-fill-form\")");
        assertThat(script)
                .as("it has to reach a report element that sits after the form as well as inside it")
                .contains("nextElementSibling");
    }

    /**
     * A filename from a phone is IMG_20260801_094512.jpg. Ten of those is not a useful thing to
     * read, so several files are reported as a count — and the word in it comes from the bundles
     * rather than from the script, which cannot be translated.
     */
    @Test
    @DisplayName("several files are reported as a count, in the athlete's language")
    void manyFilesAreCounted() throws IOException {
        assertThat(read(SCRIPT)).contains("data-many");

        for (Path fragment : new Path[] {NUTRITION, PLAN_LIST}) {
            assertThat(read(fragment))
                    .as("%s does not pass the translated wording to the script", fragment.getFileName())
                    .contains("data-many=#{photo.chosen.many}");
        }

        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(
                    Path.of("src/main/resources/" + bundle), StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            assertThat(messages.getProperty("photo.chosen.many"))
                    .as("photo.chosen.many missing from %s", bundle)
                    .isNotBlank()
                    .contains("{0}");
        }
    }

    /**
     * Ten images per scan, and the page has to say ten.
     *
     * <p>A limit the interface advertises wrongly is worse than a lower limit: the athlete selects
     * what they were told they could and is refused after the upload has finished.
     */
    @Test
    @DisplayName("the scan limit is ten, and both languages say so")
    void theScanLimitIsStatedCorrectly() throws IOException {
        assertThat(ScheduleVisionService.MAX_PHOTOS).isEqualTo(10);

        for (String bundle : new String[] {"messages.properties", "messages_it.properties"}) {
            Properties messages = new Properties();
            try (var in = Files.newBufferedReader(
                    Path.of("src/main/resources/" + bundle), StandardCharsets.UTF_8)) {
                messages.load(in);
            }
            for (String key : new String[] {"plan.scan.hint", "plan.scan.error.tooManyPhotos"}) {
                assertThat(messages.getProperty(key))
                        .as("%s in %s must name the real limit", key, bundle)
                        .contains(String.valueOf(ScheduleVisionService.MAX_PHOTOS));
            }
        }
    }

    /**
     * A file input inside an HTMX form needs hx-encoding, or HTMX url-encodes the form and sends
     * the filename instead of the image — an upload that appears to work and delivers nothing.
     */
    @Test
    @DisplayName("every upload form can actually carry a file, with and without HTMX")
    void everyUploadFormEncodesItsFile() throws IOException {
        Pattern formTag = Pattern.compile("<form[^>]*>", Pattern.DOTALL);

        for (Path fragment : new Path[] {NUTRITION, PLAN_LIST}) {
            Matcher form = formTag.matcher(read(fragment));
            boolean sawUploadForm = false;
            while (form.find()) {
                String tag = form.group();
                if (!tag.contains("multipart/form-data")) {
                    continue;
                }
                sawUploadForm = true;
                assertThat(tag)
                        .as("an upload form in %s posts without enctype", fragment.getFileName())
                        .contains("enctype=\"multipart/form-data\"");
                if (tag.contains("hx-post")) {
                    assertThat(tag)
                            .as("an HTMX upload form in %s lacks hx-encoding, so it would send the "
                                    + "filename instead of the image", fragment.getFileName())
                            .contains("hx-encoding=\"multipart/form-data\"");
                }
            }
            assertThat(sawUploadForm)
                    .as("no upload form found in %s at all", fragment.getFileName())
                    .isTrue();
        }
    }
}
