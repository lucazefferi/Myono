package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.annotation.Tool;

/** Regression tests for the capabilities the conversational AI is allowed to invoke. */
class AiCoachToolCatalogBoundaryTest {

    @Test
    @DisplayName("the AI catalogue is append-only for persistent memory")
    void modelCannotRewriteCloseOrDeleteExistingNotes() {
        Set<String> exposed = Stream.of(AiCoachToolCatalog.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertThat(exposed)
                .contains("saveAthleteNote", "searchTrainingMemory")
                .doesNotContain("updateAthleteNote", "closeAthleteNote", "deleteAthleteNote");
    }

    @Test
    @DisplayName("the explicit catalogue exposes reviewed reads, drafts and confirmation only")
    void operationalCapabilitiesAreExplicitlyAllowlisted() {
        Set<String> exposed = Stream.of(AiCoachToolCatalog.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertThat(exposed).containsExactlyInAnyOrder(
                "getTodayWorkout",
                "getRecentWorkouts",
                "comparePeriods",
                "getTrainingLoad",
                "getWeeklyVolumes",
                "searchTrainingMemory",
                "saveAthleteNote",
                "getWeeklyPlanContext",
                "getGymTrainingContext",
                "getNutritionContext",
                "getPlannedTraining",
                "getGymPlans",
                "draftTrainingWeek",
                "proposeGoalChanges",
                "proposeGymPlans",
                "confirmPendingChange",
                "cancelPendingChange",
                "suggestSections");
    }

    @Test
    @DisplayName("CoachTools contains business logic but declares no AI tools")
    void coachToolsDoesNotExposeSpringAiTools() {
        Set<String> accidentallyExposed = Stream.of(CoachTools.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertThat(accidentallyExposed).isEmpty();
    }

    @Test
    @DisplayName("the tool-enabled ChatClient registers only the explicit AI catalogue")
    void aiConfigRegistersOnlyAiCoachToolCatalog() throws Exception {
        String config = Files.readString(Path.of("src/main/java/app/koraei/config/AiConfig.java"));

        assertThat(config)
                .contains("AiCoachToolCatalog toolCatalog")
                .contains("defaultTools(toolCatalog)")
                .doesNotContain("defaultTools(coachTools)");
    }
}
