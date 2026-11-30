package app.myono.service;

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

    /**
     * Notes are read-only to the model: it may search them, since 03/10 propose closing one and since
     * 04/11 propose rewriting one (DA-FARE §54), both for the athlete to confirm, nothing else - not
     * write a new one ({@code saveAthleteNote} went with «Ricorda questo», DECISIONI 2026-10-03 (31)),
     * not delete one. <b>Scan S-100.</b> {@code delete_user_note} deleted every
     * note a search returned under one confirmation - "il ginocchio è guarito" took "operato al
     * menisco" and "asma da sforzo" with it, three of three - while the security rule in the prompt
     * and {@code MODELLO.md} both said the model could not delete a note. The athlete deletes from
     * the notes page, which the coach opens with {@code suggestSections}.
     */
    @Test
    @DisplayName("the AI catalogue exposes no way to write, change or delete a note; closing and rewriting are proposals")
    void existingNotesAreReadOnlyToTheModel() {
        Set<String> exposed = Stream.of(AiCoachToolCatalog.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertThat(exposed)
                .contains("searchTrainingMemory", "proposeNoteClosed", "proposeNoteRewrite")
                .doesNotContain("saveAthleteNote", "updateAthleteNote", "closeAthleteNote", "deleteAthleteNote",
                        "deleteUserNote");
    }

    /**
     * <b>The weight tool tells the model the window it reads</b> (04/10). It said «the athlete's
     * weigh-ins over the last six months» and returned the chart's readings: 120 days, at most the
     * latest 40 - to somebody who weighs in every morning, forty days. Luca, offered a coach window of
     * its own: <i>«lascia 120»</i>. So the sentence changes and the reading does not, and the numbers in
     * the sentence are the constants {@code readingsOnChart} uses.
     */
    @Test
    @DisplayName("getWeightHistory says the window it reads: 120 days, at most the latest 40")
    void theWeightToolSaysItsWindow() throws Exception {
        Method tool = Stream.of(AiCoachToolCatalog.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("getWeightHistory"))
                .findFirst().orElseThrow();
        String description = tool.getAnnotation(Tool.class).description();

        assertThat(description)
                .contains("the last " + WeightLogService.DAYS_ON_CHART + " days, at most the "
                        + WeightLogService.MOST_POINTS + " most recent")
                .doesNotContain("weigh-ins over the last six months");
        assertThat(WeightLogService.DAYS_ON_CHART).isEqualTo(120);
    }

    /**
     * Lo strumento dei periodi dice al coach quali quindici elenca (28/11): i più recenti, e i più vecchi solo con il
     * parametro per le domande sull'inizio. Senza la frase il coach non sa che il parametro c'è.
     */
    @Test
    void thePeriodToolSaysWhichFifteenItLists() throws Exception {
        Method tool = Stream.of(AiCoachToolCatalog.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("getWorkoutsBetween"))
                .findFirst().orElseThrow();

        assertThat(tool.getAnnotation(Tool.class).description()).contains("the NEWEST of the period first")
                .contains("with oldestFirst true the oldest - only for a question about how they began");
        assertThat(Stream.of(tool.getParameters()).map(parameter -> parameter.getName())).contains("oldestFirst");
    }

    /**
     * <b>Scan S-099.</b> No tool applies or cancels a pending change: the athlete's yes or no to a
     * summary already shown is resolved by the server before the model ({@code CoachActionTurns}),
     * so a confirmation tool could only ever succeed in the wrong case - a proposal and its
     * confirmation in the same turn, a "sì" to a question asked in prose, an "ok" in a caption.
     */
    @Test
    @DisplayName("the explicit catalogue exposes reviewed reads and drafts only")
    void operationalCapabilitiesAreExplicitlyAllowlisted() {
        Set<String> exposed = Stream.of(AiCoachToolCatalog.class.getDeclaredMethods())
                .filter(method -> method.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertThat(exposed).containsExactlyInAnyOrder(
                "getTodayWorkout",
                "proposeWorkoutFromPhoto",
                "getRecentWorkouts",
                "getWorkoutLaps",
                "getWorkoutAnalysis",
                "getWorkoutsBetween",
                "comparePeriods",
                "getTrainingLoad",
                "getWeeklyVolumes",
                "searchTrainingMemory",
                "getWeeklyPlanContext",
                "getGymTrainingContext",
                "getNutritionContext",
                "getPlannedTraining",
                "getGymPlans",
                // 31/10: una scheda qualunque letta per intero, e il carico proposto con «Applica».
                "getSchedule",
                "proposeLoadChange",
                "getRecordsAndRaces",
                "getCheckInHistory",
                "getInjuryHistory",
                "getWeightHistory",
                "getPreparationBlock",
                "getExerciseHistory",
                "proposeNoteClosed",
                "proposeGoalChanges",
                "proposeGymPlans",
                "proposePlannedSessionChange",
                "proposeWeekRearrangement",
                "proposeUndoRearrangement",
                "proposeAthleteEvent",
                "reportPain",
                "reportDoms",
                "markLivesWithInjury",
                "proposeInjury",
                // 04/11 (DA-FARE §54): quello che l'atleta fa a mano, proposto e scritto solo al sì.
                "proposeInjuryHealed",
                "proposePainGone",
                // 16/11: «com'è adesso?» con i tre bottoni; la domanda la scrive Java, e non scrive niente fino al tocco.
                "askHowItIsNow",
                "proposeNoteRewrite",
                "proposeRaceResult",
                "proposeWeighIn",
                // 04/11, il secondo giro: spostare una data, rimettere o cambiare una seduta, un piano in pausa o chiuso,
                // un allenamento scritto senza foto, un esercizio di una scheda. Togliere una data o un piano no.
                "proposeEventChange",
                "proposeSessionChange",
                "proposePlanChange",
                "proposeManualWorkout",
                "proposeCardExercise",
                // 07/11: dei test sostituiti con le sedute normali, con un sì.
                "proposeTestReplacement",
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
        String config = Files.readString(Path.of("src/main/java/app/myono/config/AiConfig.java"));

        assertThat(config)
                .contains("AiCoachToolCatalog toolCatalog")
                .contains("defaultTools(toolCatalog)")
                .doesNotContain("defaultTools(coachTools)");
    }
}
