package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.GoalsForm;
import app.myono.model.AthleteGoal;
import app.myono.model.OnboardingStep;
import app.myono.model.SportType;
import app.myono.repository.UserGoalRepository.SelectedGoal;

/**
 * <b>The setup is four screens in a line, and «Indietro» is always the one before</b> (28/12). The testers: «Dobbiamo
 * snellire, snellire, snellire», and going back restarted it from the beginning. Davide: «premendo indietro [...] deve
 * rimandare alla sezione precedente con salvato già quello che aveva scritto prima l'utente», and «L'onboarding di adesso togli
 * il piano di allenamento».
 *
 * <p>The pages are the real ones, drawn by the real controller ({@link OnboardingPages}).
 */
class TheSetupIsFourScreensTest {

    @ParameterizedTest
    @EnumSource(OnboardingStep.class)
    @DisplayName("ogni schermata intera: il conto, le barre, la testata, e l'indietro verso quella prima")
    void everyScreenKnowsWhereItIs(OnboardingStep step) {
        String page = new OnboardingPages().page(step);
        String main = LayoutPages.main(page);
        int number = step.ordinal() + 1;
        assertThat(main).contains("<p class=\"dash-progress-count\">Passo " + number + " di 4</p>");
        assertThat(main.split("<li", -1).length - 1).as("una barra per domanda, almeno").isGreaterThanOrEqualTo(4);
        assertThat(main.split("<h1", -1).length - 1).as("un titolo solo").isEqualTo(1);
        assertThat(main).contains(step.required() ? " · obbligatoria" : " · facoltativa").doesNotContain("??");
        assertThat(page).as("una strada sola: niente barra in basso, niente notifiche da chiedere")
                .doesNotContain("class=\"bottom-bar\"").contains("data-quiet");
        String shell = main.substring(main.indexOf("<div class=\"onboarding\""));
        if (step == OnboardingStep.BODY) {
            assertThat(shell.substring(0, shell.indexOf('>'))).as("dalla prima non si torna: si esce dall'app")
                    .contains("data-back-ends");
            assertThat(main).doesNotContain("onboarding-top-back");
        } else {
            assertThat(shell.substring(0, shell.indexOf('>'))).doesNotContain("data-back-ends");
            String back = shell.substring(shell.indexOf("<a class=\"onboarding-top-back\""));
            assertThat(back.substring(0, back.indexOf('>'))).contains("data-back-exact")
                    .contains("href=\"/welcome/" + OnboardingStep.values()[step.ordinal() - 1].id() + "\"");
        }
    }

    @ParameterizedTest
    @EnumSource(OnboardingStep.class)
    @DisplayName("ogni modulo tiene quello che si scrive, e «Salta» è un modulo suo, solo sulle facoltative")
    void everyScreenKeepsWhatIsTyped(OnboardingStep step) {
        String main = LayoutPages.main(new OnboardingPages().page(step));
        String form = main.substring(main.indexOf("<form"));
        assertThat(form.substring(0, form.indexOf('>'))).contains("data-steps-keep").contains("data-steps-ends")
                .contains("action=\"/welcome/" + step.id() + "\"").as("aperta con un GET vince quello che si è scritto")
                .doesNotContain("data-steps-fresh");
        String skip = "action=\"/welcome/" + step.id() + "/skip\"";
        if (step.required()) {
            assertThat(main).doesNotContain(skip);
        } else {
            assertThat(main).contains(skip);
            // Enter in a field sends the answer, not «Salta»: the skip is outside the question's form.
            assertThat(main.indexOf(skip)).isGreaterThan(main.indexOf("</form>"));
        }
    }

    @Test
    @DisplayName("dopo un rifiuto la pagina vince su quello che il telefono teneva")
    void aRefusalIsFresh() {
        String main = LayoutPages.main(OnboardingPages.render(new OnboardingPages().post("/welcome/body",
                "weightKg", "abc", "heightCm", "168", "sex", "female")));
        String form = main.substring(main.indexOf("<form"));
        assertThat(form.substring(0, form.indexOf('>'))).contains("data-steps-fresh=\"true\"");
    }

    @Test
    @DisplayName("avanti va sempre alla schermata dopo, e l'ultima chiude ed entra in Home; saltare fa la stessa strada")
    void forwardNeverSkipsAScreen() {
        OnboardingPages pages = new OnboardingPages();
        assertThat(to(pages.post("/welcome/body", "weightKg", "62,5", "heightCm", "168", "sex", "female")))
                .isEqualTo("/welcome/sports");
        verify(pages.onboarding).moveTo(OnboardingPages.ATHLETE, OnboardingStep.SPORTS);
        assertThat(to(pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING", "disciplines[0].selected", "true")))
                .isEqualTo("/welcome/goals");
        assertThat(to(pages.post("/welcome/goals/skip"))).isEqualTo("/welcome/notes");
        verify(pages.onboarding, never()).close(any());
        assertThat(to(pages.post("/welcome/notes/skip"))).isEqualTo("/dashboard");
        verify(pages.onboarding).close(OnboardingPages.ATHLETE);
    }

    @Test
    @DisplayName("una obbligatoria non si salta, e senza una disciplina non si va avanti: la frase, in vista")
    void theRequiredOnesHold() {
        OnboardingPages pages = new OnboardingPages();
        assertThat(to(pages.post("/welcome/sports/skip"))).isEqualTo("/welcome/sports");
        String page = LayoutPages.main(OnboardingPages.render(pages.post("/welcome/sports", "disciplines[0].sport", "RUNNING")));
        assertThat(page).contains("Scegli almeno una disciplina.").contains("data-arrive-here");
        verify(pages.users, never()).updateGoals(any(), any(), any());
    }

    @Test
    @DisplayName("il cancello: con una obbligatoria aperta indietro si torna a quella, e un nome di prima va alla porta")
    void theGateSendsBack() {
        OnboardingPages pages = new OnboardingPages();
        when(pages.onboarding.gateBefore(OnboardingPages.ATHLETE, OnboardingStep.NOTES)).thenReturn(OnboardingStep.SPORTS);
        assertThat(to(pages.get("/welcome/notes"))).isEqualTo("/welcome/sports");
        assertThat(to(pages.get("/welcome/plan"))).as("una schermata di prima").isEqualTo("/welcome");
        when(pages.onboarding.resumeAt(OnboardingPages.ATHLETE)).thenReturn(OnboardingStep.GOALS);
        assertThat(to(pages.get("/welcome"))).isEqualTo("/welcome/goals");
    }

    /**
     * The two screens on one form object each carry the other's half: a post without the goals would arrive as «every goal
     * unticked» and erase them. Here the page is drawn for an athlete with everything, and posted back as it is.
     */
    @Test
    @DisplayName("quello che una schermata non chiede torna com'era: i passi, i massimali, gli obiettivi e il peso target")
    void whatIsNotAskedComesBack() {
        GoalsForm stored = GoalsForm.of(List.of(new SelectedGoal(AthleteGoal.WEIGHT_LOSS, null, null, null),
                        new SelectedGoal(AthleteGoal.CALISTHENICS, "Muscle up", null, null)), new BigDecimal("58.5"),
                List.of(new AthleteDiscipline(SportType.RUNNING, new BigDecimal("35.5"), 4,
                                new AthleteDiscipline.Level(3, 285, 300, null, null)),
                        new AthleteDiscipline(SportType.STRENGTH, null, 3,
                                new AthleteDiscipline.Level(2, null, null, new BigDecimal("110"), new BigDecimal("80")))));
        for (OnboardingStep step : List.of(OnboardingStep.SPORTS, OnboardingStep.GOALS)) {
            OnboardingPages pages = new OnboardingPages();
            when(pages.users.getGoalsForm(OnboardingPages.ATHLETE)).thenReturn(stored);
            String main = LayoutPages.main(pages.page(step));

            OnboardingPages server = new OnboardingPages();
            server.post("/welcome/" + step.id(), fieldsOf(main.substring(main.indexOf("<form"), main.indexOf("</form>"))));

            ArgumentCaptor<GoalsForm> sent = ArgumentCaptor.forClass(GoalsForm.class);
            verify(server.users).updateGoals(eq(OnboardingPages.ATHLETE), sent.capture(), any());
            assertThat(sent.getValue().selected()).as(step + ": gli obiettivi").isEqualTo(stored.selected());
            assertThat(sent.getValue().getTargetWeightKg()).as(step + ": il peso target").isEqualByComparingTo("58.5");
            List<AthleteDiscipline> back = sent.getValue().selectedDisciplines();
            assertThat(back).extracting(AthleteDiscipline::sport).containsExactly(SportType.RUNNING, SportType.STRENGTH);
            assertThat(back.get(0).weeklyKm()).isEqualByComparingTo("35.5");
            assertThat(back.get(0).weeklySessions()).isEqualTo(4);
            if (step == OnboardingStep.SPORTS) {
                // The goals' screen asks no level, and the service leaves it alone (Asked.NOTHING).
                assertThat(back.get(0).level().paceOneKm()).isEqualTo(285);
                assertThat(back.get(1).level().bestSquatKg()).isEqualByComparingTo("110");
            }
        }
    }

    private static String to(MvcResult result) {
        return result.getResponse().getRedirectedUrl();
    }

    /** Every field of a piece of page as the browser sends it, in pairs: the unticked boxes stay behind. */
    private static String[] fieldsOf(String html) {
        List<String> out = new ArrayList<>();
        Matcher tag = Pattern.compile("<input\\b[^>]*>|<select\\b.*?</select>", Pattern.DOTALL).matcher(html);
        while (tag.find()) {
            String field = tag.group();
            String name = attribute(field, "name");
            boolean box = field.contains("type=\"checkbox\"") || field.contains("type=\"radio\"");
            if (name == null || box && !field.contains("checked")) {
                continue;
            }
            Matcher chosen = Pattern.compile("<option value=\"([^\"]*)\"[^>]*selected").matcher(field);
            String value = field.startsWith("<select") ? (chosen.find() ? chosen.group(1) : "") : attribute(field, "value");
            out.add(name);
            out.add(value == null ? "" : value);
        }
        return out.toArray(String[]::new);
    }

    private static String attribute(String tag, String name) {
        Matcher found = Pattern.compile("\\s" + name + "=\"([^\"]*)\"").matcher(tag);
        return found.find() ? found.group(1) : null;
    }
}
