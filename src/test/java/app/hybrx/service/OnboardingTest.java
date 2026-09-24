package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.MemorySource;
import app.hybrx.model.OnboardingStep;
import app.hybrx.model.Sex;
import app.hybrx.model.SportType;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;
import app.hybrx.repository.UserDisciplineRepository;
import app.hybrx.repository.UserGoalRepository;
import app.hybrx.service.strava.StravaProperties;
import app.hybrx.service.strava.StravaSyncService;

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
 * The guided setup: the questions after the first login, and the week of training they end with.
 *
 * <p>Registration asks for an email and a password and nothing else, deliberately — and the cost of
 * that landed on the first screen after it: a dashboard with no readiness, no load and no activities,
 * with a strip of banners on top listing chores. This walks the athlete through the answers that turn
 * that screen into their own, in the order in which the answers become useful, and finishes by asking
 * the coach for a week built from them.
 *
 * <p>What has to be true, and is what follows:
 *
 * <ul>
 *   <li><b>the step is derived, never stored.</b> The athlete can fill their profile from /profile,
 *       declare disciplines from /goals or build a schedule from /plans; a stored cursor would then ask
 *       for a weight it already has;
 *   <li><b>a question that does not apply is never asked.</b> No gym schedule for somebody who only
 *       runs, no AI plan on a deployment with no model — and neither is counted in "step 3 of 7";
 *   <li><b>two questions are required and cannot be jumped over</b>, because the plan at the end is
 *       built from them. Everything else carries a skip, and the way out is on every screen;
 *   <li><b>one definition of each rule.</b> "This profile is complete" is the same sentence the setup
 *       banner has always used, not a second opinion written for the wizard.
 * </ul>
 */
class OnboardingTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Path SERVICE = Path.of("src/main/java/app/hybrx/service/OnboardingService.java");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/hybrx/controller/OnboardingController.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V40__onboarding.sql");
    private static final Path TEMPLATES = Path.of("src/main/resources/templates/onboarding");

    /** Configured well enough for the connect button to exist; the webhook half is irrelevant here. */
    private static final StravaProperties STRAVA_CONFIGURED =
            new StravaProperties("id", "secret", null, "key", null);

    private UserAccountRepository users;
    private UserDisciplineRepository disciplines;
    private UserGoalRepository goals;
    private TrainingHistoryService history;
    private TrainingPlanService plans;
    private ProfilePhotoService photos;
    private StravaSyncService strava;
    private PlanProposalService proposals;
    private PlannedSessionService planned;
    private MemoryService memory;
    private OnboardingService onboarding;
    private UserAccount account;

    @BeforeEach
    void setUp() {
        users = mock(UserAccountRepository.class);
        disciplines = mock(UserDisciplineRepository.class);
        goals = mock(UserGoalRepository.class);
        history = mock(TrainingHistoryService.class);
        plans = mock(TrainingPlanService.class);
        photos = mock(ProfilePhotoService.class);
        strava = mock(StravaSyncService.class);
        proposals = mock(PlanProposalService.class);
        planned = mock(PlannedSessionService.class);
        memory = mock(MemoryService.class);
        onboarding = new OnboardingService(users, disciplines, goals, history, plans, photos, strava,
                STRAVA_CONFIGURED, proposals, planned, memory);

        account = new UserAccount(ATHLETE, "athlete@example.com", "hash", "Davide", Instant.now());
        when(users.findById(ATHLETE)).thenReturn(Optional.of(account));
        when(disciplines.findFor(any())).thenReturn(List.of());
        when(goals.findFor(any())).thenReturn(List.of());
        when(history.count(any())).thenReturn(0L);
        when(plans.count(any())).thenReturn(0L);
        when(photos.hasPhoto(any())).thenReturn(false);
        when(strava.connection(any())).thenReturn(null);
        when(proposals.current(any())).thenReturn(Optional.empty());
        when(proposals.isAvailable()).thenReturn(true);
        when(planned.weekAhead(any())).thenReturn(app.hybrx.dto.OpenSessions.none());
        when(memory.listAll(any())).thenReturn(List.of());
    }

    /** Everything the profile's own completeness rule wants: weight, height, sex, lifestyle, an age. */
    private void fillTheProfile() {
        account.setBirthDate(LocalDate.of(1990, 4, 2));
        account.setWeightKg(new BigDecimal("78"));
        account.setHeightCm(new BigDecimal("182"));
        account.setSex(Sex.MALE);
        account.setLifestyle(Lifestyle.ACTIVE);
    }

    private void declare(SportType... sports) {
        when(disciplines.findFor(ATHLETE)).thenReturn(java.util.Arrays.stream(sports)
                .map(sport -> new AthleteDiscipline(sport, null, 3))
                .toList());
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
     * because the account holds the answer. The same walk, one answer at a time, all the way to the end.
     */
    @Test
    @DisplayName("a question already answered elsewhere is skipped, not shown empty")
    void answersFromOtherPagesCount() {
        fillTheProfile();
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.SHAPE);

        account.setNeckCm(new BigDecimal("39"));
        account.setWaistCm(new BigDecimal("84"));
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.SPORTS);

        declare(SportType.RUNNING, SportType.STRENGTH);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.GOALS);

        when(goals.findFor(ATHLETE)).thenReturn(List.of(AthleteGoal.values()[0]));
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.GYM);

        when(plans.count(ATHLETE)).thenReturn(1L);
        // The week, immediately after the goals and the schedule it is built from - not three
        // optional screens later. See OnboardingStep.PLAN.
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.PLAN);

        when(proposals.current(ATHLETE)).thenReturn(
                Optional.of(new PlanProposalService.ProposedWeek(null, List.of(), List.of(), List.of())));
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.NOTES);

        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.CHAT_NOTE)));
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.PHOTO);

        when(photos.hasPhoto(ATHLETE)).thenReturn(true);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.SYNC);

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
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.BODY)).isEqualTo(OnboardingStep.SHAPE);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.SHAPE)).isEqualTo(OnboardingStep.SPORTS);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.SYNC)).isEqualTo(OnboardingStep.DONE);
    }

    /**
     * The gym schedule is a question about equipment, and only for people who use it.
     *
     * <p>An athlete who ticked running and nothing else has no schedule to photograph, and asking them
     * for one — then listing it as "still missing" on the closing screen — would be the setup nagging
     * about something it invented.
     */
    @Test
    @DisplayName("only an athlete who trains in a gym is asked for a schedule")
    void theGymQuestionIsConditional() {
        declare(SportType.RUNNING);
        assertThat(onboarding.appliesTo(ATHLETE, OnboardingStep.GYM)).isFalse();
        // Straight to the week: a runner has no schedule to photograph, and the schedule is the only
        // thing that ever stood between the goals and the plan.
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.GOALS)).isEqualTo(OnboardingStep.PLAN);
        assertThat(onboarding.progress(ATHLETE, OnboardingStep.GOALS).stream().map(dot -> dot.step()))
                .doesNotContain(OnboardingStep.GYM);

        declare(SportType.RUNNING, SportType.STRENGTH);
        assertThat(onboarding.appliesTo(ATHLETE, OnboardingStep.GYM)).isTrue();
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.GOALS)).isEqualTo(OnboardingStep.GYM);
    }

    /**
     * And the plan is only offered where there is something to answer it.
     *
     * <p>A step whose single button can only ever return "not available on this server" is worse than a
     * step that was never there: the athlete cannot fix an operator's missing API key, and would leave
     * the setup believing the application is broken.
     */
    @Test
    @DisplayName("with no AI provider the plan step is not part of the walk")
    void thePlanStepNeedsAProvider() {
        when(proposals.isAvailable()).thenReturn(false);

        assertThat(onboarding.appliesTo(ATHLETE, OnboardingStep.PLAN)).isFalse();
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.SYNC)).isEqualTo(OnboardingStep.DONE);
        assertThat(onboarding.progress(ATHLETE, OnboardingStep.SYNC).stream().map(dot -> dot.step()))
                .doesNotContain(OnboardingStep.PLAN);
    }

    /**
     * The circumferences are the body-fat estimate, and the formula asks a woman for one more.
     *
     * <p>Neck and waist for a man; neck, waist and hip for a woman. Calling the step answered without
     * the hip would leave a woman with three measurements taken and no percentage to show for them.
     */
    @Test
    @DisplayName("the measurements are complete when the formula has what it needs")
    void theMeasurementsFollowTheFormula() {
        account.setNeckCm(new BigDecimal("39"));
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.SHAPE))
                .as("a neck on its own estimates nothing").isFalse();

        account.setWaistCm(new BigDecimal("84"));
        account.setSex(Sex.MALE);
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.SHAPE)).isTrue();

        account.setSex(Sex.FEMALE);
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.SHAPE))
                .as("the female equation needs the hip as well").isFalse();

        account.setHipCm(new BigDecimal("96"));
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.SHAPE)).isTrue();
    }

    /**
     * The two required questions cannot be jumped over.
     *
     * <p>Typing {@code /welcome/plan} into the address bar, or arriving from a stale tab, sends the
     * athlete back to the first required question still unanswered — because the plan that step asks for
     * is built from exactly those answers, and a week shaped without them would be a week shaped from
     * nothing.
     */
    @Test
    @DisplayName("jumping ahead lands on the first required question still open")
    void theRequiredStepsGateTheRest() {
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.PLAN)).isEqualTo(OnboardingStep.BODY);

        fillTheProfile();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.PLAN)).isEqualTo(OnboardingStep.SPORTS);

        declare(SportType.RUNNING);
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.PLAN)).isNull();
    }

    /** A step never gates itself, or the screen that asks the question could not be reached. */
    @Test
    @DisplayName("the question doing the asking is never gated by its own answer")
    void aStepDoesNotGateItself() {
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.WELCOME)).isNull();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.BODY)).isNull();

        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.SHAPE))
                .as("but the screen after it is behind the gate").isEqualTo(OnboardingStep.BODY);
    }

    /**
     * The gate stands on the four figures, not on the profile's full completeness rule.
     *
     * <p>This is the trap the design has to survive. That rule also wants a lifestyle, which the screen
     * offers as optional — so a gate reading it would hand the athlete their own answers back with
     * nothing visibly wrong and no way forward. Four fields, all of them on the screen and all of them
     * marked required.
     */
    @Test
    @DisplayName("an optional field on the body screen cannot trap the athlete")
    void theGateStandsOnlyOnTheEssentials() {
        account.setBirthDate(LocalDate.of(1990, 4, 2));
        account.setWeightKg(new BigDecimal("78"));
        account.setHeightCm(new BigDecimal("182"));
        account.setSex(Sex.MALE);
        // No lifestyle: the profile is still "incomplete" by the banner's rule, deliberately.
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.BODY)).isFalse();

        assertThat(onboarding.hasEssentials(ATHLETE)).isTrue();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.SHAPE))
                .as("and the walk goes on, because the four that matter are there")
                .isNull();
    }

    /**
     * The last question is about everything the fields cannot hold, and it has to be asked.
     *
     * <p>A note the application derived for them does not answer it. The goals screen stores the
     * sentence they wrote about their training as a {@code PROFILE} note, and counting that would mean
     * an athlete who described their goals in prose was never asked about the shoulder, the night shift
     * or the gluten — the things nothing else on the walk has a field for.
     */
    @Test
    @DisplayName("only a note the athlete wrote answers the notes question")
    void aDerivedNoteDoesNotAnswerTheNotesQuestion() {
        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.PROFILE)));
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.NOTES))
                .as("their goals sentence, filed by the application").isFalse();

        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.CHAT_NOTE)));
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.NOTES)).isTrue();
    }

    /**
     * One line, one note.
     *
     * <p>Not one note holding four facts: a note is what gets recalled against a later question, so
     * "anything about this athlete's shoulder" should find the shoulder rather than a paragraph that
     * also mentions gluten and shift work. The split is the line break, which is mechanical and visible
     * while typing.
     */
    @Test
    @DisplayName("the notes screen stores one note per line")
    void everyLineIsItsOwnNote() throws IOException {
        assertThat(Files.readString(CONTROLLER, StandardCharsets.UTF_8))
                .contains("written.split(\"\\\\R\")")
                .contains("memory.addNote(userId, line.strip())");
    }

    private static app.hybrx.dto.MemoryEntry note(MemorySource source) {
        Instant noted = Instant.now();
        return new app.hybrx.dto.MemoryEntry(UUID.randomUUID(), "Spalla destra", source,
                noted, noted, null);
    }

    @Test
    @DisplayName("finishing and saying later are the same thing, and both stick")
    void closingIsIdempotent() {
        // Answered first: closing is refused while a required question is open — that refusal is
        // what stops "later" being a way out of the two questions everything else is built on.
        fillTheProfile();
        declare(SportType.RUNNING);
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

    /**
     * "Più tardi" was the way out of the two questions everything else is built on.
     *
     * <p>Reported: <i>"mi fa fare l'onboarding ma me lo fa skippare, questo non deve succedere"</i>.
     * The walk already refused to jump forward past these two; what nothing refused was leaving
     * altogether, and leaving wrote the done-date — which was the only thing between a new account and
     * a dashboard with no weight and no declared sport behind every figure on it.
     */
    @Test
    @DisplayName("the setup cannot be closed while a required question is unanswered")
    void thereIsNoWayOutOfTheRequiredQuestions() {
        assertThat(onboarding.close(ATHLETE)).as("nothing answered yet").isFalse();
        assertThat(onboarding.isOpen(ATHLETE)).isTrue();
        assertThat(account.getOnboardingDoneAt()).isNull();

        fillTheProfile();
        assertThat(onboarding.close(ATHLETE)).as("the body figures alone are not both of them").isFalse();

        declare(SportType.RUNNING);
        assertThat(onboarding.close(ATHLETE)).as("and now it is").isTrue();
        assertThat(onboarding.isOpen(ATHLETE)).isFalse();
    }

    /** Which question is owed, so the gate can send them to it rather than to the first screen. */
    @Test
    @DisplayName("it names the required question still owed, in the order they are asked")
    void itNamesTheQuestionStillOwed() {
        assertThat(onboarding.firstMissingRequired(ATHLETE)).contains(OnboardingStep.BODY);

        fillTheProfile();
        assertThat(onboarding.firstMissingRequired(ATHLETE)).contains(OnboardingStep.SPORTS);

        declare(SportType.RUNNING);
        assertThat(onboarding.firstMissingRequired(ATHLETE)).isEmpty();
    }

    /**
     * The other half of what was asked: <i>"se dopo aver fatto l'onboarding cancello qualcosa di
     * necessario ovviamente deve apparire l'alert in home come già succede"</i>. Deleting a weight
     * afterwards reopens nothing and locks nothing — it is a banner, and the setup stays closed.
     */
    @Test
    @DisplayName("deleting something necessary afterwards does not reopen the setup")
    void afterwardsItIsOnlyEverABanner() {
        fillTheProfile();
        declare(SportType.RUNNING);
        onboarding.close(ATHLETE);

        account.setWeightKg(null);

        assertThat(onboarding.firstMissingRequired(ATHLETE))
                .as("the answer really is missing again")
                .contains(OnboardingStep.BODY);
        assertThat(onboarding.isOpen(ATHLETE))
                .as("but the setup is over, and the gate reads this")
                .isFalse();
    }

    /** The progress indicator counts the questions this athlete is asked, and only those. */
    @Test
    @DisplayName("the progress indicator has one bar per question asked and marks the current one")
    void progressCountsQuestionsAsked() {
        fillTheProfile();
        declare(SportType.RUNNING);
        var progress = onboarding.progress(ATHLETE, OnboardingStep.SPORTS);

        // Eight of the nine: no gym schedule for somebody who only runs.
        assertThat(progress).hasSize(8);
        assertThat(progress.stream().map(dot -> dot.step()))
                .doesNotContain(OnboardingStep.WELCOME, OnboardingStep.DONE, OnboardingStep.GYM);
        assertThat(progress.get(0).satisfied()).as("the body figures are in").isTrue();
        assertThat(progress.get(2).current()).as("and the screen they are on is marked").isTrue();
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
     * come apart the first time one changes. This pins that the controller reaches for the same forms and
     * the same services — for the profile, the goals, the photograph and the proposed week alike.
     */
    @Test
    @DisplayName("the wizard writes through the same forms and services as the ordinary pages")
    void nothingIsReimplemented() throws IOException {
        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8);

        assertThat(controller)
                .contains("users.updateProfile(user.id(), form)")
                .contains("users.updateGoals(userId, form, ")
                .contains("photos.replace(userId, picture.contentType(), picture.content())")
                .contains("proposals.propose(userId)");
        assertThat(controller)
                .as("and the forms are seeded, or a four-field screen writes null over the rest")
                .contains("@ModelAttribute(\"bodyForm\")")
                .contains("ProfileForm.from(users.getProfile(currentUser.get().id()))");
        assertThat(Files.readString(TEMPLATES.resolve("gym.html"), StandardCharsets.UTF_8))
                .as("and the schedule is created by the ordinary endpoint, not a wizard copy of it")
                .contains("th:action=\"@{/plans}\"");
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
        String sports = Files.readString(TEMPLATES.resolve("sports.html"), StandardCharsets.UTF_8);
        String wanted = Files.readString(TEMPLATES.resolve("goals.html"), StandardCharsets.UTF_8);

        assertThat(sports)
                .as("the disciplines screen carries the goals")
                .contains("<input type=\"hidden\" th:field=\"*{goals[__${i.index}__].selected}\">")
                .contains("th:field=\"*{targetWeightKg}\"");
        assertThat(wanted)
                .as("and the goals screen carries the disciplines")
                .contains("<input type=\"hidden\" th:field=\"*{disciplines[__${i.index}__].weeklyKm}\">");
    }

    /**
     * Reading a sentence and saving it are two different acts, on two different buttons.
     *
     * <p>The free-text box lives inside the same form as the checkboxes — were it its own form, a reading
     * would come back and quietly drop whatever the athlete had ticked by hand. Which button was pressed
     * is said by {@code formaction}, an attribute rather than a script, because {@code script-src 'self'}
     * blocks inline handlers and a silently dead button is worse than no button.
     */
    @Test
    @DisplayName("the goal text is read by a second submit on the same form, not its own")
    void theGoalTextSharesTheGoalsForm() throws IOException {
        String goals = Files.readString(TEMPLATES.resolve("goals.html"), StandardCharsets.UTF_8);

        assertThat(goals).contains("formaction=@{/welcome/goals/read}");
        assertThat(goals.indexOf("name=\"goalText\""))
                .as("the box is inside the goals form, after it opens")
                .isGreaterThan(goals.indexOf("th:action=\"@{/welcome/goals}\""));
    }

    /** The required steps offer no skip, and every optional one does. */
    @Test
    @DisplayName("a skip button on every optional question and on neither required one")
    void onlyTheOptionalStepsCanBeSkipped() throws IOException {
        for (OnboardingStep step : OnboardingStep.values()) {
            if (!step.asksSomething()) {
                continue;
            }
            String template = Files.readString(
                    TEMPLATES.resolve(step.id() + ".html"), StandardCharsets.UTF_8);
            // The shared row says so in its own parameter - nav(stepId, canSkip) - because every
            // step now includes it for the "back" half. The sync screen is the exception the
            // parameter exists for: there continuing and skipping are the same act, so the endpoint
            // is on the only button there is and the row carries false.
            boolean skippable = template.contains("nav(${stepId}, true)")
                    || template.contains("/skip'}");
            assertThat(skippable).as("%s carries a skip", step).isEqualTo(!step.required());
        }
    }

    /**
     * The closing button's destination comes from the page, so it is matched against a list.
     *
     * <p>It exists because the last screen leads to the proposed week when there is one, and to the
     * dashboard otherwise. A path taken from a request and put after {@code redirect:} is exactly the
     * shape of an open redirect, and this is the assertion that stops the list being replaced by "any
     * path starting with a slash".
     */
    @Test
    @DisplayName("the way out can only lead to one of two known pages")
    void theExitIsNotAnOpenRedirect() throws IOException {
        assertThat(Files.readString(CONTROLLER, StandardCharsets.UTF_8))
                .contains("EXITS = List.of(\"/dashboard\", \"/planned\")")
                .contains("EXITS.contains(to) ? to : \"/dashboard\"");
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
                assertThat(labels).as("%s needs a name in the progress bar, a line on the welcome"
                                + " screen and a cost on the closing one", step)
                        .containsKey("onboarding." + step.id() + ".tab")
                        .containsKey("onboarding.welcome.why." + step.id())
                        .containsKey("onboarding.done.missing." + step.id());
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
     * The welcome now wins outright, because nothing competes with it any more.
     *
     * <p>It used to yield to a saved request, on the reasoning that somebody who followed a link to
     * /planned is trying to reach /planned. That reasoning was sound and the mechanism it depended on
     * was not: this deployment restarts on every release, so sessions die under an open application
     * and the request that lands on the sign-in page is an HTMX fragment or a form post rather than a
     * page. Following it afterwards produced a bare card or a 405 — <i>"quando accedo all'app mostra
     * sempre un messaggio di errore nel caricamento della pagina e appare 'torna alla Dashboard'"</i>.
     *
     * <p>Every sign-in goes to the dashboard now, or to the setup while it is still open; and since
     * round 4 of the scan nothing is saved to follow (S-192).
     */
    @Test
    @DisplayName("the login redirect goes to the dashboard, never to a saved request")
    void everySignInLandsOnTheDashboard() throws IOException {
        String handler = Files.readString(
                Path.of("src/main/java/app/hybrx/security/"
                        + "LanguageAwareAuthenticationSuccessHandler.java"),
                StandardCharsets.UTF_8);

        assertThat(handler)
                .contains("setDefaultTargetUrl(\"/dashboard\")")
                .contains("setAlwaysUseDefaultTargetUrl(true)")
                .contains("onboarding.isOpen(principal.userId())");
        assertThat(handler)
                .as("and nothing reads the saved request to decide where to go")
                .doesNotContain("requestCache.getRequest(");
    }

    /**
     * The week comes straight after the goals, which is the whole shape of the setup.
     *
     * <p>Asked for by Davide: <i>"completata la fase di onboarding dopo aver salvato il profilo deve
     * automaticamente portare alla sezione obiettivi e poi alla pianificazione settimanale"</i>. The
     * profile, the disciplines and the goals are the three answers a week is built from; a photograph,
     * a note and a connected watch are not, and three optional screens between "this is what I am
     * training for" and "here is your week" were three chances to close the setup one screen before
     * the thing it was for.
     *
     * <p>The gym schedule is the one exception and it earns it: a proposed gym session with no
     * schedule behind it is a word, which is the reason that step exists.
     */
    @Test
    @DisplayName("the goals lead to the week, with only the gym schedule in between")
    void theWeekFollowsTheGoals() {
        fillTheProfile();
        declare(SportType.RUNNING);
        when(goals.findFor(ATHLETE)).thenReturn(List.of(AthleteGoal.values()[0]));

        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.GOALS)).isEqualTo(OnboardingStep.PLAN);

        declare(SportType.RUNNING, SportType.STRENGTH);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.GOALS)).isEqualTo(OnboardingStep.GYM);
        when(plans.count(ATHLETE)).thenReturn(1L);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.GYM)).isEqualTo(OnboardingStep.PLAN);
    }

    /**
     * Filling the profile from /profile carries on into the setup instead of stopping there.
     *
     * <p>The other half of the same request. Somebody who fills their profile on its own page rather
     * than inside the wizard was redirected back to the page they had just filled in, which is the
     * setup ending in a cul-de-sac.
     *
     * <p>Only while the setup is open. An athlete who has been using the application for months and
     * comes here to correct their weight is not starting anything, and dropping them into a wizard
     * for it would be the application deciding it knows better.
     */
    @Test
    @DisplayName("saving the profile continues the setup, unless the setup is finished")
    void theProfilePageFeedsTheSetup() throws IOException {
        String controller = Files.readString(
                Path.of("src/main/java/app/hybrx/controller/ProfileController.java"),
                StandardCharsets.UTF_8);

        assertThat(controller)
                .contains("if (onboarding.isOpen(user.id())) {")
                .contains("onboarding.nextAfter(user.id(), OnboardingStep.SPORTS)");
        assertThat(controller)
                .as("and the ordinary save still lands on the profile")
                .contains("return \"redirect:/profile\";");
    }

    /** And the setup banners keep quiet while the setup itself is on screen. */
    @Test
    @DisplayName("no chore banners on top of the guided setup")
    void theBannersStayOutOfTheWay() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/hybrx/controller/ProfileSetupAdvice.java"),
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
