package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.GymBriefForm;

/**
 * Lo scopo della scheda, a schermate (05/12). Luca: «schemata dopo più semplice e quella schermata lì deve essere suddivisa in
 * blocchi come l'onboarding», e prima «Togli la richiesta da quanti anni ti alleni e togli la richiesta palestra, piccola
 * palestra», «Come opzioni metti palestra, casa con manubri, corpo libero», «come dividerla e dove ti alleni, mettile in menu
 * a tendina». Fino ad allora una schermata sola con sei domande, l'esperienza a pastiglie e quattro luoghi.
 */
class TheGoalComesInScreensTest {

    private static String builder() {
        return GymPages.newPage(new GymPages.Server().newPlan("coach"));
    }

    @Test
    @DisplayName("quattro schermate dopo i giorni, una per gruppo, ognuna con i suoi trattini e i suoi comandi")
    void theGoalIsFourScreens() {
        String page = builder();
        List<String> steps = new ArrayList<>();
        Matcher step = Pattern.compile("<fieldset[^>]*data-plan-create-step=\"([^\"]+)\"[^>]*>").matcher(page);
        while (step.find()) {
            steps.add(step.group(1));
            if (!List.of("1", "2").contains(step.group(1))) {
                assertThat(step.group()).as("un passo della strada di Myono soltanto").contains("data-plan-create-only=\"coach\"");
            }
        }
        assertThat(steps).containsExactly("1", "days", "goal", "brief", "wishes", "send", "2");

        List<String> dashes = new ArrayList<>();
        Matcher dash = Pattern.compile("data-plan-create-progress-step=\"([^\"]+)\"").matcher(page);
        while (dash.find()) {
            dashes.add(dash.group(1));
        }
        assertThat(dashes).as("un trattino per schermata").isEqualTo(steps);

        String goal = TemplatePages.element(page, "data-plan-create-step=\"goal\"");
        assertThat(goal).contains("class=\"plan-goal-tile\"").contains("data-plan-create-next")
                .doesNotContain("name=\"gymMinutes\"").doesNotContain("data-plan-intake-card");
        String session = TemplatePages.element(page, "data-plan-create-step=\"brief\"");
        assertThat(session).contains("name=\"gymMinutes\"").contains("name=\"gymSplit\"").contains("name=\"gymPlace\"")
                .contains("data-plan-create-next").doesNotContain("name=\"gymFocus\"");
        String wishes = TemplatePages.element(page, "data-plan-create-step=\"wishes\"");
        assertThat(wishes).contains("name=\"gymPreferences\"").contains("data-catalog-picks").contains("data-plan-create-next");
        String send = TemplatePages.element(page, "data-plan-create-step=\"send\"");
        assertThat(send).contains("data-plan-intake-card").contains("data-plan-create-myono")
                .contains("hx-post=\"/plans/new/draft\"").doesNotContain("data-plan-create-next");
        assertThat(TemplatePages.element(page, "data-gym-brief"))
                .as("le quattro in un contenitore solo, a cui gym-brief.js si aggancia una volta")
                .contains("data-plan-create-step=\"goal\"").contains("data-plan-create-step=\"send\"");
        assertThat(count(page, "data-gym-brief")).isEqualTo(1);
    }

    @Test
    @DisplayName("niente esperienza; la divisione e il luogo a tendina, e i luoghi sono quattro")
    void theQuestionsAreFewerAndDropDowns() {
        String page = builder();
        String session = TemplatePages.element(page, "data-plan-create-step=\"brief\"");
        assertThat(page).doesNotContain("name=\"gymExperience\"").doesNotContain("Da quanto ti alleni");
        assertThat(session).containsPattern("<select[^>]*name=\"gymSplit\"").containsPattern("<select[^>]*name=\"gymPlace\"")
                .doesNotContain("type=\"radio\" name=\"gymSplit\"").doesNotContain("type=\"radio\" name=\"gymPlace\"");

        String place = TemplatePages.element(session, "name=\"gymPlace\"");
        List<String> places = new ArrayList<>();
        Matcher option = Pattern.compile("<option value=\"([^\"]+)\"[^>]*>([^<]*)<").matcher(place);
        while (option.find()) {
            places.add(option.group(1) + "=" + option.group(2));
        }
        assertThat(places).containsExactly("full_gym=Palestra", "home_dumbbells=Casa con manubri",
                "bodyweight=Corpo libero", "calisthenics=Calisthenics");
        assertThat(place).containsPattern("<option value=\"full_gym\"[^>]*selected");
    }

    @Test
    @DisplayName("l'esperienza non si legge: una pagina di prima che la manda chiede la stessa scheda")
    void theExperienceIsNotRead() {
        GymBriefForm old = GymBriefForm.from(Map.of("gymFocus", "strength", "gymExperience", "beginner"));
        GymBriefForm now = GymBriefForm.from(Map.of("gymFocus", "strength"));
        assertThat(old.readForAPlan()).isEqualTo(now.readForAPlan());
    }

    private static int count(String text, String what) {
        int n = 0;
        for (int at = text.indexOf(what); at >= 0; at = text.indexOf(what, at + 1)) {
            n++;
        }
        return n;
    }
}
