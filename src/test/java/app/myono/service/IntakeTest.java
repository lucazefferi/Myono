package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteIntake;
import app.myono.dto.AthleteIntakeForm;

/**
 * The three questions asked before anything is written for an athlete.
 *
 * <p>Asked for by Davide: <i>"quando chiedo di crearmi una scheda, un piano alimentare o un piano di
 * allenamento deve SEMPRE esserci tre fasi: 1 campo reale per descrivere che obiettivi hai (domanda
 * del coach 'cosa vorresti ottenere?'), 2 'hai infortuni pregressi o in atto o limitazioni di qualche
 * tipo?' per definire che esercizi dare, 3 'soffro di patologie alimentari, metaboliche, insuliniche o
 * allergie'"</i>.
 *
 * <p>Both generators used to work from the profile, the goals and the training history alone. An
 * injury reached them only if it happened to be in a note somebody wrote months earlier — so a
 * schedule could be produced for an athlete who had never once been asked what their body would not
 * do.
 *
 * <p>The third question survives the eating plan being removed. A metabolic or insulin condition
 * changes how hard and how long somebody can train, which is training advice; what it does not do any
 * more is feed a food plan, because there is no longer one to feed.
 */
class IntakeTest {

    /**
     * Chi scrive una scheda. Dal 28/11 è uno solo, il coach che le progetta da ogni ingresso; fino ad allora erano due
     * (la chat e la creazione guidata), e fino al 09/10 il secondo generatore era la settimana proposta (L7).
     */
    private static final Path GYM = Path.of("src/main/java/app/myono/service/GymDesigner.java");

    /**
     * An injury is a constraint, and the prompt has to say so in those terms.
     *
     * <p>Handed "shoulder operated on in 2023" beside a goal of building shoulders, a model weighs the
     * two and writes a compromise — an overhead press with a lighter load and a note to be careful.
     * There is nothing to weigh. The exercise is not available.
     */
    @Test
    @DisplayName("a declared injury reaches the prompt as a constraint, not as context")
    void anInjuryIsAConstraint() {
        StringBuilder text = new StringBuilder();

        IntakePrompt.appendTo(text, new AthleteIntake(
                "Mettere massa sulle spalle",
                "Spalla destra operata nel 2023, niente spinte sopra la testa", null, false));

        String prompt = text.toString();
        assertThat(prompt).contains("Spalla destra operata nel 2023");
        assertThat(prompt).contains("THIS IS A CONSTRAINT AND NOT CONTEXT");
        assertThat(prompt)
                .as("and the compromise a model would otherwise reach for is named and refused")
                .contains("Do not include it with a lighter load, a caution or a note to be careful");
        assertThat(prompt)
                .as("the goal is there too: the plan is for what they want, around what they cannot do")
                .contains("Mettere massa sulle spalle");
    }

    /**
     * A food condition is training information here and nothing more.
     *
     * <p>This block goes to the writer that produces training. It may not take a declared condition as an
     * opening to write about food — that is the whole reason the eating-plan generator was removed.
     */
    @Test
    @DisplayName("a declared condition may change the training, never become dietary advice")
    void aFoodConditionStaysOutOfTheFood() {
        StringBuilder text = new StringBuilder();

        IntakePrompt.appendTo(text, new AthleteIntake(
                null, null, "Diabete di tipo 1, allergia alla frutta secca", false));

        assertThat(text.toString())
                .contains("Diabete di tipo 1")
                .contains("You are writing training, not food")
                .contains("nothing here entitles you to write a diet");
    }

    /** Nothing declared means nothing said, rather than a section about a missing answer. */
    @Test
    @DisplayName("an athlete who declared nothing adds nothing to the prompt")
    void nothingDeclaredIsSilence() {
        StringBuilder text = new StringBuilder();

        IntakePrompt.appendTo(text, AthleteIntake.empty());
        IntakePrompt.appendTo(text, null);

        assertThat(text.toString()).isEmpty();
    }

    /**
     * "Nothing to declare" is an answer; an empty box is not.
     *
     * <p>The distinction is the whole reason the checkbox has a column of its own, and it is what
     * would have stood between a food plan and somebody's allergy had the generator stayed.
     */
    @Test
    @DisplayName("an empty answer and an explicit \"nothing to declare\" are different states")
    void silenceIsNotAnAnswer() {
        assertThat(AthleteIntake.empty().hasAnsweredAboutFood()).isFalse();
        assertThat(new AthleteIntake(null, null, null, true).hasAnsweredAboutFood()).isTrue();
        assertThat(new AthleteIntake(null, null, "Celiachia", false).hasAnsweredAboutFood()).isTrue();

        assertThat(new AthleteIntake(null, null, null, true).isEmpty())
                .as("having answered is not the same as having nothing on file")
                .isFalse();
    }

    /** Answers are trimmed and capped rather than refused: an answer is worth more than a column. */
    @Test
    @DisplayName("a very long answer is cut, not thrown away")
    void answersAreCappedNotRefused() {
        AthleteIntake cleaned = new AthleteIntakeForm(
                "  ", "x".repeat(AthleteIntake.MAX_LENGTH + 200), " Celiachia ", true).cleaned();

        assertThat(cleaned.intent()).as("a blank box is null, not an empty string").isNull();
        assertThat(cleaned.limitations()).hasSize(AthleteIntake.MAX_LENGTH);
        assertThat(cleaned.dietConditions()).isEqualTo("Celiachia");
        assertThat(cleaned.noDietConditions()).isTrue();
    }

    /**
     * The schedule writer asks, and is given the answers.
     *
     * <p>Read from the source because what is being pinned is that the wiring was not missed: one form
     * fragment and one prompt block, appended by the writer. The failure this guards against is
     * somebody adding a second generator and wiring only the form. On the source without its comments:
     * the sentence that explains the call is not the call.
     */
    @Test
    @DisplayName("the schedule writer reads the answers, and the schedule asks the questions")
    void theGeneratorIsWired() throws IOException {
        assertThat(Files.readString(GYM, StandardCharsets.UTF_8)
                        .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", ""))
                .as("%s reads the intake", GYM.getFileName())
                .containsPattern("IntakePrompt\\.appendTo\\(\\w+, users\\.getIntake\\(userId\\)\\);");
        /*
          Le tre domande stanno dove si chiede la scheda, e da quando si chiede mentre la si crea
          stanno li': prima erano in una carta del costruttore, cioe' su una scheda gia' esistente.
          Il frammento e' lo stesso, quindi le risposte date una volta si rileggono ovunque.
        */
        assertThat(Files.readString(
                        Path.of("src/main/resources/templates/plan/new.html"),
                        StandardCharsets.UTF_8))
                // Dal 30/11 le domande della palestra di «Nuovo piano»; dal 05/12 a schermate, con la carta delle tre domande
                // nell'ultima.
                .contains("~{fragments/gym-brief :: goal}").contains("~{fragments/intake :: card}");
        // Dal 12/12 in «Nuovo piano» la carta delle tre domande è un passo suo, dopo quelli della palestra.
        assertThat(Files.readString(Path.of("src/main/resources/templates/training/plan-new.html"), StandardCharsets.UTF_8))
                .contains("~{fragments/intake :: card}");
    }

    /**
     * The answers are stored before the model is asked, not after.
     *
     * <p>A provider that times out must not also lose the injury the athlete had just typed. They
     * answered the question; the answer is theirs whatever happens to the request.
     */
    @Test
    @DisplayName("the answers are saved before the generation that may fail")
    void theAnswersSurviveAFailedRequest() throws IOException {
        String gym = Files.readString(
                Path.of("src/main/java/app/myono/controller/TrainingPlanController.java"),
                StandardCharsets.UTF_8);

        assertThat(gym.indexOf("users.saveIntake(userId, intake);"))
                .isLessThan(gym.indexOf("builder.propose(userId, brief)"));
    }
}
