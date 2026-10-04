package app.hybrx.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.AthleteProfile;
import app.hybrx.exception.NotFoundException;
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

/**
 * The guided setup: which question comes next, which ones this athlete is asked at all, and when to
 * stop asking.
 *
 * <p><b>The step is derived, never stored.</b> A stored cursor is the obvious design and it drifts: the
 * athlete can fill their profile from /profile, declare disciplines from /goals, build a schedule from
 * /plans or connect Strava from the dashboard, and a wizard that remembered "you are on step 2" would
 * then ask for a weight it already has. Reading the account each time costs a handful of small queries
 * on a page nobody opens twice, and it can never be wrong.
 *
 * <p>The only thing stored is whether the setup is open at all — {@code onboarding_done_at}, null while
 * it is. It is written by finishing, from the last screen, which since 30/08 is the only way the setup
 * closes (DECISIONI 30/08, «Dalla configurazione non si esce più a metà»): it means "do not put this in
 * front of me again", whatever optional step was left for later. What is still missing keeps being said
 * by the setup banners, which is their job.
 *
 * <p>Three rules shape the walk, and each answers a way the first version could go wrong:
 *
 * <ul>
 *   <li><b>a satisfied question is skipped</b>, never shown empty — the reason the step is derived;
 *   <li><b>a question that does not apply is not asked.</b> The gym schedule is a question about
 *       equipment an athlete who runs does not use, and the AI plan cannot be offered on a deployment
 *       with no model configured. Both are left out of the walk and out of the progress indicator, so
 *       nobody counts eight dots and answers seven;
 *   <li><b>two questions are required</b> — the body figures and the disciplines — and the setup will
 *       not jump past them, nor close before they are answered (DECISIONI 30/08, «Dalla configurazione non
 *       si esce più a metà»): right after the goals the setup asks the coach for a week of training, and a
 *       week built with no weight and no declared sport is a week built on nothing.
 * </ul>
 *
 * <p>Every optional step has «Lo inserisco dopo» on it, which moves on and leaves the setup running; what
 * skipping costs is said on the last screen, in the terms it costs: without a target there are no
 * percentages, without the three circumferences there is a BMI but no body-fat estimate.
 */
@Service
public class OnboardingService {

    private final UserAccountRepository users;
    private final UserDisciplineRepository disciplines;
    private final UserGoalRepository goals;
    private final TrainingHistoryService history;
    private final TrainingPlanService plans;
    private final ProfilePhotoService photos;
    private final StravaSyncService strava;
    private final StravaProperties stravaProperties;
    private final PlanProposalService proposals;
    private final PlannedSessionService planned;
    private final MemoryService memory;

    /**
     * Eleven collaborators, and every one of them answers exactly one question: "has this already been
     * done?". None of the work is here — the setup owns no data of its own, which is the whole design.
     */
    public OnboardingService(UserAccountRepository users, UserDisciplineRepository disciplines,
            UserGoalRepository goals, TrainingHistoryService history, TrainingPlanService plans,
            ProfilePhotoService photos, StravaSyncService strava, StravaProperties stravaProperties,
            PlanProposalService proposals, PlannedSessionService planned, MemoryService memory) {
        this.users = users;
        this.disciplines = disciplines;
        this.goals = goals;
        this.history = history;
        this.plans = plans;
        this.photos = photos;
        this.strava = strava;
        this.stravaProperties = stravaProperties;
        this.proposals = proposals;
        this.planned = planned;
        this.memory = memory;
    }

    /**
     * Whether the guided setup is still open for this athlete.
     *
     * <p>Also what the gate reads before it holds a new account inside the walk. False the moment the
     * setup is closed — finished, from the last screen — and from then on what is missing is said by the
     * banners rather than blocking anything, which is the difference between a first run and an
     * athlete who deleted a weight six months in.
     */
    @Transactional(readOnly = true)
    public boolean isOpen(UUID userId) {
        return require(userId).getOnboardingDoneAt() == null;
    }

    /**
     * The first step that still has something to ask, or {@link OnboardingStep#DONE}.
     *
     * <p>Called with the step the athlete has just finished, so the answer is always <em>forwards</em>:
     * a weight typed into step BODY leaves that step complete and the next unanswered one is SHAPE.
     * Passing WELCOME asks "where should this athlete start", which is the same question.
     *
     * <p>Steps already satisfied are skipped rather than shown empty, and steps that do not apply to
     * this athlete are skipped whether they are satisfied or not.
     */
    @Transactional(readOnly = true)
    public OnboardingStep nextAfter(UUID userId, OnboardingStep current) {
        OnboardingStep[] all = OnboardingStep.values();
        for (int i = current.ordinal() + 1; i < all.length; i++) {
            if (all[i] == OnboardingStep.DONE) {
                return all[i];
            }
            if (appliesTo(userId, all[i]) && !isSatisfied(userId, all[i])) {
                return all[i];
            }
        }
        return OnboardingStep.DONE;
    }

    /**
     * The step before this one, for the athlete who wants to go back and change an answer.
     *
     * <p>Chiesto insieme all'uscita che non funzionava: <i>"devo poter fare anche indietro nei vari
     * step della configurazione"</i>. Fino a qui la configurazione si poteva solo attraversare in
     * avanti, e correggere il peso battuto male due schermate prima voleva dire finirla e poi andare
     * nel profilo.
     *
     * <p>Lo specchio di {@link #nextAfter}, con una differenza sola e voluta: indietro non si salta un
     * passo perche' e' gia' risposto - e' proprio quello che si vuole rivedere - si salta soltanto
     * quello che a questo atleta non viene chiesto affatto. Chi non dichiara la palestra non deve
     * ritrovarsi le schede tornando indietro, come non le ha viste andando avanti.
     *
     * <p>Vuoto sul primo passo che fa una domanda: li' indietro c'e' solo il benvenuto, che non chiede
     * niente e non e' un posto dove tornare.
     */
    @Transactional(readOnly = true)
    public Optional<OnboardingStep> previousBefore(UUID userId, OnboardingStep current) {
        OnboardingStep[] all = OnboardingStep.values();
        for (int i = current.ordinal() - 1; i >= 0; i--) {
            if (all[i].asksSomething() && appliesTo(userId, all[i])) {
                return Optional.of(all[i]);
            }
        }
        return Optional.empty();
    }

    /**
     * Whether a step's question has already been answered.
     *
     * <p>Each answer is read where the application actually keeps it — the profile's own completeness
     * rule, the disciplines table, the goals table, the schedules, the photograph, the connection, the
     * training history — rather than from a flag the wizard set. That is what makes the setup agree with
     * the rest of the application instead of having an opinion of its own.
     */
    @Transactional(readOnly = true)
    public boolean isSatisfied(UUID userId, OnboardingStep step) {
        return switch (step) {
            // The same rule the setup banner uses: weight, height, sex, lifestyle, and a heart rate
            // it can either read or derive. One definition of "this profile can support an estimate".
            case BODY -> !AthleteProfile.from(require(userId)).isIncomplete();
            case SHAPE -> hasCircumferences(userId);
            case SPORTS -> !disciplines.findFor(userId).isEmpty();
            case GOALS -> !goals.findFor(userId).isEmpty();
            case GYM -> plans.count(userId) > 0;
            // Answered when something the athlete said is on file: since 03/10 what is typed here is
            // read for durable facts rather than stored as it is (no hand-written notes), so the row
            // that says "answered" is a SELF_REPORT - or a CHAT_NOTE from before. Not the goals
            // sentence (PROFILE) and not a habit (INSIGHT): those are the application's, and counting
            // them would skip the one question about everything else - the shoulder, the shift, the
            // gluten. A line about today leaves nothing, and the walk may ask again on re-entry: honest.
            case NOTES -> memory.listAll(userId).stream()
                    .anyMatch(note -> note.source() == MemorySource.SELF_REPORT
                            || note.source() == MemorySource.CHAT_NOTE);
            case PHOTO -> photos.hasPhoto(userId);
            // Either door counts. A connected account will fill the history by itself in a minute or
            // two, and an uploaded file has already filled it — asking again in either case would be
            // asking about a decision the athlete has visibly made.
            case SYNC -> connected(userId) || history.count(userId) > 0;
            // A proposal waiting to be looked at, or sessions in the plan already — which is what a
            // proposal becomes once it is accepted, and also what an athlete who wrote their own week
            // by hand has. Both mean "there is a plan"; only one of them came from the coach.
            case PLAN -> proposals.current(userId).isPresent() || !planned.weekAhead(userId).isEmpty();
            case WELCOME, DONE -> true;
        };
    }

    /**
     * Whether this athlete is asked this question at all.
     *
     * <p>Two are conditional, and both would otherwise be a question with no useful answer:
     *
     * <ul>
     *   <li>the gym schedule, only for an athlete who declared a strength discipline. Somebody who
     *       ticked running and nothing else has no schedule to photograph;
     *   <li>the coach's plan, only where a model is configured. On a deployment without one the button
     *       could only ever return "unavailable", and a step whose single action always fails is worse
     *       than one that was never offered.
     * </ul>
     */
    @Transactional(readOnly = true)
    public boolean appliesTo(UUID userId, OnboardingStep step) {
        return switch (step) {
            case GYM -> disciplines.findFor(userId).stream()
                    .map(AthleteDiscipline::sport)
                    .anyMatch(sport -> sport == SportType.STRENGTH);
            case PLAN -> proposals.isAvailable();
            default -> true;
        };
    }

    /**
     * The four figures the setup will not walk past: birth date, weight, height, sex.
     *
     * <p>Deliberately not the profile's full completeness rule, which also wants a lifestyle. That one
     * decides whether the estimates are any good; this one decides whether the setup can continue, and
     * a gate standing on an optional field is a gate an athlete cannot open — they would press Continue
     * and be handed the same screen back with nothing to fix.
     *
     * <p>One definition, read twice: by the gate below, and by the controller that refuses the BODY form
     * without them. Two would let the form accept what the gate then rejects.
     */
    @Transactional(readOnly = true)
    public boolean hasEssentials(UUID userId) {
        AthleteProfile profile = AthleteProfile.from(require(userId));
        return profile.birthDate() != null
                && profile.weightKg() != null
                && profile.heightCm() != null
                && profile.sex() != null;
    }

    /**
     * The required question still unanswered before the one being asked for, or null when there is
     * none.
     *
     * <p>This is what "so the athlete does not skip a step" means in practice. Typing
     * {@code /welcome/plan} into the address bar, or arriving there from a stale tab, sends them back to
     * the first required screen instead of to a coach that has nothing to work with. It looks backwards
     * only in that one case; walking the setup in order never meets it.
     */
    @Transactional(readOnly = true)
    public OnboardingStep gateBefore(UUID userId, OnboardingStep wanted) {
        for (OnboardingStep step : OnboardingStep.values()) {
            if (step.ordinal() >= wanted.ordinal()) {
                return null;
            }
            if (step.required() && !requiredAnswerPresent(userId, step)) {
                return step;
            }
        }
        return null;
    }

    /**
     * The first required question this athlete has not answered, or empty when there is none.
     *
     * <p>What holds a new account inside the setup. Reported: <i>"se mi iscrivo con un profilo nuovo
     * mi fa fare l'onboarding ma me lo fa skippare, questo non deve succedere: finché non completo non
     * posso accedere ad altre sezioni o pagine"</i>. The walk already refused to jump forward past
     * these two; what it did not refuse was leaving altogether, so "più tardi" was a way out of a
     * question the whole application is built on.
     *
     * <p>Only the required two — the body figures and the disciplines — and that is not a softening of
     * what was asked. Everything else on the walk is genuinely optional, some of it is not even offered
     * on every account (a gym schedule to a runner, an AI week with no model configured), and a gate
     * standing on an optional answer is a gate nobody can open. These two are what the coach cannot
     * work without.
     *
     * <p>It says nothing about whether the setup was closed. That is the caller's question, and the
     * answer differs: during the first walk this blocks the rest of the application, and afterwards it
     * is a banner on the home page — which is what the athlete asked for, because deleting a weight
     * six months in should say so, not lock them out.
     */
    @Transactional(readOnly = true)
    public Optional<OnboardingStep> firstMissingRequired(UUID userId) {
        return java.util.Arrays.stream(OnboardingStep.values())
                .filter(OnboardingStep::required)
                .filter(step -> !requiredAnswerPresent(userId, step))
                .findFirst();
    }

    /** Every step this athlete is asked, with its state, for the progress indicator. */
    @Transactional(readOnly = true)
    public List<StepState> progress(UUID userId, OnboardingStep current) {
        return java.util.Arrays.stream(OnboardingStep.values())
                .filter(OnboardingStep::asksSomething)
                .filter(step -> appliesTo(userId, step))
                .map(step -> {
                    boolean satisfied = isSatisfied(userId, step);
                    boolean essentials = satisfied || (step.required()
                            ? requiredAnswerPresent(userId, step) : answeredInPart(userId, step));
                    return StepState.on(step, current, satisfied, essentials);
                })
                .toList();
    }

    /**
     * Closes the guided setup, from the last screen: since 30/08 there is no way out halfway.
     *
     * <p>Idempotent, and deliberately so: every way off the last screen lands here, and an athlete who
     * presses the browser's back button and finishes again should not have the date moved.
     */
    @Transactional
    public boolean close(UUID userId) {
        if (firstMissingRequired(userId).isPresent()) {
            // Not while the two required questions are open. A "later" that closed the setup was a hole
            // underneath the required half until 30/08: it wrote the done-date, and the done-date was the
            // only thing standing between a brand-new account and the whole application with no weight
            // and no declared sport in it. A stale page or a hand-made request still meets this.
            return false;
        }
        UserAccount account = require(userId);
        if (account.getOnboardingDoneAt() == null) {
            account.markOnboardingDone();
        }
        return true;
    }

    /**
     * Opens it again, for an athlete who asks to be walked through a second time.
     *
     * <p>Not reachable from the interface today. It exists because "close" is otherwise a one-way door
     * on an account, and because support answering "can I redo the setup?" with "no" would be a silly
     * answer to a reasonable question.
     */
    @Transactional
    public void reopen(UUID userId) {
        require(userId).reopenOnboarding();
    }

    /**
     * Whether the three circumferences the body-fat estimate needs are on file.
     *
     * <p>The hip only for a woman, and that is the formula rather than a preference: the U.S. Navy
     * estimate takes neck and waist for a man and neck, waist and hip for a woman. Asking every athlete
     * for a measurement half of them will never have used, and then calling the step incomplete because
     * it is missing, is how an optional question starts nagging.
     */
    private boolean hasCircumferences(UUID userId) {
        AthleteProfile profile = AthleteProfile.from(require(userId));
        if (profile.waistCm() == null || profile.neckCm() == null) {
            return false;
        }
        return profile.sex() != Sex.FEMALE || profile.hipCm() != null;
    }

    /** Whether a sync is set up. Never asked when the connector is not configured on this server. */
    private boolean connected(UUID userId) {
        return stravaProperties.enabled() && strava.connection(userId) != null;
    }

    /**
     * Whether an optional step holds part of its answer: the measures, some of them and not all that the estimate
     * needs. Collo e addome di una donna senza i fianchi leggevano «Misure, lasciata per dopo» sulla barra e «Senza
     * misure c'è il BMI» alla fine, a misure scritte (verifiche del taglio 10, D-6): ora sono un passo fatto a meta',
     * come il corpo senza lo stile di vita.
     */
    private boolean answeredInPart(UUID userId, OnboardingStep step) {
        if (step != OnboardingStep.SHAPE) {
            return false;
        }
        AthleteProfile profile = AthleteProfile.from(require(userId));
        return profile.neckCm() != null || profile.waistCm() != null || profile.hipCm() != null;
    }

    /** What a required step has to hold before the setup will go past it. */
    private boolean requiredAnswerPresent(UUID userId, OnboardingStep step) {
        return switch (step) {
            case BODY -> hasEssentials(userId);
            case SPORTS -> !disciplines.findFor(userId).isEmpty();
            default -> true;
        };
    }

    private UserAccount require(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    /**
     * One dot in the progress indicator.
     *
     * @param step           which question
     * @param satisfied      whether the account already holds an answer to it - what the walk reads to decide
     *                       where to go ({@link #nextAfter})
     * @param current        whether this is the screen being looked at
     * @param essentialsDone whether what the setup cannot continue without is there: for the body, the four
     *                       figures of {@link #hasEssentials} even when the lifestyle is not (taglio 10, D11,
     *                       27/09); for the measures, which are optional, any of them ({@link #answeredInPart},
     *                       D-6). The bar lights on this, and the last screen says what is left of a step done by
     *                       half - not «senza peso e altezza» to somebody who gave both, nor «senza misure» to
     *                       somebody who wrote two. Its own field, because {@code satisfied} decides the road and
     *                       must not move.
     * @param skipped        before the screen being looked at and not answered: left for later on the way here.
     *                       The bars say it apart from «still to come» (the mock's dashes, taglio 10), and the last
     *                       screen lists exactly these under «Lasciate per dopo».
     */
    public record StepState(OnboardingStep step, boolean satisfied, boolean current, boolean essentialsDone,
            boolean skipped) {

        /**
         * A step as the walk to {@code current} sees it: «skipped» is before this screen and without an answer,
         * derived like every step - nothing in the database (taglio 10, the four-state bars of mocks 42 and 43).
         * The one place the rule is written: {@link OnboardingService#progress} asks it, and so do the pages the
         * tests render, which used to copy it - and a test of the bars tested the copy (verifica delle prove del
         * taglio 10, O6).
         *
         * @param essentialsDone the step's essentials are there (true whenever it is satisfied)
         */
        public static StepState on(OnboardingStep step, OnboardingStep current, boolean satisfied,
                boolean essentialsDone) {
            return new StepState(step, satisfied, step == current, essentialsDone,
                    !essentialsDone && step.ordinal() < current.ordinal());
        }

        /** Answered by half: the essentials are there, the rest of the step is not. */
        public boolean partly() {
            return essentialsDone && !satisfied;
        }
    }
}
