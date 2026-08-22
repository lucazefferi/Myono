package app.koraei.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The privacy notice: public, linked from where consent is given, and the same document twice.
 *
 * <p>The failure this guards against is specific and was real: the sign-up form asked for a tick
 * against "I accept the privacy notice" while the only notice in the application sat behind the
 * login. Consent given against a document the person consenting cannot open is not informed consent,
 * and no test would have noticed — every page rendered, every form posted.
 */
class PrivacyNoticeTest {

    private static final Path IT =
            Path.of("src/main/resources/templates/legal/privacy-policy-it.html");
    private static final Path EN =
            Path.of("src/main/resources/templates/legal/privacy-policy-en.html");
    private static final Path SECURITY =
            Path.of("src/main/java/app/koraei/config/SecurityConfig.java");
    private static final Path REGISTER =
            Path.of("src/main/resources/templates/auth/register.html");
    private static final Path LANDING =
            Path.of("src/main/resources/templates/landing.html");

    @Test
    @DisplayName("the notice can be read without an account")
    void itIsPublic() throws IOException {
        assertThat(read(SECURITY))
                .as("/privacy-policy has to be in the permitted set, or the sign-up form links to a"
                        + " login page")
                .contains("\"/privacy-policy\"");
    }

    @Test
    @DisplayName("the consent tick has the document it names beside it")
    void consentLinksToIt() throws IOException {
        assertThat(read(REGISTER))
                .as("somebody accepting a notice must be able to open it")
                .contains("th:href=\"@{/privacy-policy}\"");
        assertThat(read(LANDING))
                .as("and the page a visitor lands on carries it too")
                .contains("th:href=\"@{/privacy-policy}\"");
    }

    /**
     * Both languages say the same things, checked by the sections they are built from.
     *
     * <p>Not word by word — they are prose, and a translation that matched word for word would be a
     * bad translation. What has to match is that neither file quietly loses a section: a notice
     * missing its retention periods in one language is a notice that is wrong in one language.
     */
    @Test
    @DisplayName("neither language is missing a section")
    void bothLanguagesAreComplete() throws IOException {
        // Each language cites the articles the way that language cites articles - "art. 9.2.a" in
        // Italian, "art. 9(2)(a)" in English - so the pattern is loose about the punctuation and
        // strict about the numbers.
        for (Path file : new Path[] {IT, EN}) {
            String page = read(file);
            long sections = page.split("<h2>", -1).length - 1;
            assertThat(sections).as(file.getFileName() + " has all twelve sections").isEqualTo(12);
            assertThat(page).as(file.getFileName() + ": the basis for the service itself")
                    .containsPattern("6[.(]1[.)(]*b");
            assertThat(page).as(file.getFileName() + ": the basis for health data, which is the one"
                            + " this application cannot do without")
                    .containsPattern("9[.(]2[.)(]*a");
            assertThat(page).as(file.getFileName() + ": what the coach is not, under art. 22")
                    .containsPattern("art\\.? 22");
            assertThat(page).as(file.getFileName() + " states the telemetry retention the database"
                            + " actually applies")
                    .contains("13");
        }
    }

    /**
     * The blanks are still blanks, and that is deliberate until somebody fills them.
     *
     * <p>This test does not fail while they are there — it is not for the reader, it is for whoever
     * greps the codebase before opening registrations. What it does pin is that the marker class is
     * the one the stylesheet highlights: a placeholder nobody can see is a placeholder that ships.
     */
    @Test
    @DisplayName("what is still to be filled in is marked so it cannot ship unnoticed")
    void placeholdersAreVisible() throws IOException {
        String sheet = read(Path.of("src/main/resources/static/css/landing.css"));
        assertThat(sheet).contains(".lp-legal__todo {");
        for (Path file : new Path[] {IT, EN}) {
            assertThat(read(file))
                    .as(file.getFileName() + ": the controller identity is not the code's to invent")
                    .contains("lp-legal__todo");
        }
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
