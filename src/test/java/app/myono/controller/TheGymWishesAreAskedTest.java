package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.GymBrief;
import app.myono.dto.PlanAnswers;
import app.myono.dto.PlanShape;
import app.myono.model.GymSplit;
import app.myono.model.PlanReason;
import app.myono.service.UserService;
import app.myono.view.TemplatePages;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;

/** «Come vuoi le schede?» (01/01): the muscles, the minutes and the split, as «Nuovo piano» and «Nuova scheda» ask them. */
class TheGymWishesAreAskedTest {

    private static String page(PlanShape shape, int times) {
        ExtendedModelMap model = new ExtendedModelMap();
        new GymWishesPage(mock(UserService.class)).ask(model, UUID.randomUUID(), shape, times);
        Map<String, Object> page = new HashMap<>(model);
        page.put("answers", PlanAnswers.none(UUID.randomUUID()).because(PlanReason.FIT));
        page.put("backTo", "/piani/nuovo/livello");
        page.put("backExact", true);
        page.put("stepNumber", 5);
        page.put("stepCount", 6);
        page.put("version", "g1");
        return TemplatePages.main("training/plan-gym", page);
    }

    private static List<String> all(String pattern, String page) {
        return Pattern.compile(pattern).matcher(page).results().map(found -> found.group(1)).toList();
    }

    @Test
    @DisplayName("senza una scelta: tutto il corpo, e «Scegli tu, Myono» per la durata e per la divisione")
    void myonoChooses() {
        String page = page(PlanShape.NONE, 4);
        assertThat(page).doesNotContain("??").contains("Tocca i gruppi muscolari su cui vuoi concentrarti", "Nessuno: tutto il corpo");
        assertThat(all("name=\"gymMuscles\" value=\"([A-Z_]+)\"[^>]*checked", page)).isEmpty();
        assertThat(page).containsPattern("name=\"gymMinutes\" data-steps-kept value=\"\"")
                .containsPattern("<button class=\"gw-myono\" type=\"button\" aria-pressed=\"true\"")
                .containsPattern("name=\"gymSplit\" value=\"\"[^>]* checked");
        assertThat(all("<span data-minutes=\"\\d+\">(\\d+)</span>", page)).as("le tacche con i numeri")
                .containsExactly("30", "45", "60", "75", "90", "105", "120");
        assertThat(all("<b>(\\w[^<]+)</b>", TemplatePages.element(page, "id=\"gw-divisione\""))).contains("Full body", "Upper/lower", "Push-pull-legs",
                "Un muscolo al giorno");
    }

    @Test
    @DisplayName("quello che ha scelto torna scelto, e una divisione che le sue sedute non reggono non si tocca")
    void whatWasChosenIsThere() {
        String page = page(new PlanShape(null, 5, List.of(Muscle.CHEST, Muscle.LATS), 75, GymSplit.UPPER_LOWER, null, null, null), 2);
        assertThat(all("name=\"gymMuscles\" value=\"([A-Z_]+)\"[^>]*checked", page)).containsExactlyInAnyOrder("CHEST", "LATS");
        assertThat(all("data-muscle=\"([A-Z_]+)\" class=\"is-on\"", page)).contains("CHEST", "LATS").doesNotContain("QUADRICEPS");
        assertThat(page).containsPattern("name=\"gymMinutes\" data-steps-kept[^>]*value=\"75\"").contains("circa 7 esercizi");
        assertThat(all("name=\"gymSplit\" value=\"([a-z_]+)\"[^>]*checked", page)).containsExactly("upper_lower");
        assertThat(all("name=\"gymSplit\" value=\"([a-z_]+)\"[^>]*disabled", page)).containsExactly("push_pull_legs", "by_muscle_group");
    }

    @Test
    @DisplayName("quello che arriva dal browser si legge solo se è una delle scelte")
    void onlyTheChoicesAreRead() {
        assertThat(Muscle.named(List.of("CHEST", "PIZZA", "CHEST"))).containsExactly(Muscle.CHEST);
        assertThat(Muscle.named(null)).isEmpty();
        assertThat(GymBrief.minutesFrom("75")).isEqualTo(75);
        assertThat(GymBrief.minutesFrom("77")).isNull();
        assertThat(GymBrief.minutesFrom("")).isNull();
        assertThat(GymWishesPage.splitOf("")).isNull();
        assertThat(GymWishesPage.splitOf("full_body")).isEqualTo(GymSplit.FULL_BODY);
    }
}
