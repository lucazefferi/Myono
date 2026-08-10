package app.koraei.service;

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

import app.koraei.dto.AthleteDiscipline;
import app.koraei.dto.AthleteProfile;
import app.koraei.dto.HistoryRow;
import app.koraei.dto.MemoryEntry;
import app.koraei.dto.PlannedSessionView;
import app.koraei.model.AthleteGoal;
import app.koraei.model.PlanProposal;
import app.koraei.model.PlanProposalSession;
import app.koraei.model.SportType;
import app.koraei.repository.PlanProposalRepository;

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

    /** The days the proposal may cover: from tomorrow through the following week. */
    private static final int WINDOW_DAYS = 7;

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

    /** How many of the athlete's notes travel with the request. Newest first, oldest dropped. */
    private static final int MAX_NOTES = 20;

    private final PlanProposalRepository proposals;
    private final PlannedSessionService planned;
    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AiMetrics metrics;
    private final AthleteLanguage language;
    private final AthleteClock clock;
    private final UserService users;
    private final TrainingHistoryService history;
    private final MemoryService memory;
    private final DashboardService dashboard;
    private final ObjectMapper json;

    public PlanProposalService(PlanProposalRepository proposals, PlannedSessionService planned,
            CoachClient coach, AiBudgetGuard budget, AiMetrics metrics, AthleteLanguage language,
            AthleteClock clock, UserService users, TrainingHistoryService history,
            MemoryService memory, DashboardService dashboard, ObjectMapper json) {
        this.proposals = proposals;
        this.planned = planned;
        this.coach = coach;
        this.budget = budget;
        this.metrics = metrics;
        this.language = language;
        this.clock = clock;
        this.users = users;
        this.history = history;
        this.memory = memory;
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
        return proposals.findByUserId(userId).map(ProposedWeek::of);
    }

    /**
     * Asks the coach for a week.
     *
     * @return null when a proposal was written, or a message key saying why there is none
     */
    @Transactional
    public String propose(UUID userId) {
        List<AthleteDiscipline> declared = users.getDisciplines(userId);
        if (declared.isEmpty()) {
            // Nothing to plan with. Asking anyway would spend an interaction to be told the same.
            return "planned.propose.error.noDisciplines";
        }

        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            return "planned.propose.error.unavailable";
        }
        AiBudgetGuard.Refusal refusal = budget.checkAllowance(userId);
        if (refusal != null) {
            return switch (refusal) {
                case TOO_FAST -> "planned.propose.error.tooFast";
                case DAILY_CAP_REACHED -> "planned.propose.error.dailyCap";
                case SYSTEM_BUSY -> "planned.propose.error.busy";
            };
        }
        if (!budget.tryAcquireCallSlot()) {
            return "planned.propose.error.busy";
        }
        budget.recordCall(userId, "training-plan");

        LocalDate today = clock.today(userId);
        long start = System.currentTimeMillis();
        String reply;
        try {
            ChatResponse response = client.prompt()
                    .options(ChatOptions.builder().maxTokens(MAX_REPLY_TOKENS).build())
                    .system(language.instructionFor(userId) + instructions(today))
                    .user(contextFor(userId, declared, today))
                    .call()
                    .chatResponse();

            var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
            metrics.recordChat(System.currentTimeMillis() - start, true,
                    usage == null ? null : usage.getPromptTokens(),
                    usage == null ? null : usage.getCompletionTokens());
            reply = response.getResult().getOutput().getText();

        } catch (RuntimeException e) {
            log.warn("Training plan proposal failed for user {}: {}", userId, e.toString());
            metrics.recordChat(System.currentTimeMillis() - start, false, null, null);
            return "planned.propose.error.providerDown";
        } finally {
            budget.releaseCallSlot();
        }

        PlanProposal proposal = parse(userId, reply, declared, today);
        if (proposal == null || proposal.getSessions().isEmpty()) {
            return "planned.propose.error.notUsable";
        }
        // One at a time: a second week on screen beside the first is a decision nobody asked to make.
        proposals.deleteByUserId(userId);
        proposals.flush();
        proposals.save(proposal);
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
    public int accept(UUID userId, List<UUID> keptIds) {
        PlanProposal proposal = proposals.findByUserId(userId).orElse(null);
        if (proposal == null) {
            return 0;
        }
        Set<UUID> kept = Set.copyOf(keptIds == null ? List.of() : keptIds);
        int accepted = 0;
        for (PlanProposalSession session : proposal.getSessions()) {
            if (!kept.contains(session.getId())) {
                continue;
            }
            planned.adopt(userId, session.getSport(), session.getPlannedOn(),
                    session.getPlannedAt(), session.getDistanceKm(), session.getDurationMin(),
                    session.getNote());
            accepted++;
        }
        proposals.deleteByUserId(userId);
        return accepted;
    }

    /** Throws the whole thing away. Nothing is kept: it was never the athlete's. */
    @Transactional
    public void discard(UUID userId) {
        proposals.deleteByUserId(userId);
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
        return """
                You are the athlete's coach, proposing ONE WEEK of training. Your answer will be
                shown to them for approval, session by session, and only what they accept becomes
                their plan. Nothing you write is applied on its own.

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
                3. DO NOT STEP UP THE LOAD. Look at what they have actually done in the last two
                   weeks and stay near it. A week that is much bigger than the one before is how
                   people get injured, and this is the single most common way a generated plan does
                   harm. If their recent weeks are empty, start small and say why.
                4. RESPECT THEIR OWN WEEKLY TARGETS where they have set them, as a ceiling rather
                   than a quota: being under is fine, being over is not.
                5. REST IS A DECISION, not the absence of one. Do not fill seven days. Say in the
                   rationale which days are rest and why.
                6. NO TIME OF DAY unless you have a reason from what they told you. Leave "time"
                   null. An hour nobody chose is an hour they will be held to.
                7. ONE NOTE PER SESSION, one short line, saying what it is FOR - "easy, to recover
                   from Saturday" - not what it is. They can see it is a run.
                8. THE RATIONALE IS FOR THEM TO DISAGREE WITH. Two or three sentences on why the
                   week is shaped this way, naming the specific thing that decided it: a goal, a
                   note, the week they have just had. Not a description of the list below it.

                Dates must be real dates between %s and %s inclusive, in the athlete's own calendar.
                Use "km" for disciplines measured in distance and "minutes" for the rest; leave the
                other null. Never both.

                Write the rationale and the notes in the athlete's language.
                """.formatted(today.plusDays(1), today.plusDays(WINDOW_DAYS));
    }

    /** Everything the coach needs to know about this athlete to shape a week for them. */
    private String contextFor(UUID userId, List<AthleteDiscipline> declared, LocalDate today) {
        StringBuilder text = new StringBuilder();
        AthleteProfile profile = users.getProfile(userId);
        ZoneId zone = clock.zoneOf(userId);

        text.append("TODAY IS ").append(today).append(" (")
                .append(today.getDayOfWeek().name().toLowerCase(Locale.ROOT)).append(").\n\n");

        text.append("THE ATHLETE\n");
        if (profile.birthDate() != null) {
            text.append("- Age: ")
                    .append(java.time.Period.between(profile.birthDate(), today).getYears())
                    .append('\n');
        }
        if (profile.sex() != null) {
            text.append("- Sex: ").append(profile.sex().name().toLowerCase(Locale.ROOT)).append('\n');
        }
        if (profile.weightKg() != null) {
            text.append("- Weight: ").append(profile.weightKg()).append(" kg\n");
        }

        text.append("\nDISCIPLINES THEY TRAIN, and the weekly target they set themselves:\n");
        for (AthleteDiscipline discipline : declared) {
            text.append("- ").append(discipline.sport().name());
            if (discipline.weeklyKm() != null) {
                // stripTrailingZeros: the column is a two-decimal numeric, so a target of 40 arrives
                // as "40.00" and reads in the prompt as a precision nobody set.
                text.append(": ").append(discipline.weeklyKm().stripTrailingZeros().toPlainString())
                        .append(" km a week");
            } else if (discipline.weeklySessions() != null) {
                text.append(": ").append(discipline.weeklySessions()).append(" sessions a week");
            } else {
                text.append(": no target set");
            }
            text.append('\n');
        }

        List<AthleteGoal> goals = users.getGoals(userId);
        if (!goals.isEmpty()) {
            text.append("\nWHAT THEY ARE TRAINING FOR: ");
            text.append(goals.stream().map(goal -> goal.name().toLowerCase(Locale.ROOT))
                    .collect(java.util.stream.Collectors.joining(", ")));
            text.append('\n');
        }

        // The notes come before the training on purpose: rule 1 is that they beat everything, and a
        // rule stated after the numbers it overrides is a rule the model reads second.
        List<MemoryEntry> notes = memory.listAll(userId);
        text.append("\nWHAT THEY HAVE TOLD YOU (their notes and yours). READ THESE FIRST:\n");
        if (notes.isEmpty()) {
            text.append("- Nothing yet.\n");
        } else {
            notes.stream().limit(MAX_NOTES)
                    .forEach(note -> text.append("- ").append(note.content()).append('\n'));
        }

        // Every source in one list: sessions logged in the app, imported from Strava, and anything
        // a wearable sent. The athlete does not think of those as different training and neither
        // should the plan - a week built from half their workouts would step the load up without
        // knowing it.
        text.append("\nWHAT THEY HAVE ACTUALLY TRAINED IN THE LAST ").append(HISTORY_DAYS)
                .append(" DAYS — every source, the app and everything synced. Stay near this:\n");
        LocalDate from = today.minusDays(HISTORY_DAYS);
        List<HistoryRow> recent = history.page(userId, 0).stream()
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

        appendRest(text, recent, zone, today);

        Double ratio = dashboard.summaryFor(userId).effectiveRatio();
        if (ratio != null) {
            text.append("\nTheir last seven days against their usual week: ")
                    .append(String.format(Locale.ROOT, "%.2f", ratio))
                    .append(ratio > 1.5 ? " — well above. This week should be lighter.\n" : "\n");
        }

        // What they have already written down for those days, so the proposal adds to their week
        // rather than proposing a session they already planned.
        List<PlannedSessionView> already = planned.weekAhead(userId);
        if (!already.isEmpty()) {
            text.append("\nALREADY IN THEIR PLAN for the days ahead — do not propose these again:\n");
            already.forEach(session -> text.append("- ").append(session.plannedOn()).append(": ")
                    .append(session.sport().name().toLowerCase(Locale.ROOT)).append('\n'));
        }

        return text.toString();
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
    PlanProposal parse(UUID userId, String reply, List<AthleteDiscipline> declared, LocalDate today) {
        if (reply == null || reply.isBlank()) {
            return null;
        }
        Set<SportType> allowed = declared.isEmpty()
                ? EnumSet.noneOf(SportType.class)
                : EnumSet.copyOf(declared.stream().map(AthleteDiscipline::sport).toList());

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
            return proposal;

        } catch (Exception notJson) {
            // The model answered in prose, or the reply was cut short by the token ceiling.
            log.info("Training plan reply was not usable JSON: {}", notJson.toString());
            return null;
        }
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
        if (day.isBefore(today) || day.isAfter(today.plusDays(WINDOW_DAYS))) {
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

    /** A proposal as the page draws it: the reasoning, and the sessions to tick. */
    public record ProposedWeek(String rationale, List<PlannedSessionView> sessions) {

        static ProposedWeek of(PlanProposal proposal) {
            List<PlannedSessionView> rows = new ArrayList<>();
            for (PlanProposalSession session : proposal.getSessions()) {
                rows.add(new PlannedSessionView(session.getId(), session.getSport(),
                        session.getPlannedOn(), session.getPlannedAt(), session.getDistanceKm(),
                        session.getDurationMin(), null, null, session.getNote(),
                        app.koraei.model.PlannedStatus.PLANNED, null, null));
            }
            return new ProposedWeek(proposal.getRationale(), rows);
        }

        public boolean hasRationale() {
            return rationale != null && !rationale.isBlank();
        }
    }
}
