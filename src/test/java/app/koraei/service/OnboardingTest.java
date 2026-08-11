package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.koraei.dto.AthleteDiscipline;
import app.koraei.model.AthleteGoal;
import app.koraei.model.Lifestyle;
import app.koraei.model.OnboardingStep;
import app.koraei.model.Sex;
import app.koraei.model.SportType;
import app.koraei.model.UserAccount;
import app.koraei.repository.UserAccountRepository;
import app.koraei.repository.UserDisciplineRepository;
import app.koraei.repository.UserGoalRepository;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The guided setup: four questions after the first login.
 *
 * <p>Registration asks for an email and a password and nothing else, deliberately — and the cost of
 * that landed on the first screen after it: a dashboard with no readiness, no load and no activities,
 * with a strip of banners on top listing chores. This walks the athlete through the four answers that
 * turn that screen into their own, in the order in which the answers become useful.
 *
 * <p>What has to be true, and is what follows:
 *
 * <ul>
 *   <li><b>the step is derived, never stored.</b> The athlete can fill their profile from /profile or
 *       declare disciplines from /goals; a stored cursor would then ask for a weight it already has;
 *   <li><b>nothing is compulsory.</b> Every screen can be left, and leaving it closes the setup rather
 *       than deferring it to the next login;
 *   <li><b>one definition of each rule.</b> "This profile is complete" is the same sentence the setup
 *       banner has always used, not a second opinion written for the wizard.
 * </ul>
 */
class OnboardingTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Path SERVICE = Path.of("src/main/java/app/koraei/service/OnboardingService.java");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/koraei/controller/OnboardingController.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V40__onboarding.sql");

    private UserAccountRepository users;
    private UserDisciplineRepository disciplines;
    private UserGoalRepository goals;
    private TrainingHistoryService history;
    private OnboardingService onboarding;
    private UserAccount account;

    @BeforeEach
    void setUp() {
        users = mock(UserAccountRepository.class);
        disciplines = mock(UserDisciplineRepository.class);
        goals = mock(UserGoalRepository.class);
        history = mock(TrainingHistoryService.class);
        onboarding = new OnboardingService(users, disciplines, goals, history);

        account = new UserAccount(ATHLETE, "athlete@example.com", "hash", "Davide", Instant.now());
        when(users.findById(ATHLETE)).thenReturn(Optional.of(account));
        when(disciplines.findFor(any())).thenReturn(List.of());
        when(goals.findFor(any())).thenReturn(List.of());
        when(history.count(any())).thenReturn(0L);
    }

    /** Everything the profile's own completeness rule wants: weight, height, sex, lifestyle, an age. */
    private void fillTheProfile() {
        account.setBirthDate(LocalDate.of(1990, 4, 2));
        account.setWeightKg(new BigDecimal("78"));
        account.setHeightCm(new BigDecimal("182"));
        account.setSex(Sex.MALE);
        account.setLifestyle(Lifestyle.ACTIVE);
    }

    @Test
    @DisplayName("a fresh account is asked the first question")
    void aFreshAccountStartsAtTheBeginning() {
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.BODY);
    }

    /**
     * The one that makes the whole design worth it.
     *
     * <p>An athlete who filled their profile from /profile last week, then opens the setup, must not be
     * asked for their weight again. Nothing recorded that they "did step one" — the step is satisfied
     * because the account holds the answer.
     */
    @Test
    @DisplayName("a question already answered elsewhere is skipped, not shown empty")
    void answersFromOtherPagesCount() {
        fillTheProfile();

        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.SPORTS);

        when(disciplines.findFor(ATHLETE))
                .thenReturn(List.of(new AthleteDiscipline(SportType.RUNNING, new BigDecimal("40"), 3)));
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.GOALS);

        when(goals.findFor(ATHLETE)).thenReturn(List.of(AthleteGoal.values()[0]));
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.DATA);

        when(history.count(ATHLETE)).thenReturn(4L);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.DONE);
    }

    /**
     * Answering a question moves forwards, never back to it.
     *
     * <p>The step just finished is passed in, so the search starts after it. Without that, a screen
     * whose answer the athlete left blank would send them straight back to itself — a loop with a
     * "Continue" button on it.
     */
    @Test
    @DisplayName("a question left blank still moves on rather than asking again")
    void aSkippedAnswerDoesNotLoop() {
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.BODY)).isEqualTo(OnboardingStep.SPORTS);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.SPORTS)).isEqualTo(OnboardingStep.GOALS);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.DATA)).isEqualTo(OnboardingStep.DONE);
    }

    /** Any workout at all answers the data question, whichever way it arrived. */
    @Test
    @DisplayName("one workout in the account answers the last question")
    void anyWorkoutAnswersTheDataQuestion() {
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.DATA)).isFalse();

        when(history.count(ATHLETE)).thenReturn(1L);
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.DATA)).isTrue();
    }

    @Test
    @DisplayName("finishing and saying later are the same thing, and both stick")
    void closingIsIdempotent() {
        assertThat(onboarding.isOpen(ATHLETE)).isTrue();

        onboarding.close(ATHLETE);
        Instant first = account.getOnboardingDoneAt();
        assertThat(onboarding.isOpen(ATHLETE)).isFalse();

        onboarding.close(ATHLETE);
        assertThat(account.getOnboardingDoneAt())
                .as("closing twice - the back button, a double tap - must not move the date")
                .isEqualTo(first);

        onboarding.reopen(ATHLETE);
        assertThat(onboarding.isOpen(ATHLETE)).isTrue();
    }

    /** The progress indicator counts the questions, and only the questions. */
    @Test
    @DisplayName("the progress indicator has one dot per question and marks the current one")
    void progressCountsQuestionsOnly() {
        fillTheProfile();
        var progress = onboarding.progress(ATHLETE, OnboardingStep.SPORTS);

        assertThat(progress).hasSize(OnboardingStep.asking()).hasSize(4);
        assertThat(progress.stream().map(dot -> dot.step()))
                .doesNotContain(OnboardingStep.WELCOME, OnboardingStep.DONE);
        assertThat(progress.get(0).satisfied()).as("the body figures are in").isTrue();
        assertThat(progress.get(1).current()).as("and the screen they are on is marked").isTrue();
    }

    /**
     * The completeness rule is the profile's own, not a copy.
     *
     * <p>Two definitions of "this profile is complete" would drift, and the visible symptom would be a
     * banner nagging about a profile the setup calls finished.
     */
    @Test
    @DisplayName("the body question uses the profile's own completeness rule")
    void oneDefinitionOfComplete() throws IOException {
        assertThat(Files.readString(SERVICE, StandardCharsets.UTF_8))
                .contains("!AthleteProfile.from(require(userId)).isIncomplete()");
    }

    /**
     * The saving is done by the services the ordinary pages use.
     *
     * <p>A wizard with its own copy of "how to save a profile" is a second set of rules, and the two
     * come apart the first time one changes. This pins that the controller reaches for the same forms
     * and the same service.
     */
    @Test
    @DisplayName("the wizard writes through the same forms and service as the ordinary pages")
    void nothingIsReimplemented() throws IOException {
        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8);

        assertThat(controller)
                .contains("users.updateProfile(user.id(), form)")
                .contains("users.updateGoals(userId, form)");
        assertThat(controller)
                .as("and the forms are seeded, or a four-field screen writes null over the rest")
                .contains("@ModelAttribute(\"bodyForm\")")
                .contains("ProfileForm.from(users.getProfile(currentUser.get().id()))");
    }

    /**
     * The two screens that share one form object each carry the other's half.
     *
     * <p>This is the trap the whole design has to survive: disciplines and goals are stored together,
     * so a post from the disciplines screen that omitted the goals would arrive as "every goal
     * unticked" and clear them. Both templates send the other half as hidden fields.
     */
    @Test
    @DisplayName("neither half of the goals form can erase the other")
    void oneHalfDoesNotEraseTheOther() throws IOException {
        String sports = Files.readString(
                Path.of("src/main/resources/templates/onboarding/sports.html"), StandardCharsets.UTF_8);
        String wanted = Files.readString(
                Path.of("src/main/resources/templates/onboarding/goals.html"), StandardCharsets.UTF_8);

        assertThat(sports)
                .as("the disciplines screen carries the goals")
                .contains("<input type=\"hidden\" th:field=\"*{goals[__${i.index}__].selected}\">")
                .contains("th:field=\"*{targetWeightKg}\"");
        assertThat(wanted)
                .as("and the goals screen carries the disciplines")
                .contains("<input type=\"hidden\" th:field=\"*{disciplines[__${i.index}__].weeklyKm}\">");
    }

    /** Every step is written in both languages, tab and heading alike. */
    @ParameterizedTest
    @DisplayName("every step is translated")
    @EnumSource(OnboardingStep.class)
    void everyStepIsTranslated(OnboardingStep step) throws IOException {
        for (String bundle : new String[] {"/messages.properties", "/messages_it.properties"}) {
            Properties labels = bundle(bundle);
            assertThat(labels).as("%s in %s", step, bundle)
                    .containsKey("onboarding." + step.id() + ".title")
                    .containsKey("onboarding." + step.id() + ".heading");
            if (step.asksSomething()) {
                assertThat(labels).as("%s needs a name in the progress bar", step)
                        .containsKey("onboarding." + step.id() + ".tab");
            }
        }
    }

    /**
     * Existing accounts are not sent through a first-run wizard.
     *
     * <p>They have been using the application for weeks. The migration backfills them as done, and this
     * is the assertion that stops somebody "tidying" that line away.
     */
    @Test
    @DisplayName("the migration closes the setup for accounts that already exist")
    void existingAccountsAreLeftAlone() throws IOException {
        assertThat(Files.readString(MIGRATION, StandardCharsets.UTF_8))
                .contains("UPDATE users SET onboarding_done_at = now() WHERE onboarding_done_at IS NULL");
    }

    /**
     * A deep link still wins over the welcome.
     *
     * <p>Somebody who followed a link to /planned and was asked to sign in is trying to reach /planned.
     * Dropping them into a wizard would be the application deciding it knows better on the one journey
     * where it plainly does not.
     */
    @Test
    @DisplayName("the login redirect yields to a saved request")
    void aDeepLinkBeatsTheWelcome() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/koraei/security/"
                                + "LanguageAwareAuthenticationSuccessHandler.java"),
                        StandardCharsets.UTF_8))
                .contains("requestCache.getRequest(request, response) == null")
                .contains("onboarding.isOpen(principal.userId())");
    }

    /** And the setup banners keep quiet while the setup itself is on screen. */
    @Test
    @DisplayName("no chore banners on top of the guided setup")
    void theBannersStayOutOfTheWay() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/koraei/controller/ProfileSetupAdvice.java"),
                        StandardCharsets.UTF_8))
                .contains("request.getContextPath() + \"/welcome\"");
    }

    private static Properties bundle(String resource) throws IOException {
        Properties properties = new Properties();
        try (InputStream stream = OnboardingTest.class.getResourceAsStream(resource)) {
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return properties;
    }
}
