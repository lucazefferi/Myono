package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;

/** Regression tests for the capabilities the conversational AI is allowed to invoke. */
class AiCoachToolCatalogBoundaryTest {

    @Test
    @DisplayName("the AI catalogue exposes only the reviewed deletion path for existing notes")
    void modelGetsOneNarrowMemoryDeletionCapability() throws Exception {
        Set<String> exposed = Stream.of(AiCoachToolCatalog.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertThat(exposed)
                .contains("saveAthleteNote", "searchTrainingMemory", "deleteUserNote")
                .doesNotContain("updateAthleteNote", "closeAthleteNote", "deleteAthleteNote");

        Method deletion = AiCoachToolCatalog.class.getDeclaredMethod(
                "deleteUserNote", String.class, String.class, ToolContext.class);
        assertThat(deletion.getAnnotation(Tool.class).name()).isEqualTo("delete_user_note");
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
                "deleteUserNote",
                "getWeeklyPlanContext",
                "getGymTrainingContext",
                "getNutritionContext",
                "getPlannedTraining",
                "getGymPlans",
                "draftTrainingWeek",
                "proposeGoalChanges",
                "proposeGymPlans",
                "proposePlannedSessionChange",
                "proposeWeekRearrangement",
                "proposeUndoRearrangement",
                "proposeAthleteEvent",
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
        String config = Files.readString(Path.of("src/main/java/app/hybrx/config/AiConfig.java"));

        assertThat(config)
                .contains("AiCoachToolCatalog toolCatalog")
                .contains("defaultTools(toolCatalog)")
                .doesNotContain("defaultTools(coachTools)");
    }
}
