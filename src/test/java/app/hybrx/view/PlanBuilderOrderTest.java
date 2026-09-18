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
    @DisplayName("the importer is gone from the editor; the writer stays before name and exercises")
    void onlyTheWriterStaysInTheBuilder() throws IOException {
        String markup = builder();

        int write = markup.indexOf("id=\"magic-write\"");
        int name = markup.indexOf("id=\"plan-name\"");
        int exercises = markup.indexOf("plan-builder-exercise");

        assertThat(markup).doesNotContain("id=\"magic-fill\"");
        assertThat(write).isGreaterThan(-1).isLessThan(name);
        assertThat(name).isLessThan(exercises);
    }

    /**
     * Closed is the default, and it has to be the markup's default rather than something script
     * arranges: these are &lt;details&gt; with no {@code open}, so a schedule opens folded even with
     * scripting off, and one tap opens either of them.
     */
    @Test
    @DisplayName("the Hybrx writer stays a closed fold")
    void writerIsAClosedFold() throws IOException {
        String markup = builder();

        assertThat(markup)
                .contains("<details class=\"card card-fold magic-write\"")
                .doesNotContain("card-fold magic-write\" id=\"magic-write\" open")
                .contains("session-detail-mark");
    }

    /**
     * An error message above a closed section is a message without the form that produced it. One
     * attribute reads the failure's own key - {@code plan.write.*} is the writer, everything else
     * (the scanner's keys and the photo limit's) is the camera - and reopens the right one.
     */
    @Test
    @DisplayName("a writing failure reopens the writer")
    void aWritingFailureReopensTheWriter() throws IOException {
        String markup = builder();

        assertThat(markup).contains(
                "open=${scanError != null and #strings.startsWith(scanError, 'plan.write')}");
        assertThat(markup).doesNotContain(
                "open=${scanError != null and !#strings.startsWith(scanError, 'plan.write')}");
    }}
