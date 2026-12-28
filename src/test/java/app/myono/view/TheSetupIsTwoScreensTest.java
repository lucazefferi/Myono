package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.GoalsForm;
import app.myono.model.AthleteGoal;
import app.myono.model.Experience;
import app.myono.model.OnboardingStep;
import app.myono.model.SportType;
import app.myono.repository.UserGoalRepository.SelectedGoal;

/**
 * <b>The setup is two screens, and «Indietro» is always the one before</b> (28/12). The testers: «Dobbiamo snellire, snellire,
 * snellire», and going back restarted it from the beginning. Davide: «premendo indietro [...] deve rimandare alla sezione
 * precedente con salvato già quello che aveva scritto prima l'utente», «L'onboarding di adesso togli il piano di allenamento»,
 * and «bisogna snellire al massimo il più possibile qualsiasi processo».
 *
 * <p>The pages are the real ones, drawn by the real controller ({@link OnboardingPages}).
 */
class TheSetupIsTwoScreensTest {

    @Test
    @DisplayName("due schermate, e niente di quello che si può chiedere dopo")
    void thereAreTwo() {
        assertThat(OnboardingStep.values()).containsExactly(OnboardingStep.BODY, OnboardingStep.SPORTS);
        String both = LayoutPages.main(new OnboardingPages().page(OnboardingStep.BODY))
                + LayoutPages.main(new OnboardingPages().page(OnboardingStep.SPORTS));
        assertThat(both).doesNotContain("lifestyle").doesNotContain("weeklyKm").doesNotContain("paceOneKm")
                .doesNotContain("targetWeightKg").doesNotContain("<textarea").doesNotContain("<select");
    }

    @ParameterizedTest
    @EnumSource(OnboardingStep.class)
    @DisplayName("ogni schermata: a che punto si è, una domanda, una riga, un comando pieno, e l'indietro verso quella prima")
    void everyScreenKnowsWhereItIs(OnboardingStep step) {
        String page = new OnboardingPages().page(step);
        String main = LayoutPages.main(page);
        int number = step.ordinal() + 1;
        assertThat(main).contains("<p class=\"sr-only\">Passo " + number + " di 2</p>").doesNotContain("??");
        String bars = main.substring(main.indexOf("<ol class=\"dash-progress\""), main.indexOf("</ol>"));
        assertThat(bars.split("<li", -1).length - 1).isEqualTo(2);
        assertThat(bars.split("is-done", -1).length - 1).isEqualTo(number - 1);
        assertThat(bars).containsOnlyOnce("is-current");
        assertThat(main.split("<h1", -1).length - 1).as("un titolo solo").isEqualTo(1);
        assertThat(main).containsOnlyOnce("class=\"page-top-meta\"").containsOnlyOnce("btn-primary");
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
            assertThat(back.substring(0, back.indexOf('>'))).contains("data-back-exact").contains("href=\"/welcome/body\"");
        }
    }

    @ParameterizedTest
    @EnumSource(OnboardingStep.class)
    @DisplayName("ogni modulo tiene quello che si scrive; dopo un rifiuto vince la pagina")
    void everyScreenKeepsWhatIsTyped(OnboardingStep step) {
        String form = form(LayoutPages.main(new OnboardingPages().page(step)));
        assertThat(form).contains("data-steps-keep").contains("data-steps-ends").contains("action=\"/welcome/" + step.id() + "\"")
                .as("aperta con un GET vince quello che si è scritto").doesNotContain("data-steps-fresh");
        assertThat(form(LayoutPages.main(OnboardingPages.render(new OnboardingPages().post("/welcome/" + step.id())))))
                .contains("data-steps-fresh=\"true\"");
    }

    @Test
    @DisplayName("avanti va alle discipline, e da lì si entra in Home con l'ingresso chiuso")
    void forwardIsTheNextScreen() {
        OnboardingPages pages = new OnboardingPages();
        assertThat(to(pages.post("/welcome/body", "weightKg", "62,5", "heightCm", "168", "sex", "female")))
                .isEqualTo("/welcome/sports");
        verify(pages.onboarding, never()).close(any());
        assertThat(to(pages.post("/welcome/sports", "disciplines[0].selected", "true", "level", "JUST_STARTED")))
                .isEqualTo("/dashboard");
        verify(pages.onboarding).close(OnboardingPages.ATHLETE);
    }

    @Test
    @DisplayName("senza una disciplina, o senza dire da quanto, non si entra: la frase, in vista, e quello che era spuntato")
    void bothAnswersAreNeeded() {
        OnboardingPages pages = new OnboardingPages();
        assertThat(LayoutPages.main(OnboardingPages.render(pages.post("/welcome/sports", "level", "ONE_TO_TWO"))))
                .contains("Scegli almeno una disciplina.").contains("data-arrive-here")
                .containsPattern("value=\"ONE_TO_TWO\"[^>]* checked");
        for (String level : List.of("", "OVER_FIVE", "scritto a mano")) {
            String page = LayoutPages.main(OnboardingPages.render(
                    pages.post("/welcome/sports", "disciplines[0].selected", "true", "level", level)));
            assertThat(page).as(level).contains("Scegli anche da quanto ti alleni.")
                    .containsPattern("name=\"disciplines\\[0\\]\\.selected\"[^>]* checked");
        }
        verify(pages.users, never()).updateDisciplines(any(), any(), any());
        verify(pages.onboarding, never()).close(any());
    }

    @Test
    @DisplayName("una risposta sola vale per ogni disciplina spuntata")
    void oneAnswerForEveryDiscipline() {
        OnboardingPages pages = new OnboardingPages();
        int gym = SportType.declarable().indexOf(SportType.STRENGTH);
        pages.post("/welcome/sports", "disciplines[0].selected", "true", "disciplines[" + gym + "].selected", "true",
                "level", "TWO_TO_FOUR");
        ArgumentCaptor<GoalsForm> sent = ArgumentCaptor.forClass(GoalsForm.class);
        verify(pages.users).updateDisciplines(eq(OnboardingPages.ATHLETE), sent.capture(), eq(AthleteDiscipline.Asked.LEVEL));
        assertThat(sent.getValue().selectedDisciplines()).extracting(AthleteDiscipline::sport)
                .containsExactly(SportType.RUNNING, SportType.STRENGTH);
        assertThat(sent.getValue().selectedDisciplines()).allSatisfy(one ->
                assertThat(one.level().experience()).isEqualTo(Experience.TWO_TO_FOUR));
    }

    @Test
    @DisplayName("il cancello: con la prima domanda aperta si torna lì, e un nome di prima va alla porta")
    void theGateSendsBack() {
        OnboardingPages pages = new OnboardingPages();
        when(pages.onboarding.gateBefore(OnboardingPages.ATHLETE, OnboardingStep.SPORTS)).thenReturn(OnboardingStep.BODY);
        assertThat(to(pages.get("/welcome/sports"))).isEqualTo("/welcome/body");
        for (String before : List.of("plan", "goals", "notes", "done")) {
            assertThat(to(pages.get("/welcome/" + before))).as("una schermata di prima").isEqualTo("/welcome");
        }
        when(pages.onboarding.resumeAt(OnboardingPages.ATHLETE)).thenReturn(OnboardingStep.SPORTS);
        assertThat(to(pages.get("/welcome"))).isEqualTo("/welcome/sports");
        when(pages.onboarding.isOpen(OnboardingPages.ATHLETE)).thenReturn(false);
        assertThat(to(pages.get("/welcome"))).isEqualTo("/dashboard");
    }

    /**
     * An account in the middle of the setup of before, with its kilometres and a weight goal: this screen
     * asks for none of the figures, and a post without a field leaves it as it is stored (the form is seeded before it binds).
     */
    @Test
    @DisplayName("quello che la schermata non chiede resta com'era: i km, i massimali, gli obiettivi, il peso target")
    void whatIsNotAskedStays() {
        GoalsForm stored = GoalsForm.of(List.of(new SelectedGoal(AthleteGoal.WEIGHT_LOSS, null, null, null)),
                new BigDecimal("58.5"),
                List.of(new AthleteDiscipline(SportType.RUNNING, new BigDecimal("35.5"), 4,
                                new AthleteDiscipline.Level(3, 285, 300, null, null)),
                        new AthleteDiscipline(SportType.TRAIL, null, 1),
                        new AthleteDiscipline(SportType.STRENGTH, null, 3,
                                new AthleteDiscipline.Level(2, null, null, new BigDecimal("110"), new BigDecimal("80")))));
        OnboardingPages pages = new OnboardingPages();
        when(pages.users.getGoalsForm(OnboardingPages.ATHLETE)).thenReturn(stored);
        String page = LayoutPages.main(pages.page(OnboardingStep.SPORTS));
        assertThat(page).containsPattern("value=\"TWO_TO_FOUR\"[^>]* checked");

        pages.post("/welcome/sports", fieldsOf(page.substring(page.indexOf("<form"), page.indexOf("</form>"))));

        ArgumentCaptor<GoalsForm> sent = ArgumentCaptor.forClass(GoalsForm.class);
        verify(pages.users).updateDisciplines(eq(OnboardingPages.ATHLETE), sent.capture(), any());
        assertThat(sent.getValue().selected()).isEqualTo(stored.selected());
        assertThat(sent.getValue().getTargetWeightKg()).isEqualByComparingTo("58.5");
        List<AthleteDiscipline> back = sent.getValue().selectedDisciplines();
        assertThat(back).extracting(AthleteDiscipline::sport)
                .containsExactlyInAnyOrder(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH);
        AthleteDiscipline running = back.stream().filter(one -> one.sport() == SportType.RUNNING).findFirst().orElseThrow();
        assertThat(running.weeklyKm()).isEqualByComparingTo("35.5");
        assertThat(running.weeklySessions()).isEqualTo(4);
        assertThat(running.level().paceOneKm()).isEqualTo(285);
    }

    @Test
    @DisplayName("il livello detto disciplina per disciplina resta, se la risposta è quella che la pagina mostrava; una nuova vale per tutte")
    void aLevelOfBeforeStays() {
        OnboardingPages pages = new OnboardingPages();
        // A new form at every read, as the service gives: the one of a request is written over by what is posted.
        when(pages.users.getGoalsForm(OnboardingPages.ATHLETE)).thenAnswer(read -> GoalsForm.of(List.of(), null, List.of(
                new AthleteDiscipline(SportType.RUNNING, null, 4, new AthleteDiscipline.Level(7, null, null, null, null)),
                new AthleteDiscipline(SportType.STRENGTH, null, 3, new AthleteDiscipline.Level(0, null, null, null, null)))));
        assertThat(LayoutPages.main(pages.page(OnboardingStep.SPORTS))).as("«più di 5 anni» si vede come «Da anni»")
                .containsPattern("value=\"TWO_TO_FOUR\"[^>]* checked");
        int walk = SportType.declarable().indexOf(SportType.WALKING);

        pages.post("/welcome/sports", "disciplines[" + walk + "].selected", "true", "level", "TWO_TO_FOUR");
        pages.post("/welcome/sports", "level", "JUST_STARTED");

        ArgumentCaptor<GoalsForm> sent = ArgumentCaptor.forClass(GoalsForm.class);
        verify(pages.users, times(2)).updateDisciplines(eq(OnboardingPages.ATHLETE), sent.capture(), any());
        assertThat(bands(sent.getAllValues().get(0))).containsEntry(SportType.RUNNING, Experience.OVER_FIVE)
                .containsEntry(SportType.STRENGTH, Experience.UNDER_A_YEAR).containsEntry(SportType.WALKING, Experience.TWO_TO_FOUR);
        assertThat(bands(sent.getAllValues().get(1)).values()).as("cambiata").containsOnly(Experience.JUST_STARTED);
    }

    private static Map<SportType, Experience> bands(GoalsForm form) {
        return form.selectedDisciplines().stream()
                .collect(Collectors.toMap(AthleteDiscipline::sport, one -> one.level().experience()));
    }

    @Test
    @DisplayName("una disciplina già scelta che non è fra le cinque ha la sua tessera, accesa: si può togliere")
    void aDisciplineOfBeforeHasItsTile() {
        OnboardingPages pages = new OnboardingPages();
        int trail = SportType.declarable().indexOf(SportType.TRAIL);
        assertThat(LayoutPages.main(pages.page(OnboardingStep.SPORTS))).doesNotContain("disciplines[" + trail + "].selected");
        when(pages.users.getGoalsForm(OnboardingPages.ATHLETE)).thenReturn(GoalsForm.of(List.of(), null,
                List.of(new AthleteDiscipline(SportType.TRAIL, null, 1))));
        assertThat(LayoutPages.main(pages.page(OnboardingStep.SPORTS)))
                .containsPattern("name=\"disciplines\\[" + trail + "\\]\\.selected\"[^>]* checked");
    }

    @Test
    @DisplayName("un comando dell'ingresso di prima, da una pagina rimasta aperta, riporta alla porta e non a un errore")
    void aCommandOfBeforeGoesToTheDoor() {
        OnboardingPages pages = new OnboardingPages();
        for (String before : List.of("goals", "goals/read", "notes", "plan/ai", "sync", "sync/lettura/passi", "notes/skip", "close")) {
            assertThat(to(pages.post("/welcome/" + before))).as(before).isEqualTo("/welcome");
        }
    }

    private static String form(String main) {
        String form = main.substring(main.indexOf("<form"));
        return form.substring(0, form.indexOf('>'));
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
