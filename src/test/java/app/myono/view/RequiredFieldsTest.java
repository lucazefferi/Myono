package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Which answers block, said before the form refuses rather than after.
 *
 * <p>Reported: <i>"se non compili gli obbligatori ovviamente ti deve bloccare e non andare nella
 * sezione successiva, ma si deve capire subito quali sono quelli obbligatori"</i>. The blocking half
 * was already there — the setup refuses the body figures and the disciplines, and no request made by
 * hand gets past it. What was missing was the first half: an athlete pressed Continue, came back to
 * the same screen, and went looking for whichever row had turned red.
 *
 * <p>And the same marks on the pages the same answers can be edited from afterwards, asked for in the
 * same breath: <i>"profilo e sezione obiettivi (metti tutte le sezioni coinvolte)"</i>. One visual
 * language for one rule — with the legend saying the part that genuinely differs, since on the profile
 * page these fields no longer block.
 */
class RequiredFieldsTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    private static String read(String name) throws IOException {
        return Files.readString(TEMPLATES.resolve(name));
    }

    @Test
    @DisplayName("the setup's first screen marks every figure it will not walk past")
    void theBodyStepMarksWhatItInsistsOn() throws IOException {
        String body = read("onboarding/body.html");

        assertThat(body)
                .as("a legend, because a bare asterisk is a convention this screen cannot assume")
                .contains("#{onboarding.required.legend}");
        assertThat(body.split("class=\"field-req\"", -1).length - 1)
                .as("name, birth date, weight, height, sex — and the legend's own mark")
                .isEqualTo(6);
        assertThat(body)
                .as("and the two that are not required say so, since one unmarked field among five "
                        + "marked ones reads as one that was forgotten")
                .contains("#{onboarding.optional.mark}");
    }

    @Test
    @DisplayName("the setup says one discipline is required; «Obiettivi» does not, since a weight alone is a choice (16/12)")
    void oneDisciplineIsAskedForInBothPlaces() throws IOException {
        assertThat(read("onboarding/sports.html")).contains("#{goals.disciplines.required}");
        // Since 16/12 «Obiettivi» starts with «Allenarmi» and «Gestire il peso», and either may be off: whoever only manages
        // their weight has no discipline, so the page does not ask for one (DECISIONI 2026-12-16 (6)).
        assertThat(read("user/goals.html")).doesNotContain("#{goals.disciplines.required}");
    }

    /**
     * The profile page carries the marks and a different legend, because there the fields do not
     * block: clearing a weight six months in is allowed and shows a banner. The mark says the coach
     * reads them; the legend says what stops working.
     *
     * <p>Since the redesign (taglio 9, 27/09) the profile is rows, one per sheet, and a mark sits on the
     * row: «Peso e altezza», «Età e sesso» and «Nome» carry the same five fields as the setup (weight and
     * height, birth date and sex, the name) - three marks and the legend's own.
     */
    @Test
    @DisplayName("the profile marks the same fields, and does not call them blocking")
    void theProfileMarksTheSameFieldsWithoutLying() throws IOException {
        String profile = read("user/profile.html");

        assertThat(profile).contains("#{profile.needed.legend}");
        assertThat(profile.split("class=\"field-req\"", -1).length - 1)
                .as("three rows - body, age and sex, name - and the legend").isEqualTo(4);
        assertThat(profile)
                .as("the setup's wording belongs to the setup, where it is true")
                .doesNotContain("#{onboarding.required.legend}");
    }

    /**
     * Asked for on exactly two screens: the one where somebody decides whether to answer, and the one
     * where somebody who answered in a hurry is about to leave.
     */
    @Test
    @DisplayName("both the first and the last setup screen say nothing here is final")
    void theDisclaimerIsOnTheFirstAndLastScreen() throws IOException {
        assertThat(read("onboarding/welcome.html")).contains("#{onboarding.editable}");
        assertThat(read("onboarding/done.html"))
                .contains("#{onboarding.editable}")
                .as("and from the closing screen it leads there, closing the setup on the way (taglio 10, T10-D21)")
                .contains("name=\"to\" value=\"/profile\"");
    }
}
