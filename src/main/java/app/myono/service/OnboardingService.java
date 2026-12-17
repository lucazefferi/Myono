package app.myono.service;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.AthleteProfile;
import app.myono.exception.NotFoundException;
import app.myono.model.MemorySource;
import app.myono.model.OnboardingStep;
import app.myono.model.SportType;
import app.myono.model.UserAccount;
import app.myono.repository.MacroCycleRepository;
import app.myono.repository.UserAccountRepository;
import app.myono.repository.UserDisciplineRepository;
import app.myono.repository.UserGoalRepository;

/**
 * The guided setup: which question comes next, which ones this athlete is asked at all, and when to
 * stop asking.
 *
 * <p><b>The step is derived, never stored.</b> A stored cursor is the obvious design and it drifts: the
 * athlete can fill their profile from /profile, declare disciplines from /goals, build a schedule from
 * /plans or upload a workout from /import, and a wizard that remembered "you are on step 2" would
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
 *   <li><b>every athlete is asked the same questions</b> (since 31/10): the gym schedule, which only a gym athlete
 *       was asked, is now part of the plan section at the end, where it shows only to whom it concerns - so the
 *       count «Passo N di 7» never changes under the athlete;
 *   <li><b>two questions are required</b> — the body figures and the disciplines — and the setup will
 *       not jump past them, nor close before they are answered (DECISIONI 30/08, «Dalla configurazione non
 *       si esce più a metà»): every estimate reads the first, and every plan the second.
 * </ul>
 *
 * <p>Every optional step has «Lo inserisco dopo» on it, which moves on and leaves the setup running; what
 * skipping costs is said on the last screen, in the terms it costs: without a plan the home has no
 * session to propose, without a workout the dashboard is empty.
 */
@Service
public class OnboardingService {

    private final UserAccountRepository users;
    private final UserDisciplineRepository disciplines;
    private final UserGoalRepository goals;
    private final TrainingPlanService plans;
    private final MemoryService memory;
    /** I piani aperti: il passo «Il tuo allenamento» (31/10) è fatto con un piano o una scheda. */
    private final MacroCycleRepository macroCycles;

    /**
     * Its collaborators, and every one of them answers exactly one question: "has this already been
     * done?". None of the work is here — the setup owns no data of its own, which is the whole design.
     */
    public OnboardingService(UserAccountRepository users, UserDisciplineRepository disciplines,
            UserGoalRepository goals, TrainingPlanService plans,
            MemoryService memory, MacroCycleRepository macroCycles) {
        this.users = users;
        this.disciplines = disciplines;
        this.goals = goals;
        this.plans = plans;
        this.memory = memory;
        this.macroCycles = macroCycles;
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
     * a weight typed into step BODY leaves that step complete and the next unanswered one is SPORTS.
     * Passing WELCOME asks "where should this athlete start", which is the same question.
     *
     * <p>Steps already satisfied are skipped rather than shown empty.
     */
    @Transactional(readOnly = true)
    public OnboardingStep nextAfter(UUID userId, OnboardingStep current) {
        OnboardingStep[] all = OnboardingStep.values();
        for (int i = current.ordinal() + 1; i < all.length; i++) {
            if (all[i] == OnboardingStep.DONE) {
                return all[i];
            }
            if (!isSatisfied(userId, all[i])) {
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
     * passo perche' e' gia' risposto - e' proprio quello che si vuole rivedere.
     *
     * <p>Vuoto sul primo passo che fa una domanda: li' indietro c'e' solo il benvenuto, che non chiede
     * niente e non e' un posto dove tornare.
     */
    @Transactional(readOnly = true)
    public Optional<OnboardingStep> previousBefore(UUID userId, OnboardingStep current) {
        OnboardingStep[] all = OnboardingStep.values();
        for (int i = current.ordinal() - 1; i >= 0; i--) {
            if (all[i].asksSomething()) {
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
            case SPORTS -> !disciplines.findFor(userId).isEmpty();
            case GOALS -> !goals.findFor(userId).isEmpty();
            // A plan in the book, or a schedule: either is training the setup has seen made.
            case PLAN -> plans.count(userId) > 0
                    || macroCycles.countByUserIdAndStatus(userId, app.myono.model.CycleStatus.ACTIVE) > 0;
            // Answered when something the athlete said is on file: since 03/10 what is typed here is
            // read for durable facts rather than stored as it is (no hand-written notes), so the row
            // that says "answered" is a SELF_REPORT - or a CHAT_NOTE from before. Not the goals
            // sentence (PROFILE) and not a habit (INSIGHT): those are the application's, and counting
            // them would skip the one question about everything else - the shoulder, the shift, the
            // gluten. A line about today leaves nothing, and the walk may ask again on re-entry: honest.
            case NOTES -> memory.listAll(userId).stream()
                    .anyMatch(note -> note.source() == MemorySource.SELF_REPORT
                            || note.source() == MemorySource.CHAT_NOTE);
            // Since 29/11 the consents of the phone's readings, chosen on this screen - all, some or none -, and not
            // the history: a file uploaded before is no answer to what the phone may read. Who closed the setup before
            // the question existed is not sent back to it.
            case SYNC -> phoneReadsChosen(userId);
            case WELCOME, DONE -> true;
        };
    }

    /**
     * Whether this athlete declared the gym: the plan section then shows the schedules, photographed day by day or
     * written by Myono. Somebody who ticked running and nothing else has no schedule to photograph.
     */
    @Transactional(readOnly = true)
    public boolean trainsInAGym(UUID userId) {
        return disciplines.findFor(userId).stream()
                .map(AthleteDiscipline::sport)
                .anyMatch(sport -> sport == SportType.STRENGTH);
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
     * {@code /welcome/goals} into the address bar, or arriving there from a stale tab, sends them back to
     * the first required screen instead of to a question that has nothing to stand on. It looks backwards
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
     * <p>Only the required ones — the body figures and the disciplines, what the coach cannot work without, and since 29/11
     * the choice of the phone's consents, which can be all «no» and so is always a gate that opens — and that is not a
     * softening of what was asked. Everything else on the walk is genuinely optional, some of it is not even offered
     * on every account (a gym schedule to a runner), and a gate standing on an optional answer is a gate nobody can open.
     * While the consents are not chosen, every page outside the walk sends the athlete back to them: the answer is one
     * tap away, «Avanti».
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
                .map(step -> {
                    boolean satisfied = isSatisfied(userId, step);
                    boolean essentials = satisfied || (step.required() && requiredAnswerPresent(userId, step));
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
            // Not while a required question is open (three since 29/11). A "later" that closed the setup was a hole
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

    /** What a required step has to hold before the setup will go past it. */
    private boolean requiredAnswerPresent(UUID userId, OnboardingStep step) {
        return switch (step) {
            case BODY -> hasEssentials(userId);
            case SPORTS -> !disciplines.findFor(userId).isEmpty();
            case SYNC -> phoneReadsChosen(userId);
            case PLAN -> planMade(userId);
            default -> true;
        };
    }

    /** The disciplines the athlete declared (17/12, the schedules of the plan step). */
    @Transactional(readOnly = true)
    public java.util.Set<app.myono.model.SportType> declaredSports(UUID userId) {
        java.util.Set<app.myono.model.SportType> sports = java.util.EnumSet.noneOf(app.myono.model.SportType.class);
        disciplines.findFor(userId).forEach(row -> sports.add(row.sport()));
        return sports;
    }

    /**
     * Whether the athlete has a plan running, or closed the setup before the plan was asked (17/12): an athlete who finished
     * the walk without one is not sent back to it.
     */
    @Transactional(readOnly = true)
    public boolean planMade(UUID userId) {
        return macroCycles.countByUserIdAndStatus(userId, app.myono.model.CycleStatus.ACTIVE) > 0
                || require(userId).getOnboardingDoneAt() != null;
    }

    /** Se l'atleta ha scelto i consensi del telefono, o ha chiuso l'ingresso prima che la domanda ci fosse (29/11). */
    private boolean phoneReadsChosen(UUID userId) {
        UserAccount account = require(userId);
        return account.getPhoneReadsChosenAt() != null || account.getOnboardingDoneAt() != null;
    }

    /**
     * I consensi del telefono scelti nel passo «Sincronizza» (29/11): quello che è acceso resta acceso, il resto resta spento,
     * e la scelta c'è. Lo chiama «Avanti» del passo e «Accendi tutti».
     */
    @Transactional
    public void choosePhoneReads(UUID userId, Instant when) {
        require(userId).choosePhoneReads(when);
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
     *                       27/09). The bar lights on this, and the last screen says what is left of a step done by
     *                       half - not «senza peso e altezza» to somebody who gave both. Its own field, because {@code satisfied} decides the road and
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
