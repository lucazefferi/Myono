package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteDiscipline;
import app.myono.model.AthleteGoal;
import app.myono.model.Lifestyle;
import app.myono.model.MemorySource;
import app.myono.model.OnboardingStep;
import app.myono.model.Sex;
import app.myono.model.SportType;
import app.myono.model.UserAccount;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;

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
    private static final Path SERVICE = Path.of("src/main/java/app/myono/service/OnboardingService.java");
    private static final Path CONTROLLER =
            Path.of("src/main/java/app/myono/controller/OnboardingController.java");
    private static final Path MIGRATION =
            Path.of("src/main/resources/db/migration/V40__onboarding.sql");
    private static final Path TEMPLATES = Path.of("src/main/resources/templates/onboarding");

    private UserAccountRepository users;
    private UserDisciplineRepository disciplines;
    private UserGoalRepository goals;
    private TrainingHistoryService history;
    private TrainingPlanService plans;
    private MemoryService memory;
    private app.myono.repository.MacroCycleRepository macroCycles;
    private OnboardingService onboarding;
    private UserAccount account;

    @BeforeEach
    void setUp() {
        users = mock(UserAccountRepository.class);
        disciplines = mock(UserDisciplineRepository.class);
        goals = mock(UserGoalRepository.class);
        history = mock(TrainingHistoryService.class);
        plans = mock(TrainingPlanService.class);
        memory = mock(MemoryService.class);
        macroCycles = mock(app.myono.repository.MacroCycleRepository.class);
        onboarding = new OnboardingService(users, disciplines, goals, plans, memory, macroCycles);

        account = new UserAccount(ATHLETE, "athlete@example.com", "hash", "Davide", Instant.now());
        when(users.findById(ATHLETE)).thenReturn(Optional.of(account));
        when(disciplines.findFor(any())).thenReturn(List.of());
        when(goals.findFor(any())).thenReturn(List.of());
        when(history.count(any())).thenReturn(0L);
        when(plans.count(any())).thenReturn(0L);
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

    /** A plan running: the fourth required answer since 17/12. */
    private void makeAPlan() {
        when(macroCycles.countByUserIdAndStatus(ATHLETE, app.myono.model.CycleStatus.ACTIVE)).thenReturn(1L);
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
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.SPORTS);

        declare(SportType.RUNNING, SportType.STRENGTH);
        // After the disciplines the weight goal: the hours of the typical week (31/10) left on 13/11, with the hours
        // themselves. The plan is last.
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.GOALS);

        when(goals.findFor(ATHLETE)).thenReturn(List.of(AthleteGoal.values()[0]));
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.NOTES);

        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.CHAT_NOTE)));
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.SYNC);

        // Un allenamento caricato non risponde più (29/11): la risposta è la scelta dei consensi del telefono.
        when(history.count(ATHLETE)).thenReturn(4L);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.SYNC);
        account.choosePhoneReads(Instant.now());
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.WELCOME)).isEqualTo(OnboardingStep.PLAN);

        when(plans.count(ATHLETE)).thenReturn(1L);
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
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.SYNC)).isEqualTo(OnboardingStep.PLAN);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.PLAN)).isEqualTo(OnboardingStep.DONE);
    }

    /**
     * The plan section is answered by a plan or by a schedule (31/10): either is training the setup has seen made.
     * And it shows the gym schedules only to an athlete who declared the gym.
     */
    @Test
    @DisplayName("the plan section: a plan or a schedule answers it, and only a gym athlete sees the schedules")
    void thePlanSectionIsAnsweredByAPlanOrASchedule() {
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.PLAN)).isFalse();
        when(macroCycles.countByUserIdAndStatus(ATHLETE, app.myono.model.CycleStatus.ACTIVE)).thenReturn(1L);
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.PLAN)).as("un piano aperto").isTrue();
        when(macroCycles.countByUserIdAndStatus(ATHLETE, app.myono.model.CycleStatus.ACTIVE)).thenReturn(0L);
        when(plans.count(ATHLETE)).thenReturn(2L);
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.PLAN)).as("una scheda").isTrue();

        declare(SportType.RUNNING);
        assertThat(onboarding.trainsInAGym(ATHLETE)).isFalse();
        declare(SportType.RUNNING, SportType.STRENGTH);
        assertThat(onboarding.trainsInAGym(ATHLETE)).isTrue();
    }

    /**
     * The count does not change under the athlete (31/10): «Passo 1 di 7» became «Passo 3 di 8» the moment the
     * gym was ticked, because the schedule was a step of its own for gym athletes only. Now every athlete has the
     * same six (seven until the hours left, 13/11), and the schedules sit inside the last one.
     */
    @Test
    @DisplayName("the count is the same six before and after the disciplines, gym or not")
    void theCountDoesNotChangeWithTheDisciplines() {
        int before = onboarding.progress(ATHLETE, OnboardingStep.BODY).size();
        declare(SportType.RUNNING);
        assertThat(onboarding.progress(ATHLETE, OnboardingStep.GOALS)).hasSize(before);
        declare(SportType.RUNNING, SportType.STRENGTH);
        assertThat(onboarding.progress(ATHLETE, OnboardingStep.GOALS)).hasSize(before);
        assertThat(before).as("tu, cosa alleni, peso, note, sincronizza, piano").isEqualTo(6);
    }

    /**
     * The two required questions cannot be jumped over.
     *
     * <p>Typing {@code /welcome/notes} into the address bar, or arriving from a stale tab, sends the
     * athlete back to the first required question still unanswered — because everything after them is
     * read against exactly those answers.
     */
    @Test
    @DisplayName("jumping ahead lands on the first required question still open")
    void theRequiredStepsGateTheRest() {
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.NOTES)).isEqualTo(OnboardingStep.BODY);

        fillTheProfile();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.NOTES)).isEqualTo(OnboardingStep.SPORTS);

        declare(SportType.RUNNING);
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.NOTES)).isNull();
    }

    /** A step never gates itself, or the screen that asks the question could not be reached. */
    @Test
    @DisplayName("the question doing the asking is never gated by its own answer")
    void aStepDoesNotGateItself() {
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.WELCOME)).isNull();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.BODY)).isNull();

        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.SPORTS))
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
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.SPORTS))
                .as("and the walk goes on, because the four that matter are there")
                .isNull();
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
    @DisplayName("the notes screen reads one line at a time, and stores nothing as typed")
    void everyLineIsItsOwnNote() throws IOException {
        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8);
        assertThat(controller)
                .contains("written.split(\"\\\\R\")")
                .as("ogni riga, anche corta: la soglia della chat non e' per una riga scritta apposta (03/10)")
                .contains("read.add(line.strip())")
                .contains("selfReports.readEveryLine(userId, read, \"onboarding\")")
                .doesNotContain("addNote(");
        // Answered once something the athlete said is on file - read from their words - and not by
        // the goals sentence or a habit, which are the application's.
        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.PROFILE), note(MemorySource.INSIGHT)));
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.NOTES)).isFalse();
        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.SELF_REPORT)));
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.NOTES)).isTrue();
        when(memory.listAll(ATHLETE)).thenReturn(List.of(note(MemorySource.CHAT_NOTE)));
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.NOTES)).as("una nota di prima vale ancora").isTrue();
    }

    private static app.myono.dto.MemoryEntry note(MemorySource source) {
        Instant noted = Instant.now();
        return new app.myono.dto.MemoryEntry(UUID.randomUUID(), "Spalla destra", source,
                noted, noted, null);
    }

    @Test
    @DisplayName("finishing and saying later are the same thing, and both stick")
    void closingIsIdempotent() {
        // Answered first: closing is refused while a required question is open — that refusal is
        // what stops "later" being a way out of the two questions everything else is built on.
        fillTheProfile();
        declare(SportType.RUNNING);
        account.choosePhoneReads(Instant.now());
        makeAPlan();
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
        assertThat(onboarding.close(ATHLETE)).as("the phone's consents not chosen yet (29/11)").isFalse();

        account.choosePhoneReads(Instant.now());
        assertThat(onboarding.close(ATHLETE)).as("the plan not made yet (17/12)").isFalse();

        makeAPlan();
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
        assertThat(onboarding.firstMissingRequired(ATHLETE)).as("i consensi del telefono, dal 29/11")
                .contains(OnboardingStep.SYNC);

        account.choosePhoneReads(Instant.now());
        assertThat(onboarding.firstMissingRequired(ATHLETE)).as("il piano, dal 17/12").contains(OnboardingStep.PLAN);

        makeAPlan();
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
        account.choosePhoneReads(Instant.now());
        makeAPlan();
        onboarding.close(ATHLETE);

        account.setWeightKg(null);

        assertThat(onboarding.firstMissingRequired(ATHLETE))
                .as("the answer really is missing again")
                .contains(OnboardingStep.BODY);
        assertThat(onboarding.isOpen(ATHLETE))
                .as("but the setup is over, and the gate reads this")
                .isFalse();
    }

    /**
     * I consensi del telefono si scelgono, anche tutti «no» (29/11, Luca: «deve esserci una schermata obbligatoria [...] può
     * anche non accettarli nessuno, però dobbiamo farglieli inserire»): la scelta fatta li chiude, quale che sia; e chi ha
     * chiuso l'ingresso prima che la domanda ci fosse non viene riportato dentro.
     */
    @Test
    @DisplayName("i consensi del telefono si scelgono, anche tutti spenti, e chi aveva già chiuso l'ingresso non ci torna")
    void thePhoneConsentsAreChosen() {
        fillTheProfile();
        declare(SportType.RUNNING);
        when(history.count(ATHLETE)).thenReturn(3L);
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.SYNC)).as("un file caricato non è una scelta").isFalse();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.PLAN)).isEqualTo(OnboardingStep.SYNC);

        onboarding.choosePhoneReads(ATHLETE, Instant.parse("2026-11-29T18:00:00Z"));
        assertThat(onboarding.isSatisfied(ATHLETE, OnboardingStep.SYNC)).isTrue();
        assertThat(onboarding.gateBefore(ATHLETE, OnboardingStep.PLAN)).isNull();
        onboarding.choosePhoneReads(ATHLETE, Instant.parse("2026-11-30T18:00:00Z"));
        assertThat(account.getPhoneReadsChosenAt()).as("una scelta rifatta non sposta la data")
                .isEqualTo(Instant.parse("2026-11-29T18:00:00Z"));

        UserAccount before = new UserAccount(UUID.randomUUID(), "prima@example.com", "hash", "Luca", Instant.now());
        before.markOnboardingDone();
        when(users.findById(before.getId())).thenReturn(Optional.of(before));
        assertThat(onboarding.isSatisfied(before.getId(), OnboardingStep.SYNC))
                .as("chi aveva chiuso l'ingresso prima del 29/11").isTrue();
    }

    /** The progress indicator counts the questions this athlete is asked, and only those. */
    @Test
    @DisplayName("the progress indicator has one bar per question asked and marks the current one")
    void progressCountsQuestionsAsked() {
        fillTheProfile();
        declare(SportType.RUNNING);
        var progress = onboarding.progress(ATHLETE, OnboardingStep.SPORTS);

        // All six for everybody (31/10; seven until the hours left on 13/11): the gym schedules are inside the plan section.
        assertThat(progress).hasSize(6);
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
     * come apart the first time one changes. This pins that the controller reaches for the same forms and
     * the same services — for the profile, the goals and the photograph alike.
     */
    @Test
    @DisplayName("the wizard writes through the same forms and services as the ordinary pages")
    void nothingIsReimplemented() throws IOException {
        String controller = Files.readString(CONTROLLER, StandardCharsets.UTF_8);

        assertThat(controller)
                .contains("users.updateProfile(user.id(), form, BODY_FIELDS)")
                .contains("users.updateGoals(userId, form, ");
        assertThat(controller)
                .as("and the forms are seeded, or a four-field screen writes null over the rest")
                .contains("@ModelAttribute(\"bodyForm\")")
                .contains("ProfileForm.from(users.getProfile(currentUser.get().id()))");
        assertThat(Files.readString(TEMPLATES.resolve("plan.html"), StandardCharsets.UTF_8))
                .as("and the schedule is read and created by the ordinary photo endpoint and its editor")
                .contains("th:action=\"@{/plans/import(ritorno='welcome', giorni=${gymCardDays})}\"");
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
     * <p>It exists because the last screen leads to the dashboard - and, since taglio 10, «Dal profilo» and
     * «dagli obiettivi» to those two pages (until 09/10 also to the proposed week, on /planned: L7). A path taken from a request and put after {@code redirect:} is exactly the
     * shape of an open redirect, and this is the assertion that stops the list being replaced by "any
     * path starting with a slash".
     */
    @Test
    @DisplayName("the way out can only lead to one of three known pages")
    void theExitIsNotAnOpenRedirect() throws IOException {
        assertThat(Files.readString(CONTROLLER, StandardCharsets.UTF_8))
                .contains("EXITS = List.of(\"/dashboard\", \"/profile\", \"/goals\", \"/notifiche\")")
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
                // The welcome screen names the step by its tab since taglio 10 (three rows, the mock's 40),
                // so the tab is also its line there.
                assertThat(labels).as("%s needs a name in the progress bar and on the welcome screen,"
                                + " and a cost on the closing one", step)
                        .containsKey("onboarding." + step.id() + ".tab")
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
                Path.of("src/main/java/app/myono/security/"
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
     * The plan is last, after everything a plan reads (31/10, Luca: «Alla fine metti sezione per creare un piano di
     * allenamento»): the disciplines lead to the weight goal (to the week of hours until 13/11), and the sync to the plan.
     */
    @Test
    @DisplayName("the disciplines lead to the goal, and the plan comes last")
    void thePlanComesLast() {
        fillTheProfile();
        declare(SportType.RUNNING, SportType.STRENGTH);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.SPORTS)).isEqualTo(OnboardingStep.GOALS);
        assertThat(onboarding.nextAfter(ATHLETE, OnboardingStep.SYNC)).isEqualTo(OnboardingStep.PLAN);
        OnboardingStep[] all = OnboardingStep.values();
        assertThat(all[all.length - 2]).isEqualTo(OnboardingStep.PLAN);
    }

    /** And the setup banners keep quiet while the setup itself is on screen. */
    @Test
    @DisplayName("no chore banners on top of the guided setup")
    void theBannersStayOutOfTheWay() throws IOException {
        assertThat(Files.readString(
                        Path.of("src/main/java/app/myono/controller/ProfileSetupAdvice.java"),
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
