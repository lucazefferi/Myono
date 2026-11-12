package app.myono.view;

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
            Path.of("src/main/java/app/myono/config/SecurityConfig.java");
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
     * The blanks are filled, and nothing may put one back.
     *
     * <p>This assertion used to run the other way: it checked the placeholders were <em>still there</em>
     * and marked in the class the stylesheet highlights, so that a notice with holes in it could not
     * ship unnoticed. It has done its job — the controller is named, the contact address is real, the
     * hosting provider is named — and the useful thing to pin now is the opposite property.
     *
     * <p>Which matters beyond tidiness. A privacy notice that cannot say who the controller is or how
     * to reach them fails art. 13 GDPR outright, and it is the first thing any reviewer reads: a
     * partner's integration review, a supervisory authority, or somebody deciding whether to hand over
     * data about their body. The marker class stays in the stylesheet on purpose, for the next blank
     * somebody genuinely needs to leave.
     */
    @Test
    @DisplayName("no placeholder is left in either notice")
    void nothingIsLeftToFillIn() throws IOException {
        String sheet = read(Path.of("src/main/resources/static/css/landing.css"));
        assertThat(sheet)
                .as("the marker stays available for the next blank that genuinely has to be left")
                .contains(".lp-legal__todo {");

        for (Path file : new Path[] {IT, EN}) {
            assertThat(read(file))
                    .as(file.getFileName() + ": art. 13 GDPR wants a controller and an address, and a"
                            + " notice that cannot name them is worse than none")
                    .doesNotContain("lp-legal__todo");
        }
    }

    /**
     * Who is answerable, and how to reach them — in both languages, saying the same thing.
     *
     * <p>The notice used to name a natural person as controller, which the GDPR allows perfectly
     * well; the name was removed on the owner's instruction, and the notices now describe the
     * controller as the team that runs Hybrx, with the contact address carrying the "how to reach
     * them" half of art. 13(1)(a)–(b). When Hybrx becomes a company the section says so and this
     * test gets the legal name back.
     *
     * <p>What stays pinned either way: section 1 has to identify a controller rather than go silent,
     * the address has to be there, and the two language versions must not disagree about it.
     */
    @Test
    @DisplayName("both notices identify the controller and a contact address")
    void theControllerIsIdentifiedInBothLanguages() throws IOException {
        assertThat(read(IT))
                .as("privacy-policy-it: who the controller is, art. 13(1)(a)")
                .contains("un team di persone")
                .as("privacy-policy-it: and a way to reach them, art. 13(1)(b)")
                .contains("info@myono.it")
                .as("the address of before the change of name is gone from the page (Luca, 12/11)")
                .doesNotContain("@hybrx.it");
        assertThat(read(EN))
                .as("privacy-policy-en: who the controller is, art. 13(1)(a)")
                .contains("a team of people")
                .as("privacy-policy-en: and a way to reach them, art. 13(1)(b)")
                .contains("info@myono.it")
                .as("privacy-policy-en: the address of before the change of name is gone")
                .doesNotContain("@hybrx.it");
        // I termini nominano lo stesso indirizzo, e non avevano una guardia loro.
        for (String terms : new String[] {"terms-it.html", "terms-en.html"}) {
            assertThat(Files.readString(Path.of("src/main/resources/templates/legal", terms), StandardCharsets.UTF_8))
                    .as(terms).contains("info@myono.it").doesNotContain("@hybrx.it");
        }
    }

    /**
     * The one file kept is the profile photo. The notice said «i file caricati» stay while the account
     * exists, three paragraphs after saying a {@code .FIT} is deleted once imported (scan, giro 3,
     * S-179): a reader cannot tell which of the two is true, and the second was false.
     */
    @Test
    @DisplayName("no notice says uploaded files are kept")
    void uploadedFilesAreNotSaidToStay() throws IOException {
        assertThat(read(IT))
                .as("privacy-policy-it: only the profile photo stays")
                .doesNotContain("file caricati");
        assertThat(read(EN))
                .as("privacy-policy-en: only the profile photo stays")
                .doesNotContain("uploaded files");
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
