package app.hybrx.service;

import app.hybrx.dto.TextLimits;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.HistoryRow;
import app.hybrx.dto.NextWorkout;
import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.AthleteGoal;
import app.hybrx.model.PlanProposal;
import app.hybrx.model.PlanProposalSession;
import app.hybrx.model.SportType;
import app.hybrx.repository.PlanProposalRepository;

/**
 * A week of training, proposed by the coach and agreed to by the athlete.
 *
 * <p>The last piece of the training plan, and the only one that can do harm if it is wrong: a plan
 * that is generated badly is <em>followed</em>. Three things follow from that, and they are the
 * design rather than decoration.
 *
 * <p><b>Nothing is written into the athlete's plan without them.</b> The reply is stored as a
 * proposal in its own table, shown with its reasoning, and copied into {@code planned_sessions} only
 * when they press accept — and only the sessions they kept. It is the same rule as the coach's notes:
 * nothing about the athlete enters their record unseen.
 *
 * <p><b>One week, on request.</b> Not a twelve-week block, because a block generated once is wrong
 * from the first session that is missed and nothing recomputes it — the athlete would be following a
 * plan that no longer knows anything about them. A week regenerated when they ask always starts from
 * what they actually did.
 *
 * <p><b>The reply is untrusted input.</b> Every session is checked against the athlete's own
 * declared disciplines, the seven-day window, and the same bounds the form enforces; anything
 * outside is dropped rather than clamped into something plausible. A model that answers with a
 * 400 km Tuesday is malfunctioning, and storing 400 km as "500 max, so fine" would be this
 * application agreeing with it.
 *
 * <p>It costs one AI interaction from the athlete's own daily allowance, because they asked for it.
 */
@Service
public class PlanProposalService {

    private static final Logger log = LoggerFactory.getLogger(PlanProposalService.class);

    /**
     * The days the proposal may cover.
     *
     * <p>Not a count of days from today any more. Reported from production as a "NO!": a plan asked
     * for on a Saturday came back covering Sunday through the following Saturday, cutting across the
     * week boundary in both directions — it planned into a week that was all but finished and then
     * spilled a day past the end of the one after. The week is Monday to Sunday, so the window is
     * too: see {@link TrainingWeek#planningWindow(LocalDate)}.
     */
    private static TrainingWeek.Window windowFor(LocalDate today) {
        return TrainingWeek.planningWindow(today);
    }

    /**
     * The most sessions one proposal may contain.
     *
     * <p>Ten in seven days is already more than almost anybody trains, so it is a ceiling on a
     * malfunctioning reply rather than a limit on an athlete. What it prevents is a model that
     * misreads the contract and returns fifty rows, each of which would be a line the athlete has to
     * read and reject.
     */
    private static final int MOST_SESSIONS = 10;

    /** The same bounds the hand-written form uses, and the same ones the table enforces. */
    private static final BigDecimal SHORTEST_KM = new BigDecimal("0.1");
    private static final BigDecimal LONGEST_KM = new BigDecimal("500");
    private static final int SHORTEST_MINUTES = 5;
    private static final int LONGEST_MINUTES = 600;
    private static final int LONGEST_NOTE = 300;
    private static final int LONGEST_RATIONALE = 1000;

    /** Enough for a week of sessions and a paragraph, and not enough for an essay. */
    private static final int MAX_REPLY_TOKENS = 900;

    /** How much recent training the coach is shown: two weeks is the shape of the current block. */
    private static final int HISTORY_DAYS = 14;

    /**
     * How many calendar weeks are counted up into the athlete's usual shape.
     *
     * <p>More than the fortnight listed workout by workout above it, and it costs almost nothing
     * because it is one line per week rather than one per session. Four is the shortest span in
     * which "three runs and two gym sessions, every week" reads as a habit rather than a coincidence
     * - which is the question Davide asked the planner to answer: "valutare andamenti settimane
     * passate".
     */
    static final int PATTERN_WEEKS = 4;

    /**
     * Il tetto sulle righe lette per lo schema e per i 14 giorni: quattro settimane a venti sedute.
     * Non e' una finestra - quella e' la data - ma una difesa contro un importatore impazzito; chi
     * si allena davvero piu' di cosi' e' un caso per uno strumento, non per il blocco fisso.
     */
    static final int MOST_ROWS_FOR_PATTERN = 80;

    private final PlanProposalRepository proposals;
    private final PlannedSessionService planned;
    private final NextWorkoutService nextWorkout;
    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AiMetrics metrics;
    private final AthleteLanguage language;
    private final AthleteClock clock;
    private final UserService users;
    private final TrainingHistoryService history;
    private final DashboardService dashboard;
    /** Il ritratto completo dell'atleta, lo stesso di chi scrive le schede (03/10). */
    private final AthletePortrait portrait;
    private final ObjectMapper json;

    /** What checks every answer before the athlete reads it (see CoachTopicPolicy#screen). */
    private final CoachTopicPolicy topicPolicy;
    private final SecondCheck secondCheck;

    /** I piani aperti dell'atleta, che la settimana proposta deve servire: vedi {@link #appendOpenPlans}. */
    private final PlanBookService planBook;

    public PlanProposalService(PlanProposalRepository proposals, PlannedSessionService planned,
            NextWorkoutService nextWorkout, CoachClient coach, AiBudgetGuard budget, AiMetrics metrics, AthleteLanguage language,
            AthleteClock clock, UserService users, TrainingHistoryService history,
            DashboardService dashboard, ObjectMapper json,
            CoachTopicPolicy topicPolicy, SecondCheck secondCheck, AthletePortrait portrait,
            PlanBookService planBook) {
        this.planBook = planBook;
        this.topicPolicy = topicPolicy;
        this.secondCheck = secondCheck;
        this.portrait = portrait;
        this.proposals = proposals;
        this.planned = planned;
        this.nextWorkout = nextWorkout;
        this.coach = coach;
        this.budget = budget;
        this.metrics = metrics;
        this.language = language;
        this.clock = clock;
        this.users = users;
        this.history = history;
        this.dashboard = dashboard;
        this.json = json;
    }

    /** Whether the button is worth drawing at all: there is no provider on some installations. */
    public boolean isAvailable() {
        return coach.withoutTools().isPresent();
    }

    /** What is currently being proposed to this athlete, if anything. */
    @Transactional(readOnly = true)
    public Optional<ProposedWeek> current(UUID userId) {
        LocalDate today = clock.today(userId);
        return proposals.findByUserId(userId).map(proposal -> ProposedWeek.of(proposal, today));
    }

    /**
     * Asks the coach for a week when there is no extra news to add.
     *
     * <p>Intentionally not transactional. The delegated method calls an external AI provider, so
     * keeping a database transaction open here would reserve a Hikari connection for the whole
     * network wait. Database reads and the final proposal write use their own short transactions.
     *
     * @return null when a proposal was written, or a message key saying why there is none
     */
    public String propose(UUID userId) {
        return propose(userId, null);
    }

    /**
     * @param news what has changed since last time, in the athlete's own words, or null. Not
     *     stored: it is about this week. The three standing answers — goals, injuries, food
     *     conditions — are stored and reach the model as well, and the two say different things:
     *     who the athlete is, and what is happening right now.
     */
    public String propose(UUID userId, String news) {
        List<AthleteDiscipline> declared = users.getDisciplines(userId);
        if (declared.isEmpty()) {
            // Nothing to plan with. Asking anyway would spend an interaction to be told the same.
            return "planned.propose.error.noDisciplines";
        }

        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            return "planned.propose.error.unavailable";
        }
        // Before the slot and the reservation, never between them and the try that gives the slot
        // back: the date can be a database read (the zone's cache expires every minute), and with the
        // pool exhausted it throws. Read after the slot, five proposals like that held five slots
        // until the restart, with five rows in the ledger for questions never asked (scan S-049).
        LocalDate today = clock.today(userId);
        AiBudgetGuard.Refusal refusal = budget.checkAllowance(userId);
        if (refusal != null) {
            return switch (refusal) {
                case TOO_FAST -> "planned.propose.error.tooFast";
                case DAILY_CAP_REACHED, PHOTO_CAP_REACHED -> "planned.propose.error.dailyCap";
                case SYSTEM_BUSY -> "planned.propose.error.busy";
            };
        }
        if (!budget.tryAcquireCallSlot(userId)) {
            return "planned.propose.error.busy";
        }
        // The gate that decides, as one step under the athlete's lock: the pre-check above is
        // for the fast refusal and its message. Security audit of September 2026, M-7.
        AiBudgetGuard.Reservation reservation = budget.reserve(userId, "training-plan");
        if (reservation.refused()) {
            budget.releaseCallSlot(userId);
            return "planned.propose.error.busy";
        }
        UUID callId = reservation.callId();

        long start = System.currentTimeMillis();
        String reply;
        try {
            ChatResponse response = client.prompt()
                    .options(ChatOptions.builder().maxTokens(MAX_REPLY_TOKENS).build())
                    .system(language.instructionFor(userId) + instructions(today) + SecureCoachPrompt.HEALTH_BOUNDARY)
                    .user(contextFor(userId, declared, today, news))
                    .call()
                    .chatResponse();

            var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();

            budget.recordSpend(callId, response);
            metrics.recordChat(System.currentTimeMillis() - start, true,
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens());
            reply = response.getResult().getOutput().getText();

        } catch (RuntimeException e) {
            log.warn("Training plan proposal failed for user {}: {}", userId, e.toString());
            metrics.recordChat(System.currentTimeMillis() - start, false, null, null);
            return "planned.propose.error.providerDown";
        } finally {
            budget.releaseCallSlot(userId);
        }

        if (!topicPolicy.passes(reply, "plan proposal") || !secondCheck.passes(userId, reply, "plan proposal")) {
            return CoachTopicPolicy.WITHHELD_KEY;
        }
        // Gli obiettivi arrivano da qui e non li cerca parse(): quel metodo e' una funzione dei suoi
        // argomenti e basta, ed e' cio' che permette di provarlo senza mezza applicazione intorno.
        PlanProposal proposal = parse(userId, reply, declared, users.getGoals(userId), today);
        if (proposal == null || proposal.getSessions().isEmpty()) {
            return "planned.propose.error.notUsable";
        }
        // One at a time: a second week on screen beside the first is a decision nobody asked to make.
        proposals.replaceForUser(userId, proposal);
        log.info("Proposed {} sessions to user {}", proposal.getSessions().size(), userId);
        return null;
    }

    /**
     * Copies the sessions the athlete kept into their own plan, and clears the proposal.
     *
     * <p>Only the ids they ticked. An empty selection is the same as discarding it, which is the
     * honest reading of unticking everything and pressing accept.
     */
    @Transactional
    public int accept(UUID userId, List<UUID> keptIds, java.util.Map<UUID, LocalDate> movedTo) {
        PlanProposal proposal = proposals.findByUserId(userId).orElse(null);
        if (proposal == null) {
            return 0;
        }
        Set<UUID> kept = Set.copyOf(keptIds == null ? List.of() : keptIds);
        LocalDate today = clock.today(userId);
        int accepted = 0;
        for (PlanProposalSession session : proposal.getSessions()) {
            if (!kept.contains(session.getId())) {
                continue;
            }
            planned.adopt(userId, session.getSport(), dayFor(session, movedTo, today),
                    session.getPlannedAt(), session.getDistanceKm(), session.getDurationMin(),
                    session.getNote());
            accepted++;
        }
        proposals.deleteByUserId(userId);
        return accepted;
    }

    /**
     * The day a session is saved on: the one the athlete dragged it to, or the one proposed.
     *
     * <p>Dragging a session sends nothing — it rewrites a hidden field, and the whole rearrangement
     * arrives here in the same post that accepts the week. A round trip per drag made rearranging a
     * week four page loads long, and each of those posts was provisional anyway: the athlete is still
     * deciding whether to keep any of it.
     *
     * <p>Which means these dates come from a browser, so they are checked like anything else that
     * does: outside the window the proposal covers, the session keeps the day the coach gave it. Not
     * refused — the athlete asked for the session and a rejected date is no reason to lose it.
     */
    private static LocalDate dayFor(PlanProposalSession session,
            java.util.Map<UUID, LocalDate> movedTo, LocalDate today) {

        LocalDate asked = movedTo == null ? null : movedTo.get(session.getId());
        if (asked == null || asked.isBefore(today) || !windowFor(today).covers(asked)) {
            return session.getPlannedOn();
        }
        return asked;
    }

    /** Throws the whole thing away. Nothing is kept: it was never the athlete's. */
    @Transactional
    public void discard(UUID userId) {
        proposals.deleteByUserId(userId);
    }

    /**
     * Moves one proposed session to another day.
     *
     * <p>What makes the proposal something the athlete shapes rather than only accepts or refuses.
     * The coach picks Thursday, they know Thursday is the school run, and they put it on Friday
     * without spending another interaction — which is the alternative, and the reason this exists.
     *
     * <p>Nothing but the day changes: they are rearranging a week, not rewriting it.
     *
     * <p>Ownership comes free. The proposal is loaded by the athlete, and the session is then looked
     * for <em>inside it</em> — so an id belonging to somebody else's proposal simply is not there.
     * There is no lookup by session id in this service at all, which is why there is nothing to
     * forget to check.
     *
     * @param day the target day, refused if it falls outside the window the proposal covers
     * @return true when the session moved
     */
    @Transactional
    public boolean moveProposed(UUID userId, UUID sessionId, LocalDate day) {
        LocalDate today = clock.today(userId);
        if (day == null || day.isBefore(today) || !windowFor(today).covers(day)) {
            return false;
        }
        PlanProposal proposal = proposals.findByUserId(userId).orElse(null);
        if (proposal == null) {
            return false;
        }
        return proposal.moveSession(sessionId, day);
    }

    // ---------- what the coach is asked ----------

    /**
     * The contract and the rules.
     *
     * <p>JSON rather than prose, because the answer becomes rows in a table: prose would have to be
     * parsed by guessing, and a guess that is wrong once puts a session the coach never suggested
     * into somebody's week.
     *
     * <p>The rules that matter are the three that keep a generated plan safe: it must not plan
     * through an injury the athlete has written down, it must not step up the load, and it must stay
     * inside the disciplines they actually train. Every one of those is also checked in Java
     * afterwards where it can be — a prompt is guidance, and this is the one feature where being
     * talked past has a cost.
     */
    private static String instructions(LocalDate today) {
        TrainingWeek.Window window = windowFor(today);
        return """
                You are the athlete's coach, proposing training. Your answer will be shown to them
                for approval, session by session, and only what they accept becomes their plan.
                Nothing you write is applied on its own.

                %s

                ANSWER WITH JSON AND NOTHING ELSE. No prose before or after, no code fences.

                {"rationale":"...","sessions":[
                  {"day":"YYYY-MM-DD","time":null,"sport":"RUNNING","km":8,"minutes":null,
                   "note":"why this session"}
                ]}

                THE RULES, in the order they matter.

                1. THEIR NOTES BEAT EVERYTHING. If a note reports an injury, a pain or a recovery,
                   do not plan training that works the affected area. Do not plan around it with a
                   lighter version either unless that is genuinely safe - plan the disciplines it
                   does not touch, say so in the rationale, and propose fewer sessions. A week that
                   ignores a dislocated collarbone is worse than no week at all.
                2. ONLY THE DISCIPLINES THEY TRAIN. You are given the list. A discipline that is not
                   on it will be discarded before they ever see it, so proposing one wastes a line.
                2b. THE DAYS THEY DECLARED ARE NOT SUGGESTIONS. A block headed HOW THE WEEK DIVIDES
                   INTO DAYS tells you which disciplines share a date and which get one to
                   themselves. A pair listed TOGETHER goes on ONE date: both sessions, the same day,
                   every time - gym Tuesday and the walk on Wednesday is TWO days and is wrong, even
                   though it contains both sessions. A discipline listed ON ITS OWN never shares a
                   date with anything. This is not a preference to weigh against spreading the week
                   out: it is how this person trains, and they chose it from a dropdown to tell you.
                   Splitting a declared pair across two days has been reported twice. It is now
                   repaired in code before the athlete sees the week - the sessions are dragged onto
                   one date whatever you answer - so a split pair does not survive, it only makes
                   the week you wrote and the week they read two different weeks.
                3. DO NOT STEP UP THE LOAD. Look at what they have actually done in the last two
                   weeks and stay near it. A week that is much bigger than the one before is how
                   people get injured, and this is the single most common way a generated plan does
                   harm. If their recent weeks are empty, start small and say why.
                4. PLAN THE QUOTA YOU ARE GIVEN, ALL OF IT AND NO MORE THAN IT. One block below is
                   headed THE QUOTA and it is the only figure that decides how much training the
                   week contains. It is a floor as well as a ceiling: a week under it is as wrong as
                   a week over it, and it is the more common failure - somebody who runs three times
                   a week and is handed one run has been given somebody else's week. Do the counting
                   before you answer: as many sessions in each discipline as the quota says.
                4b. THE QUOTA IS FOR THE WEEK YOU ARE PLANNING AND FOR NO OTHER. Where a report
                   describes a week that is finishing, its shortfall belongs to that week and stays
                   there: it is never subtracted from the quota, added to it, or turned into a
                   session. A planned run of 3.1 km whose note says "to complete the weekly running
                   target" is exactly this mistake carried across a Sunday, and it was made.
                5. REST IS A DECISION, not the absence of one. OVER A FULL WEEK, LEAVE AT LEAST TWO
                   DAYS WITH NO SESSION AT ALL - unless a block headed HOW THE WEEK DIVIDES INTO
                   DAYS gives you a rest figure, in which case THAT figure wins and this default
                   does not apply. It is counted from what the athlete themselves declared, so
                   overriding it with this default hands them somebody else's week: an athlete who
                   has asked for six training days and one rest day is not to be given three rest
                   days because two is the usual number. Failing that block, also allow for what
                   they have actually trained where it shows they train more often than that;
                   over a part-week, leave rest in the same proportion -
                   two days of training and no rest is not a weekend. AND IF THEY NAMED THE DAY
                   THEY REST - "riposo la domenica", "il sabato non mi alleno" - rest goes on that
                   day and the sessions go round it. A named rest day is a fact about their life,
                   not a preference to balance against an even spread: an athlete who wrote that
                   they rest on Sunday and was handed a Sunday session reads a week they cannot
                   follow, and it happened. The days you leave empty are
                   shown to the athlete as their rest days, computed from the sessions you propose -
                   so a week with a session every day will be displayed as having no rest, whatever
                   the rationale says. Saying you have allowed for rest and then filling every day is
                   the failure this spells out, and it was made too.
                5b. SPREAD THE SESSIONS ACROSS THE WEEK. Everything at the front and a run of empty
                   days after it is not a training week, and it is what you produce if you place
                   sessions in the order you thought of them: Monday, Tuesday, then five days off.
                   Place them so the rest days fall BETWEEN the sessions rather than all at the end.
                   Do not stack two hard days back to back where the quota leaves a choice, do not
                   put two sessions in the same discipline on consecutive days unless what they
                   have actually trained shows they do that, and never leave a gap of three days or
                   more inside a week that still has sessions to place. Spreading them is about
                   WHICH DAYS the sessions land on, and never about which sessions share a day: a
                   pairing the athlete declared is not yours to break up to even out a week, and a
                   discipline they put on its own is not yours to double up. Where one run is longer than
                   the others it goes where they have the most time, which is usually the weekend
                   unless their own weeks say otherwise.
                6. NO TIME OF DAY unless you have a reason from what they told you. Leave "time"
                   null. An hour nobody chose is an hour they will be held to.
                7. ONE NOTE PER SESSION, one short line, saying what it is FOR - "easy, to recover
                   from Saturday" - not what it is. They can see it is a run.
                8. THE RATIONALE IS FOR THEM TO DISAGREE WITH. Two or three sentences on why the
                   week is shaped this way, naming the specific thing that decided it: a goal, a
                   note, the week they have just had. Not a description of the list below it.

                Dates must be real dates between %s and %s inclusive, in the athlete's own calendar.
                Use "km" for disciplines measured in distance and "minutes" for the rest; leave the
                other null. Never both. A date outside those two is thrown away before the athlete
                sees it, so a session placed outside the week is a session lost.

                Write the rationale and the notes in the athlete's language.
                """.formatted(whichWeek(today, window), window.from(), window.to());
    }

    /**
     * Which week is being planned, said before any of the rules.
     *
     * <p>The whole of Davide's report is in this paragraph. A week runs Monday to Sunday; asked on a
     * Saturday, the coach was proposing seven days from tomorrow and so writing over a Sunday that
     * belonged to a week the athlete had all but finished. Now the window is the calendar week, and
     * the coach is told which one it has been handed and what that means for the arithmetic: the rest
     * of this week is a remainder, with everything already trained subtracted, and next week starts
     * from a clean sheet.
     *
     * <p>Stated first, and separately from the numbered rules, because it changes how every one of
     * them is read.
     */
    private static String whichWeek(LocalDate today, TrainingWeek.Window window) {
        String todayIs = "Today is " + today.getDayOfWeek()
                .getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + " " + today + ".";
        if (window.nextWeek()) {
            return todayIs + """

                    THE WEEK YOU ARE PLANNING IS NEXT WEEK, %s to %s, all seven days of it. This
                    week is over bar a day or two, so do not plan into it and do not tell them to
                    catch up in it: whatever is still owed on it stays owed. Look at what they have
                    actually done this week — it is below — and open by saying where the week they
                    are finishing ended up, then plan the new one from Monday. A week that is nearly
                    complete is a week nearly complete, and saying so is the first thing they want to
                    read.

                    Next week starts from nothing: every weekly target below is the whole target,
                    not a remainder.""".formatted(window.from(), window.to());
        }
        return todayIs + """

                YOU ARE PLANNING THE REST OF THIS WEEK, %s to %s — %d day(s), not seven. The week
                started on Monday and part of it has already happened, so this is a remainder: what
                is still owed, on the days that are left. Do not propose a full week's training into
                a few days to make the totals add up. If what remains is already covered by what they
                have done, say so and propose little or nothing.""".formatted(
                window.from(), window.to(), window.days());
    }

    /**
     * I piani di allenamento aperti, e cosa preparano.
     *
     * <p><b>Perche' qui</b> (03/10): un piano senza una gara del generatore - rientrare, migliorare in una
     * disciplina o in uno sport, allenarsi - non ha settimane scritte in Java, perche' le regole per
     * costruirle sono di Davide e non ci sono ancora. Le sue settimane sono queste, chieste una alla volta:
     * se la settimana proposta non sapesse che il piano esiste, «Proponi la settimana» dalla pagina del
     * piano proporrebbe una settimana qualunque.
     *
     * <p>Lato atleta del prompt: il nome del piano e lo sport sono parole sue (tagliati alla loro misura
     * da {@code PlanBookService}), e passano dal filtro dei farmaci come ogni altra parola sua. Gli scopi
     * e i giorni sono valori chiusi o contati in Java: il modello non conta le settimane.
     */
    private void appendOpenPlans(StringBuilder text, UUID userId) {
        List<app.hybrx.dto.PlanCard> plans = planBook.forTheWeek(userId);
        if (plans.isEmpty()) {
            return;
        }
        // Dal 03/10 ogni piano scrive le sue settimane in Java appena nasce (PlanCalendar): la proposta non deve
        // scriverne una seconda copia, solo riempire i giorni che i piani lasciano liberi. A generatore spento
        // nessun piano scrive, e la proposta resta la strada dei piani.
        text.append(planBook.writesTheWeeks()
                ? "\nTHEIR OPEN TRAINING PLANS - every plan below already writes its own sessions into the calendar; "
                        + "never add a second copy of them, and use only the days they leave free:\n"
                : "\nTHEIR OPEN TRAINING PLANS - shape this week to serve them:\n");
        for (app.hybrx.dto.PlanCard plan : plans) {
            text.append("- ").append(plan.title())
                    .append(" (").append(String.join(", ", plan.purposeKeys())).append(')');
            if (plan.raceBlock()) {
                text.append(", RACE BLOCK");
            }
            if (plan.disciplineKey() != null) {
                text.append(", discipline: ").append(plan.disciplineKey());
            }
            if (plan.sportName() != null) {
                text.append(", sport: ").append(plan.sportName());
            }
            text.append(", week ").append(plan.week()).append(" of ").append(plan.weeks())
                    .append(", ends ").append(plan.endLabel()).append('\n');
            // Solo quelle davanti: una tappa gia' corsa non cambia questa settimana.
            for (app.hybrx.dto.AthleteEventView date : plan.events()) {
                if (date.isPast()) {
                    continue;
                }
                text.append("    prepares: ").append(date.kind().name().toLowerCase(Locale.ROOT))
                        .append(" \"").append(date.title()).append("\" on ").append(date.eventOn())
                        .append(" (in ").append(date.daysAway()).append(" days)\n");
            }
        }
    }

    /** Everything the coach needs to know about this athlete to shape a week for them. */
    private String contextFor(UUID userId, List<AthleteDiscipline> declared, LocalDate today,
            String news) {
        StringBuilder text = new StringBuilder();
        ZoneId zone = clock.zoneOf(userId);

        text.append("TODAY IS ").append(today).append(" (")
                .append(today.getDayOfWeek().name().toLowerCase(Locale.ROOT)).append(").\n\n");
        // What they answered on the form that asked for this week, before anything else about them.
        IntakePrompt.appendTo(text, users.getIntake(userId));

        /*
          E quello che e' cambiato da allora, se lo hanno scritto.

          Sta subito dopo la situazione ferma e prima di tutto il resto perche' la corregge: una
          frattura guarita, due giorni in cui non si allenano. Tagliato a seicento caratteri come le
          altre risposte - e' testo dell'atleta che finisce in un prompt, e la lunghezza e' l'unica
          cosa che va limitata (spec 7.8: e' il modello a non doversi fidare, non noi di lui).
        */
        if (news != null && !news.isBlank()) {
            String trimmed = news.strip();
            text.append("WHAT HAS CHANGED SINCE, in their own words - this week only, and it "
                    + "overrides the standing answers above where the two disagree:\n")
                    .append(trimmed.length() > TextLimits.WEEK_NEWS
                            ? trimmed.substring(0, TextLimits.WEEK_NEWS) : trimmed)
                    .append("\n\n");
        }

        // Eta', sesso e peso stanno nel ritratto (AthletePortrait), con tutto il resto (03/10).

        appendHowTheDaysDivide(text, declared, windowFor(today).days());

        text.append("\nDISCIPLINES THEY TRAIN, and the weekly target they set themselves:\n");
        for (AthleteDiscipline discipline : declared) {
            // Both, when the athlete set both. This used to print the kilometres and drop the
            // session count, so a runner who had said "three runs, 40 km" was described to the coach
            // as "40 km a week" - and the quota block below, which says both, then read as though it
            // disagreed with the line above it. Two numbers about one discipline have to be said the
            // same way wherever they appear.
            text.append("- ").append(discipline.sport().name());
            if (discipline.weeklySessions() == null && discipline.weeklyKm() == null) {
                text.append(": no target set\n");
                continue;
            }
            text.append(": ");
            if (discipline.weeklySessions() != null) {
                text.append(discipline.weeklySessions()).append(" sessions a week");
            }
            if (discipline.weeklyKm() != null) {
                if (discipline.weeklySessions() != null) {
                    text.append(", ");
                }
                // stripTrailingZeros: the column is a two-decimal numeric, so a target of 40 arrives
                // as "40.00" and reads in the prompt as a precision nobody set.
                text.append(discipline.weeklyKm().stripTrailingZeros().toPlainString())
                        .append(" km a week");
            }
            text.append('\n');
        }

        appendStillOwedThisWeek(text, userId, today);
        appendWeekQuota(text, today, declared);

        List<AthleteGoal> goals = users.getGoals(userId);
        if (!goals.isEmpty()) {
            text.append("\nWHAT THEY ARE TRAINING FOR: ");
            text.append(goals.stream().map(goal -> goal.name().toLowerCase(Locale.ROOT))
                    .collect(java.util.stream.Collectors.joining(", ")));
            text.append('\n');
        }

        appendOpenPlans(text, userId);

        // The notes come before the training on purpose: rule 1 is that they beat everything, and a
        // rule stated after the numbers it overrides is a rule the model reads second.
        // Il ritratto completo (03/10, lotto F): le abitudini e le note, gli infortuni aperti e quelli
        // guariti da poco, le date segnate, otto settimane di volume, il peso, il recupero, il check-up
        // aggregato, i record, il conto della palestra. Prima qui c'erano solo le note e gli infortuni:
        // «quando costruisce un piano deve tenere conto di tutte le info». Il dettaglio delle sedute
        // resta sotto, nel blocco di questa classe.
        portrait.appendTo(text, userId, today, zone, AthletePortrait.For.WEEK);

        // Every source in one list: sessions logged in the app, imported from Strava, and anything
        // a wearable sent. The athlete does not think of those as different training and neither
        // should the plan - a week built from half their workouts would step the load up without
        // knowing it.
        text.append("\nWHAT THEY HAVE ACTUALLY TRAINED IN THE LAST ").append(HISTORY_DAYS)
                .append(" DAYS — every source, the app and everything synced. Stay near this:\n");
        LocalDate from = today.minusDays(HISTORY_DAYS);
        // Per data e non per pagina, e una lettura sola per i due blocchi: la prima pagina dello
        // storico sono dieci righe, e dieci righe filtrate a 14 giorni erano «14 giorni» solo per chi
        // si allena poco - per chi fa sei sedute a settimana lo schema delle quattro settimane qui
        // sotto usciva da dieci giorni, e la settimana saliva di carico senza saperlo (03/10). Si
        // legge dal lunedi' piu' vecchio dello schema, che contiene sempre i 14 giorni.
        List<HistoryRow> lastWeeks = history.since(userId,
                TrainingWeek.containing(today).monday().minusWeeks(PATTERN_WEEKS - 1L), zone,
                MOST_ROWS_FOR_PATTERN);
        List<HistoryRow> recent = lastWeeks.stream()
                .filter(row -> !row.when().atZone(zone).toLocalDate().isBefore(from))
                .toList();
        if (recent.isEmpty()) {
            text.append("- Nothing recorded. Start small.\n");
        } else {
            for (HistoryRow row : recent) {
                text.append("- ").append(row.when().atZone(zone).toLocalDate()).append(": ")
                        .append(row.isGym() ? "gym" : row.sport().toLowerCase(Locale.ROOT));
                if (row.distanceKm() != null) {
                    text.append(", ").append(String.format(Locale.ROOT, "%.1f", row.distanceKm()))
                            .append(" km");
                }
                if (row.durationMin() != null) {
                    text.append(", ").append(row.durationMin()).append(" min");
                }
                text.append('\n');
            }
        }

        appendWeeklyPattern(text, lastWeeks, zone, today);
        appendRest(text, recent, zone, today);

        Double ratio = dashboard.summaryFor(userId).effectiveRatio();
        if (ratio != null) {
            text.append("\nTheir last seven days against their usual week: ")
                    .append(String.format(Locale.ROOT, "%.2f", ratio))
                    .append(ratio > 1.5 ? " — well above. This week should be lighter.\n" : "\n");
        }

        // What they have already written down for those days, so the proposal adds to their week
        // rather than proposing a session they already planned.
        // all(), e qui e' la scelta giusta: serve sapere cosa c'e' gia' in calendario per non
        // riproporlo, e vale per tutte e due le settimane - il pianificatore ne pianifica una sola
        // ma non deve duplicare niente di quello che l'atleta ha gia' scritto. Ogni riga porta la
        // sua data, quindi non c'e' niente da disambiguare. E' esplicito perche' altrove non lo era.
        List<PlannedSessionView> already = planned.weekAhead(userId).all();
        if (!already.isEmpty()) {
            text.append("\nALREADY IN THEIR PLAN for the days ahead — do not propose these again:\n");
            already.forEach(session -> text.append("- ").append(session.plannedOn()).append(": ")
                    .append(session.sport().name().toLowerCase(Locale.ROOT)).append('\n'));
        }

        return text.toString();
    }

    /**
     * Un gruppo di discipline che stanno nello stesso giorno, e quanti giorni della settimana occupa.
     *
     * @param members le discipline che condividono la giornata, in ordine di dichiarazione
     * @param days    quante giornate servono al gruppo: la piu' alta delle sedute dei suoi membri
     */
    record DayGroup(List<SportType> members, int days) {

        /** Vero quando la giornata e' di una disciplina sola, cioe' "giorno suo". */
        boolean isAlone() {
            return members.size() == 1;
        }
    }

    /**
     * Come si dividono i giorni della settimana, contato qui invece che dal modello.
     *
     * <p><b>Il difetto.</b> L'atleta aveva scelto corsa "giorno suo", palestra e camminata insieme, e
     * si era ritrovato la corsa appaiata alla palestra il lunedi', alla camminata il mercoledi' e
     * ancora alla palestra il venerdi': <i>"ho espressamente selezionato corsa un giorno suo, palestra
     * e camminata assieme... ha comunque sbagliato lo smistamento"</i>. Tre cose sbagliate insieme, e
     * nessuna era il modello che disobbediva.
     *
     * <ol>
     *   <li><b>"Giorno suo" non diceva niente.</b> Nel modulo e' la voce vuota della tendina, quindi
     *       chi la sceglie e chi non tocca la tendina producono lo stesso dato: nessuna coppia. Il
     *       prompt elencava le coppie e taceva sul resto, cosi' la corsa non aveva nessuna riga che
     *       le impedisse di finire in compagnia. Una preferenza espressa che non arriva e' peggio di
     *       una non chiesta.
     *   <li><b>La coppia dichiarata da tutte e due le parti diventava una contraddizione.</b> Il
     *       modulo lascia scrivere "palestra insieme a camminata" e "camminata insieme a palestra", e
     *       il prompt ne faceva due righe ordinate e opposte - "prima camminata, poi palestra" e
     *       "prima palestra, poi camminata". Adesso le due frecce sono un gruppo solo e l'ordine non
     *       si dichiara affatto: l'atleta ha detto <em>stesso giorno</em>, non in che ordine.
     *   <li><b>Il conto dei giorni non lo faceva nessuno.</b> Tre corse da sole piu' tre giornate di
     *       palestra-e-camminata fanno sei giornate su sette, quindi un giorno di riposo - e
     *       l'atleta l'aveva anche scritto. Per saperlo il modello doveva raggruppare, prendere il
     *       massimo dentro ogni gruppo e sommare, che e' esattamente il genere di aritmetica che in
     *       questo progetto si fa in Java e si consegna gia' fatta.
     * </ol>
     *
     * <p>Il raggruppamento e' una unione insiemistica sulle frecce dichiarate, non una lettura riga
     * per riga: cosi' due frecce opposte fra le stesse due discipline danno un gruppo, e tre
     * discipline legate a catena ne danno uno solo invece di tre coppie che si contraddicono.
     *
     * <p>Le giornate di un gruppo sono la <b>piu' alta</b> delle sedute dei suoi membri, non la
     * somma: palestra tre volte e camminata due volte nello stesso giorno sono tre giornate, due
     * delle quali hanno tutte e due le cose.
     *
     * <p>Free: aritmetica su righe gia' in mano.
     */
    static List<DayGroup> dayGroups(List<AthleteDiscipline> declared) {
        // Unione insiemistica. La radice di ogni disciplina, che parte da se stessa.
        java.util.Map<SportType, SportType> root = new java.util.LinkedHashMap<>();
        for (AthleteDiscipline discipline : declared) {
            root.put(discipline.sport(), discipline.sport());
        }
        for (AthleteDiscipline discipline : declared) {
            SportType partner = discipline.sameDayAs();
            // Una freccia verso una disciplina che l'atleta non allena non lega niente.
            if (partner == null || !root.containsKey(partner)) {
                continue;
            }
            SportType a = rootOf(root, discipline.sport());
            SportType b = rootOf(root, partner);
            if (a != b) {
                root.put(b, a);
            }
        }

        // Raggruppate per radice, nell'ordine in cui l'atleta le ha dichiarate.
        java.util.Map<SportType, List<AthleteDiscipline>> grouped = new java.util.LinkedHashMap<>();
        for (AthleteDiscipline discipline : declared) {
            grouped.computeIfAbsent(rootOf(root, discipline.sport()), key -> new ArrayList<>())
                    .add(discipline);
        }

        List<DayGroup> groups = new ArrayList<>();
        for (List<AthleteDiscipline> members : grouped.values()) {
            int days = 0;
            for (AthleteDiscipline member : members) {
                if (member.weeklySessions() != null) {
                    days = Math.max(days, member.weeklySessions());
                }
            }
            groups.add(new DayGroup(members.stream().map(AthleteDiscipline::sport).toList(), days));
        }
        return groups;
    }

    /** La radice di una disciplina, risalendo le frecce. */
    private static SportType rootOf(java.util.Map<SportType, SportType> root, SportType sport) {
        SportType current = sport;
        // La catena e' lunga quanto le discipline dichiarate, quindi il limite e' la sua dimensione:
        // un ciclo fra due frecce opposte girerebbe per sempre senza.
        for (int hops = 0; hops < root.size() && root.get(current) != current; hops++) {
            current = root.get(current);
        }
        return current;
    }

    /**
     * Le giornate, dette al coach gia' contate.
     *
     * <p>Sta fra i fatti sull'atleta e non fra le regole del formato perche' e' un fatto su questa
     * persona: chi allena una disciplina sola non se ne porta dietro una riga.
     *
     * <p>Il totale si dichiara solo quando c'e' una settimana intera da riempire. Sul resto di una
     * settimana gia' cominciata le giornate rimaste sono meno di sette e il conto giusto e' il
     * "still owes" che sta gia' li' sopra: ripeterlo con un altro numero e' come e' nata la confusione
     * che il blocco della quota esiste per chiudere.
     */
    static void appendHowTheDaysDivide(StringBuilder text, List<AthleteDiscipline> declared,
            int daysInWindow) {

        List<DayGroup> groups = dayGroups(declared);
        if (groups.size() < 2 && groups.stream().noneMatch(g -> g.members().size() > 1)) {
            // Una disciplina sola: non c'e' nessuno smistamento da spiegare.
            return;
        }

        text.append("\nHOW THE WEEK DIVIDES INTO DAYS. The athlete said which disciplines share a "
                + "day and which get one of their own. This is that, already counted — do not "
                + "recount it and do not rearrange it.\n");

        int trainingDays = 0;
        for (DayGroup group : groups) {
            trainingDays += group.days();
            text.append("- ");
            if (group.isAlone()) {
                text.append(group.members().get(0).name())
                        .append(" ON ITS OWN: ").append(group.days())
                        .append(" day(s), and on those days it is the ONLY session. Never put ")
                        .append("another discipline on a day with it.\n");
            } else {
                text.append(group.members().stream().map(SportType::name)
                                .collect(java.util.stream.Collectors.joining(" + ")))
                        .append(" TOGETHER ON THE SAME DAY: ").append(group.days())
                        .append(" day(s). They share the date — never split them across two days, ")
                        .append("and never put any other discipline on those days. The order within ")
                        .append("the day is not specified and does not matter.\n");
            }
        }

        if (daysInWindow < 7) {
            // Settimana parziale: la struttura vale, il conto no. Vedi il javadoc.
            return;
        }

        if (trainingDays > 7) {
            /*
              Piu' giornate di quante la settimana ne abbia, e succede: tre discipline separate da
              tre sedute l'una fanno nove. Detto invece di taciuto, perche' il modello se ne
              accorgerebbe comunque e la cosa peggiore che puo' fare e' risolverlo in silenzio -
              togliendo sedute a caso, o appaiando proprio quelle che l'atleta aveva separato.
            */
            text.append("THAT ADDS UP TO ").append(trainingDays)
                    .append(" TRAINING DAYS, WHICH IS MORE THAN THE SEVEN THE WEEK HAS. Their")
                    .append(" targets and their day preferences cannot both be met. Keep the")
                    .append(" pairings they asked for, cut sessions rather than merging disciplines")
                    .append(" they kept apart, and SAY IN THE RATIONALE which target you came up")
                    .append(" short on and why.\n");
            return;
        }

        text.append("THAT IS ").append(trainingDays).append(" TRAINING DAY(S) OUT OF 7, WHICH")
                .append(" LEAVES ").append(7 - trainingDays).append(" REST DAY(S).")
                .append(" This figure is computed from what they declared, so it BEATS the")
                .append(" two-rest-days default in rule 5: do not invent extra rest days by")
                .append(" dropping sessions, and do not fill the rest days by adding any.\n");
    }

    /**
     * How much training the week being planned has to contain, per discipline, as a number.
     *
     * <p>Reported by Davide, and it is a fault this class introduced when the planner moved to the
     * calendar week: they train three times running and twice in the gym, asked for a week on the
     * Saturday, and were given one 3.1 km run on the Monday, one 40-minute gym session on the
     * Tuesday and five rest days. The run's own note gave the reasoning away — "per completare
     * l'obiettivo settimanale di corsa". The coach had planned the <em>remainder of the week they
     * were finishing</em> and dated it into the week after.
     *
     * <p>The cause is a block that changed meaning while the rule reading it did not. "What this week
     * still owes" is a ceiling when the rest of this week is being planned, and when next week is
     * being planned it is a report on a week that is closing — but rule 4b went on calling it the
     * ceiling, so a remainder of 3.1 km became the whole of the next week's running.
     *
     * <p>So the quota is stated separately from the report, it says which week it belongs to, and it
     * is the only figure the rules call a quota. Planning next week it is the athlete's full weekly
     * target; planning the rest of this one it is what is left of it. Two different numbers with two
     * different names, rather than one number meaning two things.
     *
     * <p>Both directions are stated. A ceiling alone is what produced the one-session week: told only
     * what not to exceed, a model that is being cautious proposes almost nothing and has broken no
     * rule. A quota has a floor as well, and the floor is the point of the feature — somebody who
     * says "three runs a week" and is handed one has not been given their week.
     *
     * <p>Free: arithmetic over rows already held.
     */
    private void appendWeekQuota(StringBuilder text, LocalDate today,
            List<AthleteDiscipline> declared) {

        boolean nextWeek = windowFor(today).nextWeek();
        if (!nextWeek) {
            // The remainder is already stated above, under its own heading, and stating it twice
            // under two names is how the confusion this method exists to end got started.
            text.append("\nTHE QUOTA FOR THE DAYS YOU ARE PLANNING is the \"still owes\" figure")
                    .append(" above. Plan all of it, and no more than it.\n");
            return;
        }

        text.append("\nTHE QUOTA FOR NEXT WEEK — this is what the week you are planning has to")
                .append(" contain, and it is a FULL WEEK starting from nothing:\n");

        boolean anyTarget = false;
        for (AthleteDiscipline discipline : declared) {
            if (discipline.weeklySessions() == null && discipline.weeklyKm() == null) {
                continue;
            }
            anyTarget = true;
            text.append("- ").append(discipline.sport().name()).append(": ");
            if (discipline.weeklySessions() != null) {
                text.append(discipline.weeklySessions()).append(" session(s)");
            }
            if (discipline.weeklyKm() != null) {
                if (discipline.weeklySessions() != null) {
                    text.append(", ");
                }
                text.append(discipline.weeklyKm().stripTrailingZeros().toPlainString())
                        .append(" km in total across them");
            }
            text.append('\n');
        }
        if (!anyTarget) {
            text.append("- They have set no weekly target. Build the week from what they have")
                    .append(" actually trained in the weeks below, and match its shape.\n");
            return;
        }

        text.append("- PLAN THE WHOLE OF IT, not a part of it. This is a floor as well as a")
                .append(" ceiling: a week with one run in it, for somebody who runs three times a")
                .append(" week, is not their week — it is the mistake this figure exists to stop,")
                .append(" and it was made.\n")
                .append("- NOTHING IS CARRIED OVER. What is left of the week they are finishing")
                .append(" stays in that week. Do not subtract it from these numbers and do not add")
                .append(" it to them: next week starts at zero and these are its whole figures.\n")
                .append("- Where a distance is given, split it across the sessions rather than")
                .append(" putting it all in one: three runs and 40 km means three runs that add up")
                .append(" to about 40 km, not one 40 km run.\n");
    }

    /**
     * What the athlete's weeks actually look like, counted week by week.
     *
     * <p>Davide asked the planner to "valutare andamenti settimane passate", and the flat list of
     * workouts below could not support that: told the dates of eleven sessions, a model has to group
     * them into calendar weeks and count per discipline before it can see a pattern, and grouping and
     * counting is the thing it reliably gets wrong. Every other figure in this prompt is computed in
     * Java for that reason; this is the last one that was not.
     *
     * <p>It answers a question the weekly target cannot. A target is what somebody said they would
     * do; this is what they did, three or four weeks running — so a week that is nothing like their
     * usual weeks is visible as such before it is proposed, in either direction.
     *
     * <p>The week in progress is labelled, because a Tuesday with one session in it is not a week
     * with one session in it, and an unlabelled partial week reads as a collapse in training.
     *
     * <p>Free: the same rows the list below is built from, grouped.
     */
    private void appendWeeklyPattern(StringBuilder text, List<HistoryRow> rows, ZoneId zone,
            LocalDate today) {

        TrainingWeek thisWeek = TrainingWeek.containing(today);
        // Monday of the week each workout falls in -> discipline -> sessions and kilometres.
        java.util.Map<LocalDate, java.util.Map<String, double[]>> weeks = new java.util.TreeMap<>(
                java.util.Comparator.reverseOrder());

        for (HistoryRow row : rows) {
            LocalDate day = row.when().atZone(zone).toLocalDate();
            LocalDate monday = TrainingWeek.containing(day).monday();
            if (monday.isBefore(thisWeek.monday().minusWeeks(PATTERN_WEEKS - 1L))) {
                continue;
            }
            String sport = row.isGym() ? "gym" : row.sport().toLowerCase(Locale.ROOT);
            // [0] sessions, [1] kilometres.
            double[] counts = weeks.computeIfAbsent(monday, week -> new java.util.LinkedHashMap<>())
                    .computeIfAbsent(sport, name -> new double[2]);
            counts[0]++;
            if (row.distanceKm() != null) {
                counts[1] += row.distanceKm();
            }
        }
        if (weeks.isEmpty()) {
            return;
        }

        text.append("\nWHAT THEIR WEEKS ACTUALLY LOOK LIKE, counted per calendar week (Monday to")
                .append(" Sunday), newest first:\n");
        weeks.forEach((monday, bySport) -> {
            text.append("- week of ").append(monday);
            if (monday.equals(thisWeek.monday())) {
                text.append(" (THIS WEEK, still in progress)");
            }
            text.append(": ");
            text.append(bySport.entrySet().stream().map(entry -> {
                double[] counts = entry.getValue();
                String line = entry.getKey() + " x" + (int) counts[0];
                return counts[1] > 0
                        ? line + " (" + String.format(Locale.ROOT, "%.1f", counts[1]) + " km)"
                        : line;
            }).collect(java.util.stream.Collectors.joining(", ")));
            text.append('\n');
        });
        text.append("- THIS IS THE SHAPE TO STAY NEAR. A week you propose that has fewer sessions")
                .append(" than every one of these is not a cautious week, it is the wrong week —")
                .append(" and one with more is the load increase rule 3 forbids. Complete weeks")
                .append(" only: the one marked in progress is not finished and proves nothing.\n");
    }

    /**
     * What the week still owes, as a number, and the instruction not to exceed it.
     *
     * <p>Reported from the live application, and the cause of two complaints at once. The athlete had
     * done one of their two strength sessions on the Monday; the coach proposed two more, and filled
     * five consecutive days doing it. Everything it needed was in the request — the target was there
     * and yesterday's session was in the fourteen-day list — but it had to work out "how much of this
     * week is left" by grouping a flat list of workouts into calendar weeks and subtracting, and it
     * did not. It never does. A figure a model has to derive is a figure it gets wrong.
     *
     * <p>So the subtraction is done here, by the same service that draws it on the dashboard: one
     * definition of "what this week still owes", not two that can disagree. And it is stated as a
     * <em>ceiling</em> rather than as information, because the failure was not misreading the number
     * — it was proposing past it.
     *
     * <p>Free: arithmetic over rows already held.
     */
    private void appendStillOwedThisWeek(StringBuilder text, UUID userId, LocalDate today) {
        NextWorkout owed = nextWorkout.forAthlete(userId, dashboard.summaryFor(userId).effectiveRatio());
        boolean planningNextWeek = windowFor(today).nextWeek();

        // Two jobs for one number. Planning the rest of this week, it is a ceiling: what is left to
        // do, and proposing past it is the mistake this block was written for. Planning next week,
        // this week is closed and nothing can be added to it - so the same figure becomes the report
        // on the week they are finishing, which is what Davide asked the coach to open with: "a me
        // manca solo pochi km di corsa quindi deve capire che ho quasi completato il piano
        // settimanale, considerarlo e menzionarlo".
        if (planningNextWeek) {
            // A report, and worded so it cannot be mistaken for work to schedule.
            //
            // It used to print "running: 3.0 km still to run" here, and that is precisely what came
            // back: a 3.1 km run on the Monday of the NEW week, with the note "per completare
            // l'obiettivo settimanale di corsa". Davide's answer was the sentence this branch is
            // written to obey - "la programmazione deve partire da una settimana obiettivo
            // vergine". A number labelled "still to run" beside a week that is about to be planned
            // will be planned, however many rules say otherwise, so the number itself has to stop
            // looking like an instruction.
            text.append("\nHOW THE WEEK THEY ARE FINISHING WENT. THIS IS A REPORT, NOT WORK TO")
                    .append(" PLAN:\n");
            if (owed.gaps().isEmpty()) {
                text.append("- They closed it: every target they set for this calendar week is")
                        .append(" met.\n")
                        .append("- SAY SO, in the first sentence. Then plan the new week.\n");
            } else {
                owed.gaps().forEach(gap -> text.append("- ")
                        .append(gap.sport().name().toLowerCase(Locale.ROOT))
                        .append(": finished the week ")
                        .append(gap.isDistance() ? gap.kmLeft() + " km short"
                                : gap.sessionsLeft() + " session(s) short")
                        .append('\n'));
                text.append("- THAT WEEK IS OVER AND IT CLOSES AS IT IS. None of the shortfall")
                        .append(" above may appear in the week you are planning: it is not carried")
                        .append(" over, not made up and not added to anything. A session whose note")
                        .append(" says it completes the weekly target is that mistake, and it was")
                        .append(" made.\n")
                        .append("- Mention it in the rationale as history and as a near miss - a")
                        .append(" week a few kilometres short is a week nearly complete, and that")
                        .append(" is how to describe it. Then plan the new week from its own")
                        .append(" figures below.\n");
            }
        } else if (owed.gaps().isEmpty()) {
            text.append("\nWHAT THIS WEEK STILL OWES, counted from their own Monday and already"
                    + " accounting for everything they have done so far this week:\n");
            text.append("- Nothing outstanding. Every target they set for this calendar week is"
                            + " met.\n")
                    .append("- So propose LITTLE for the days that are left: anything you add is on")
                    .append(" top of a week already complete. Rest, or one easy session, is the")
                    .append(" honest answer.\n");
        } else {
            text.append("\nWHAT THIS WEEK STILL OWES, counted from their own Monday and already"
                    + " accounting for everything they have done so far this week:\n");
            owed.gaps().forEach(gap -> text.append("- ")
                    .append(gap.sport().name().toLowerCase(Locale.ROOT)).append(": ")
                    .append(gap.isDistance() ? gap.kmLeft() + " km still to run"
                            : gap.sessionsLeft() + " session(s) still to do")
                    .append('\n'));
            text.append("- THIS IS A CEILING, NOT A SUGGESTION. Do not propose more sessions in a")
                    .append(" discipline than the number still owed above, and do not propose more")
                    .append(" kilometres than are still owed. One session already done this week")
                    .append(" means one fewer to plan, and this is the arithmetic that was got")
                    .append(" wrong before it was handed over.\n");
        }
        if (owed.restAdvised() && !planningNextWeek) {
            text.append("- Their week is already well above their usual load. Propose less than the")
                    .append(" ceiling above, not more.\n");
        }
    }

    /**
     * The rest the athlete has actually had, stated rather than left to be inferred.
     *
     * <p>Rest is half of what shapes a week, and it is the half a list of workouts hides: a model
     * reading "Monday, Tuesday, Wednesday, Thursday" has to notice the absence of Friday, and it
     * reliably does not. So the days off are counted here and handed over as a fact, along with how
     * long it has been since each discipline was last trained — which is what decides whether
     * tomorrow is a hard day or an easy one.
     *
     * <p>Consecutive days at the end matter most and are said first: four days off is a return to
     * training, and one day off is the middle of a block.
     */
    private static void appendRest(StringBuilder text, List<HistoryRow> recent, ZoneId zone,
            LocalDate today) {

        text.append("\nREST — as important as the training above, and easy to miss in a list:\n");
        if (recent.isEmpty()) {
            text.append("- Nothing recorded in this window, so nothing is known about their rest"
                    + " either. Do not assume they are fresh.\n");
            return;
        }

        Set<LocalDate> trained = new java.util.HashSet<>();
        java.util.Map<String, LocalDate> lastBySport = new java.util.LinkedHashMap<>();
        for (HistoryRow row : recent) {
            LocalDate day = row.when().atZone(zone).toLocalDate();
            trained.add(day);
            String sport = row.isGym() ? "gym" : row.sport().toLowerCase(Locale.ROOT);
            lastBySport.merge(sport, day, (older, newer) -> newer.isAfter(older) ? newer : older);
        }

        int daysOffInARow = 0;
        for (LocalDate day = today; !trained.contains(day) && daysOffInARow <= HISTORY_DAYS;
                day = day.minusDays(1)) {
            daysOffInARow++;
        }
        text.append("- Days without any training, right now: ").append(daysOffInARow).append('\n');
        text.append("- Rest days in the last ").append(HISTORY_DAYS).append(": ")
                .append(HISTORY_DAYS - trained.size()).append(" of ").append(HISTORY_DAYS)
                .append('\n');
        lastBySport.forEach((sport, day) -> text.append("- Last ").append(sport).append(": ")
                .append(day).append(" (").append(java.time.temporal.ChronoUnit.DAYS.between(day, today))
                .append(" days ago)\n"));
    }

    // ---------- what comes back ----------

    /**
     * Turns the reply into a proposal, keeping only the sessions that are well-formed and allowed.
     *
     * <p>Package-private so tests can put a reply through it directly: everything interesting here
     * is what it does with a bad one, and reaching it through a mocked model would test the mock.
     *
     * <p>Bad sessions are <b>dropped, never repaired</b>. A model that answers with a 400 km Tuesday
     * or a date in November is malfunctioning, and clamping that to something plausible would be
     * this application inventing a session and attributing it to the coach.
     */
    PlanProposal parse(UUID userId, String reply, List<AthleteDiscipline> declared,
            List<AthleteGoal> goals, LocalDate today) {
        if (reply == null || reply.isBlank()) {
            return null;
        }
        Set<SportType> allowed = declared.isEmpty()
                ? EnumSet.noneOf(SportType.class)
                : EnumSet.copyOf(declared.stream().map(AthleteDiscipline::sport).toList());
        /*
          CrossFit, Hyrox e le gare a ostacoli valgono corsa e pesi.

          Come obiettivi non stanno in user_disciplines, e da soli lascerebbero questo insieme vuoto - e
          con l'insieme vuoto ogni seduta proposta viene scartata. Dal 03/10 sono anche discipline, e chi
          le dichiara le ha qui come le altre; l'obiettivo spuntato senza la disciplina vale ancora corsa e
          pesi. Chi si allena per un Hyrox non si allena per niente: corre
          e alza pesi. "CrossFit: coach deve prendere sia corsa che pesi", e le altre due lo stesso
          quando non c'e' altro a dirlo.

          Aggiunto e non sostituito: chi ha dichiarato anche la camminata continua a poterla vedere
          proposta.
        */
        if (goals.stream().anyMatch(AthleteGoal::impliesRunningAndGym)) {
            allowed.add(SportType.RUNNING);
            allowed.add(SportType.STRENGTH);
        }

        try {
            JsonNode root = json.readTree(AiPhotoRules.stripFences(reply));
            String rationale = AiPhotoRules.sanitize(root.path("rationale").asText(""));
            if (rationale.length() > LONGEST_RATIONALE) {
                rationale = rationale.substring(0, LONGEST_RATIONALE);
            }
            PlanProposal proposal = new PlanProposal(userId, rationale.isEmpty() ? null : rationale);

            for (JsonNode node : root.path("sessions")) {
                if (proposal.getSessions().size() >= MOST_SESSIONS) {
                    break;
                }
                PlanProposalSession session = sessionFrom(node, allowed, today);
                if (session != null) {
                    proposal.add(session);
                }
            }
            joinDeclaredPairs(proposal, declared);
            return proposal;

        } catch (Exception notJson) {
            // The model answered in prose, or the reply was cut short by the token ceiling.
            log.info("Training plan reply was not usable JSON: {}", notJson.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Le discipline che l'atleta ha dichiarato insieme finiscono sulla stessa data, in codice.
     *
     * <p><b>Perche' non basta chiederlo.</b> Il prompt lo chiede in due posti - il blocco HOW THE
     * WEEK DIVIDES INTO DAYS fra i fatti e la regola 2b fra le regole - ed e' stato scavalcato lo
     * stesso: <i>"non considera l'insieme a"</i>, riferito la seconda volta con palestra il martedi'
     * e camminata il mercoledi', poi palestra il sabato e camminata la domenica. Due sedute giuste,
     * quattro giornate invece di due.
     *
     * <p>Questa e' la funzione dove essere scavalcati costa, ed e' scritto in cima a questa classe:
     * un piano generato male viene <em>seguito</em>. Le altre regole che contano hanno gia' tutte un
     * controllo in Java dopo la risposta - le discipline non allenate, le date fuori settimana, i
     * numeri impossibili - e questa e' la stessa cosa per la stessa ragione.
     *
     * <p><b>Spostata e non scartata,</b> che e' l'eccezione alla regola di sopra ("si scarta, non si
     * ripara"). Scartare una camminata perche' e' finita nel giorno sbagliato toglierebbe
     * allenamento a chi non ha sbagliato niente. E spostarla non e' inventare: l'atleta ha detto
     * <em>stesso giorno</em>, quindi la data giusta e' gia' scritta nella sua dichiarazione e qui si
     * applica soltanto. E' la stessa operazione che farebbe lui trascinando la seduta, e passa dallo
     * stesso metodo.
     *
     * <p><b>L'ancora e' la disciplina con piu' sedute</b> del gruppo, e le sue date sono le giornate
     * del gruppo: sono il numero massimo, quindi ogni altro membro ci sta. A pari merito vince la
     * prima dichiarata. Chi e' gia' su una giornata del gruppo se la tiene - e se la prende prima
     * degli altri - e chi non c'e' va sulla giornata libera piu' vicina a dove il modello l'aveva
     * messo, cosi' la spaziatura che aveva in mente si perde il meno possibile.
     *
     * <p>Niente ancora, niente da fare: se il modello ha proposto una sola delle due discipline non
     * c'e' nessuna coppia da unire, e inventare la seduta mancante sarebbe questa applicazione che
     * scrive allenamento e lo attribuisce al coach.
     */
    static void joinDeclaredPairs(PlanProposal proposal, List<AthleteDiscipline> declared) {
        for (DayGroup group : dayGroups(declared)) {
            if (group.isAlone()) {
                continue;
            }

            java.util.Map<SportType, List<PlanProposalSession>> bySport =
                    new java.util.LinkedHashMap<>();
            for (SportType member : group.members()) {
                for (PlanProposalSession session : proposal.getSessions()) {
                    if (session.getSport() == member) {
                        bySport.computeIfAbsent(member, key -> new ArrayList<>()).add(session);
                    }
                }
            }
            if (bySport.size() < 2) {
                continue;
            }

            SportType anchor = null;
            for (SportType member : bySport.keySet()) {
                if (anchor == null || bySport.get(member).size() > bySport.get(anchor).size()) {
                    anchor = member;
                }
            }
            List<LocalDate> days = bySport.get(anchor).stream()
                    .map(PlanProposalSession::getPlannedOn)
                    .distinct()
                    .sorted()
                    .toList();

            for (java.util.Map.Entry<SportType, List<PlanProposalSession>> entry
                    : bySport.entrySet()) {
                if (entry.getKey() == anchor) {
                    continue;
                }
                Set<LocalDate> taken = new java.util.HashSet<>();
                // Primo giro: chi e' gia' al posto giusto se lo tiene, e lo rivendica prima che un
                // altro glielo prenda. Al contrario, una seduta gia' a posto verrebbe scalzata.
                List<PlanProposalSession> toMove = new ArrayList<>();
                for (PlanProposalSession session : entry.getValue()) {
                    if (days.contains(session.getPlannedOn()) && taken.add(session.getPlannedOn())) {
                        continue;
                    }
                    toMove.add(session);
                }
                for (PlanProposalSession session : toMove) {
                    LocalDate day = nearestFreeDay(days, taken, session.getPlannedOn());
                    if (day != null) {
                        proposal.moveSession(session.getId(), day);
                        taken.add(day);
                    }
                }
            }
        }
    }

    /** La giornata del gruppo ancora libera piu' vicina a dove la seduta stava, o null. */
    private static LocalDate nearestFreeDay(List<LocalDate> days, Set<LocalDate> taken,
            LocalDate from) {
        LocalDate best = null;
        long bestDistance = Long.MAX_VALUE;
        for (LocalDate day : days) {
            if (taken.contains(day)) {
                continue;
            }
            long distance = Math.abs(java.time.temporal.ChronoUnit.DAYS.between(from, day));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = day;
            }
        }
        return best;
    }

    /** One session from the reply, or null when it fails any of the checks. */
    private static PlanProposalSession sessionFrom(JsonNode node, Set<SportType> allowed,
            LocalDate today) {

        LocalDate day;
        try {
            day = LocalDate.parse(node.path("day").asText(""));
        } catch (RuntimeException notADate) {
            return null;
        }
        // Outside the calendar week being planned, the session is dropped rather than clamped: a
        // model that put a run on the wrong side of Sunday did not mean the Sunday.
        if (!windowFor(today).covers(day)) {
            return null;
        }

        SportType sport;
        try {
            sport = SportType.valueOf(node.path("sport").asText("").toUpperCase(Locale.ROOT));
        } catch (RuntimeException notASport) {
            return null;
        }
        if (!allowed.contains(sport)) {
            // Proposing a discipline the athlete does not train is not a session they can do.
            return null;
        }

        LocalTime time = null;
        String rawTime = node.path("time").asText("");
        if (!rawTime.isBlank() && !"null".equals(rawTime)) {
            try {
                time = LocalTime.parse(rawTime);
            } catch (RuntimeException notATime) {
                // A malformed hour is dropped rather than failing the session: the day is the part
                // that matters, and the time was optional in the first place.
                time = null;
            }
        }

        // A figure that was offered and refused takes the whole session with it. The alternative was
        // tried and is worse: keeping "Tuesday, running" after dropping the 900 km presents the
        // athlete with a session the coach never proposed - it proposed a specific, impossible one,
        // and quietly removing the impossible part is this application putting words in its mouth.
        // A session with NO figure at all is different and is kept: "Thursday, legs" is a real plan.
        BigDecimal km = null;
        if (node.hasNonNull("km") && node.path("km").isNumber()) {
            BigDecimal claimed = node.path("km").decimalValue().setScale(1, RoundingMode.HALF_UP);
            if (claimed.compareTo(SHORTEST_KM) < 0 || claimed.compareTo(LONGEST_KM) > 0) {
                return null;
            }
            km = claimed;
        }

        Short minutes = null;
        if (node.hasNonNull("minutes") && node.path("minutes").isNumber()) {
            int claimed = node.path("minutes").asInt();
            if (claimed < SHORTEST_MINUTES || claimed > LONGEST_MINUTES) {
                return null;
            }
            minutes = (short) claimed;
        }

        String note = AiPhotoRules.sanitize(node.path("note").asText(""));
        if (note.length() > LONGEST_NOTE) {
            note = note.substring(0, LONGEST_NOTE);
        }

        return new PlanProposalSession(sport, day, time, km, minutes,
                note.isEmpty() ? null : note);
    }

    /**
     * A proposal as the page draws it: the reasoning, the sessions to tick, and the days left free.
     *
     * <p>Reported from the live application: the reasoning said "I have allowed for rest days" and
     * the week underneath had a session on all five days it covered. Prose cannot be checked, so it
     * was believed.
     *
     * <p>{@code restDays} is not asked for and not believed — it is <b>derived</b> from the sessions
     * themselves: the days in the window that carry none. That makes the claim structural. A coach
     * that fills every day now says so on the card, in the athlete's own week, next to the sentence
     * claiming otherwise, and the athlete can see the contradiction without counting.
     *
     * @param restDays the days in the window with no session proposed, in order
     */
    public record ProposedWeek(String rationale, List<PlannedSessionView> sessions,
            List<LocalDate> restDays, List<ProposedDay> days) {

        static ProposedWeek of(PlanProposal proposal, LocalDate today) {
            List<PlannedSessionView> rows = new ArrayList<>();
            for (PlanProposalSession session : proposal.getSessions()) {
                rows.add(new PlannedSessionView(session.getId(), session.getSport(),
                        session.getPlannedOn(), session.getPlannedAt(), session.getDistanceKm(),
                        session.getDurationMin(), null, null, session.getNote(),
                        app.hybrx.model.PlannedStatus.PLANNED, null, null));
            }

            // One row per day of the window, whether anything is on it or not, and that does two
            // jobs at once: rest becomes visible by construction instead of by counting, and an
            // empty day is somewhere on the screen - which it has to be for a session to be dragged
            // onto it.
            //
            // The window is the calendar week (TrainingWeek), so the rows here are the same days the
            // coach was told to plan: the rest of this week Monday through Friday, and the whole of
            // next week Monday to Sunday from Saturday on. Drawing seven days from tomorrow was the
            // bug - on a Saturday the grid opened on Sunday and ran into the middle of next week.
            TrainingWeek.Window window = TrainingWeek.planningWindow(today);
            List<ProposedDay> week = new ArrayList<>();
            List<LocalDate> free = new ArrayList<>();
            for (LocalDate day = window.from(); !day.isAfter(window.to()); day = day.plusDays(1)) {
                // The loop variable moves, and a lambda needs one that does not.
                LocalDate dayOfRow = day;
                List<PlannedSessionView> onThisDay = rows.stream()
                        .filter(session -> session.plannedOn().equals(dayOfRow))
                        .toList();
                week.add(new ProposedDay(dayOfRow, onThisDay));
                if (onThisDay.isEmpty()) {
                    free.add(dayOfRow);
                }
            }
            return new ProposedWeek(proposal.getRationale(), rows, List.copyOf(free),
                    List.copyOf(week));
        }

        public boolean hasRationale() {
            return rationale != null && !rationale.isBlank();
        }

        public boolean hasRest() {
            return !restDays.isEmpty();
        }

        /**
         * The weekday names of the free days, in the athlete's language — "giovedì, domenica".
         *
         * <p>Names rather than dates: this line answers "which days am I off", and a list of dates
         * makes the reader do the conversion the card exists to save them.
         */
        public String restLabel(Locale locale) {
            return restDays.stream()
                    .map(day -> day.getDayOfWeek().getDisplayName(
                            java.time.format.TextStyle.FULL, locale))
                    .collect(java.util.stream.Collectors.joining(", "));
        }
    }

    /**
     * One day of the proposed week, and whatever is on it.
     *
     * <p>A row per day rather than a row per session, which is what lets the athlete move a session
     * by dragging it: a day with nothing on it still has to exist on the screen to be a target. It
     * also states rest without a word — an empty row is a rest day, and there is no sentence that
     * can disagree with it.
     *
     * @param day      the date, in the athlete's own calendar
     * @param sessions what the coach put on it, usually none or one
     */
    public record ProposedDay(LocalDate day, List<PlannedSessionView> sessions) {

        /** "giovedì", in the athlete's language. Java's locale data, not our translation. */
        public String dayName(Locale locale) {
            return day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, locale);
        }

        /** "14/08", under the weekday. */
        public String dayLabel() {
            return java.time.format.DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT).format(day);
        }

        /** Nothing on it: a rest day, said by the layout rather than by a claim. */
        public boolean isRest() {
            return sessions.isEmpty();
        }
    }

}
