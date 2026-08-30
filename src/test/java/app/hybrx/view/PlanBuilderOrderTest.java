package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The order of a gym schedule's page, as asked for from production.
 *
 * <p><i>"le sezioni leggi scheda e fattela scrivere da Hybrx devono essere per prime ma di default
 * chiuse ma espandibili, poi ci deve essere nome scheda e sotto inserisci esercizi"</i>.
 *
 * <p>Two rules, and they pull in opposite directions: the two doors into the model come first, so
 * somebody arriving with a printout or with nothing finds them without scrolling - and they are
 * closed, so the athlete opening the schedule to add a set is not made to scroll past a camera and a
 * questionnaire to reach the name and the exercises, which is what every other visit is about.
 *
 * <p>A test over the file rather than over a render because the mistake this guards against is an
 * edit that moves a block, and both orders render perfectly well.
 */
class PlanBuilderOrderTest {

    private static final Path BUILDER =
            Path.of("src/main/resources/templates/fragments/plan-builder.html");

    private static String withoutComments(String source) {
        return source.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String builder() throws IOException {
        return withoutComments(Files.readString(BUILDER, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("the camera and the writer come first, then the name, then the exercises")
    void theTwoDoorsComeFirst() throws IOException {
        String markup = builder();

        int scan = markup.indexOf("id=\"magic-fill\"");
        int write = markup.indexOf("id=\"magic-write\"");
        int name = markup.indexOf("id=\"plan-name\"");
        int exercises = markup.indexOf("plan-builder-exercise");

        assertThat(scan).as("the scanner is in the page").isGreaterThan(-1);
        assertThat(scan)
                .as("read a schedule comes before have Hybrx write it")
                .isLessThan(write);
        assertThat(write)
                .as("both come before the schedule's name")
                .isLessThan(name);
        assertThat(name)
                .as("the name comes before the exercises")
                .isLessThan(exercises);
    }

    /**
     * Closed is the default, and it has to be the markup's default rather than something script
     * arranges: these are &lt;details&gt; with no {@code open}, so a schedule opens folded even with
     * scripting off, and one tap opens either of them.
     */
    @Test
    @DisplayName("both sections are folds, and neither is open to begin with")
    void bothAreClosedFolds() throws IOException {
        String markup = builder();

        assertThat(markup)
                .as("the same fold used by the workout's add-an-exercise and by the disciplines")
                .contains("<details class=\"card card-fold magic-fill\"")
                .contains("<details class=\"card card-fold magic-write\"");
        assertThat(markup)
                .as("no section is left hanging open in the markup")
                .doesNotContain("card-fold magic-fill\" id=\"magic-fill\" open")
                .doesNotContain("card-fold magic-write\" id=\"magic-write\" open");
        assertThat(markup)
                .as("each fold carries the arrow the other folds use")
                .contains("session-detail-mark");
    }

    /**
     * An error message above a closed section is a message without the form that produced it. One
     * attribute reads the failure's own key - {@code plan.write.*} is the writer, everything else
     * (the scanner's keys and the photo limit's) is the camera - and reopens the right one.
     */
    @Test
    @DisplayName("a failure reopens the section it came from")
    void theFailingSectionReopens() throws IOException {
        String markup = builder();

        assertThat(markup).contains(
                "open=${scanError != null and !#strings.startsWith(scanError, 'plan.write')}");
        assertThat(markup).contains(
                "open=${scanError != null and #strings.startsWith(scanError, 'plan.write')}");
    }
}
