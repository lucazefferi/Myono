package app.myono.service;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import app.myono.dto.CatalogExercise;
import app.myono.dto.GymBrief;
import app.myono.dto.GymCard;
import app.myono.dto.GymDraft;
import app.myono.dto.PlanExerciseView;
import app.myono.dto.PlanReview;
import app.myono.dto.PlanReview.Slot;
import app.myono.dto.PlanWishes;
import app.myono.dto.PlanWishes.HardRun;
import app.myono.dto.ScannedSchedule.ScannedExercise;
import app.myono.dto.TrainingPlanView;
import app.myono.model.SportType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The coach that reads a whole new plan before the athlete sees it (28/12, on weeks with the legs the day before the long run
 * and gym cards with no quadriceps: «usiamo un modello di AI apposta per questo, possibile che sbagli così?», «faglielo
 * leggere al modello»). Until then nobody did: Java writes the weeks since 09/10, and the model saw only the cards.
 *
 * <p><b>It corrects, Java writes.</b> It reads the weeks, the cards and the athlete with the training guide, and answers with
 * three closed lists: the days of the week, the turn of the hard runs, the exercises to change in the cards Myono wrote. Java
 * checks each one and drops what does not hold: the days must be the same sessions on days the athlete has, and no order
 * brings a clash ours does not have ({@link MixedWeeks#COACH_MAY_COST}); an exercise must be one this athlete may do
 * ({@link GymCardCheck#swapped}). The days and the turn stay on the plan ({@link PlanReview}, V307), for every rewriting.
 *
 * <p>One call for each proposal, in the job the waiting screen waits for ({@link PlanCardDrafts}). Without a model, a budget or
 * a readable answer the plan stays as Java wrote it: the proposal always comes. Nothing it writes reaches the athlete, only
 * days, kinds of run and exercises of the catalogue, so it carries no health boundary, like {@link PlanNoteReader}.
 *
 * <p>A plan towards a counted race keeps its phases ({@code ProgrammeWriter}) and is not read yet.
 */
@Service
public class PlanReviewer {

    private static final Logger log = LoggerFactory.getLogger(PlanReviewer.class);

    /** The lane in the register ({@code docs/prodotto/LIMITI.md}). */
    static final String FEATURE = "plan-review";

    /** The reasoning and the answer together: the answer alone is a few dozen tokens. */
    static final int MAX_REPLY_TOKENS = 6_000;

    /** The weeks written out for the coach; the ones after follow the same progression. */
    static final int MOST_WEEKS = 10;

    /** The exercises it may change in one plan: a correction, not cards written again. */
    static final int MOST_SWAPS = 5;

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final ObjectMapper json;
    private final PlanProposals proposals;
    private final PlanCalendar calendar;
    private final GymDesigner designer;
    private final TrainingPlanService plans;
    private final ExerciseCatalog catalog;
    private final UserService users;
    private final AthletePortrait portrait;
    private final AthleteClock clock;
    private final boolean on;
    private final String reasoningEffort;

    public PlanReviewer(CoachClient coach, AiBudgetGuard budget, ObjectMapper json, PlanProposals proposals,
            PlanCalendar calendar, GymDesigner designer, TrainingPlanService plans, ExerciseCatalog catalog, UserService users,
            AthletePortrait portrait, AthleteClock clock, @Value("${app.ai.plan-review:true}") boolean on,
            @Value("${app.ai.reasoning.plan-review:medium}") String reasoningEffort) {
        this.coach = coach;
        this.budget = budget;
        this.json = json;
        this.proposals = proposals;
        this.calendar = calendar;
        this.designer = designer;
        this.plans = plans;
        this.catalog = catalog;
        this.users = users;
        this.portrait = portrait;
        this.clock = clock;
        this.on = on;
        this.reasoningEffort = reasoningEffort == null || reasoningEffort.isBlank() ? "medium" : reasoningEffort.strip();
    }

    /** A proposal ready to be shown: Myono's cards, null when the plan needs none, and what the coach changed in the weeks. */
    public record Prepared(GymDraft cards, PlanReview review) implements java.io.Serializable {

        private static final long serialVersionUID = 1L;

        public Prepared {
            review = review == null ? PlanReview.NONE : review;
        }
    }

    /** An exercise of a card Myono wrote, and the one to put in its place; the card from zero. */
    public record Swap(int card, String out, String in) {
    }

    /** Whether this plan is read: the switch is on, there is a model, and the plan is not a race block. */
    public boolean reads(PlanBookService.Request request) {
        return on && request != null && request.goal() == null && coach.withoutTools().isPresent();
    }

    /**
     * The proposal after the coach has read it: the same cards and no change when it is right, or when it could not be read.
     *
     * @param drafted Myono's gym cards, just written; null when the plan needs none
     * @param asked   what the athlete asked those cards for, as they were designed
     */
    public Prepared review(UUID userId, PlanBookService.Request request, GymDraft drafted, GymBrief asked) {
        Prepared asItWas = new Prepared(drafted, PlanReview.NONE);
        if (!reads(request)) {
            return asItWas;
        }
        GymProgress.current().reviewing();
        long began = System.nanoTime();
        try {
            PlanProposals.ToReview plan = proposals.toReview(userId, request, drafted);
            if (plan == null || plan.weeks().stream().allMatch(week -> week.sessions().isEmpty())) {
                return asItWas;
            }
            GymDraft cards = drafted == null || drafted.failed() ? null : drafted;
            GymDesigner.Hands hands = cards == null ? null : designer.handsFor(userId, asked);
            Set<SportType> sports = sportsOf(plan.weeks());
            String reply = ask(userId, instructions(sports, hands),
                    athlete(userId) + thePlan(userId, request, plan, cards, hands));
            if (reply == null) {
                return asItWas;
            }
            Prepared corrected = corrected(userId, request, plan.weeks(), cards, hands, reply);
            log.info("Plan review for user {}: days {}, runs {}, {} exercise(s) changed, {} ms", userId,
                    corrected.review().days().isEmpty() ? "kept" : "changed",
                    corrected.review().runs().isEmpty() ? "kept" : "changed", changed(cards, corrected.cards()),
                    (System.nanoTime() - began) / 1_000_000);
            return corrected.cards() == null ? new Prepared(drafted, corrected.review()) : corrected;
        } catch (RuntimeException e) {
            log.warn("The plan review failed for user {}: {}", userId, e.toString());
            return asItWas;
        }
    }

    private static long changed(GymDraft before, GymDraft after) {
        if (before == null || after == null) {
            return 0;
        }
        Set<String> had = before.cards().stream().flatMap(card -> card.exercises().stream()).map(ScannedExercise::catalogId)
                .collect(Collectors.toSet());
        return after.cards().stream().flatMap(card -> card.exercises().stream()).map(ScannedExercise::catalogId)
                .filter(id -> !had.contains(id)).count();
    }

    // ---------- the call ----------

    /**
     * The answer, or null. Not counted in the calls of the minute: it is the end of a proposal that has just made the others,
     * and the athlete's budget and the slots are asked all the same.
     */
    private String ask(UUID userId, String system, String user) {
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null || !budget.tryAcquireCallSlot(userId)) {
            return null;
        }
        try {
            AiBudgetGuard.Reservation reservation = budget.reserve(userId, FEATURE);
            if (reservation.refused()) {
                return null;
            }
            long began = System.nanoTime();
            ChatResponse response = client.prompt()
                    .options(OpenAiChatOptions.builder().maxTokens(MAX_REPLY_TOKENS).reasoningEffort(reasoningEffort))
                    .system(system)
                    .user(user)
                    .call()
                    .chatResponse();
            budget.recordSpend(reservation.callId(), response);
            GymDesigner.logTheCall(userId, "Plan review call", reasoningEffort, began, response);
            return ModelReply.text(response);
        } catch (RuntimeException e) {
            log.warn("The plan review call failed for user {}: {}", userId, e.toString());
            return null;
        } finally {
            budget.releaseCallSlot(userId);
        }
    }

    // ---------- what the coach reads ----------

    /** The guide first, the same for every athlete, then the exercises of this one's cards, and the task. */
    static String instructions(Set<SportType> sports, GymDesigner.Hands hands) {
        return TrainingGuide.review(TrainingGuide.forRunning(sports), sports.contains(SportType.STRENGTH))
                + (hands == null ? "" : hands.promptBlock()) + CONTRACT;
    }

    /** What to look for, and the closed answer. The rules are the ones Java follows too: said here to be checked, not learnt. */
    static final String CONTRACT = """

            You are the head coach. A program wrote the training plan below - the weeks by fixed rules, the gym cards by
            another coach - and the athlete has not seen it yet. Read ALL of it, every week and every card, as you would before
            signing it with your name, and correct what a good coach would not sign. Fixed rules miss things: look for them.

            CHECK, IN THIS ORDER
            1. The legs across the days. Leg work in the gym - a leg card, or a few sets for the legs inside an upper-body
               card - is never the day before a hard or a long run. Two of hard run and long run are never on consecutive
               days. The heaviest leg card is as far from the next hard or long run as the week allows. Sunday is followed by
               the next Monday: read that passage too.
            2. The same muscles. Two cards that load the same muscles have at least a day between them, where the week has
               room for it. The rest days are spread, not all together.
            3. The runs. Week after week they change: the kind of hard run takes turns, the long run grows and is lighter in a
               deload. The turn suits this athlete and what they train for.
            4. The gym cards, as one week. Every big muscle group is trained, the quadriceps too. For somebody who also runs,
               the upper body still has at least half of the week's exercises, and the legs are not only the back of the legs
               (deadlifts, hip thrusts, leg curls, hyperextensions). Pulls at least as many as pushes, and both horizontal and
               vertical.
            5. What the athlete said: the days they cannot train, a sport on its day, no hard session on a day, an exercise
               they named. Never go against it.

            A plan that is right stays as it is: an empty answer is a good answer. Never change for taste, and never to say
            that you did something.

            THE CODES of the sessions: running-hard, running-long, running-easy, and the same for every other sport; for the
            gym strength-legs, strength-upper (no leg work), strength-whole (the upper body and some leg work in one card),
            strength-light (heavy on neither).

            ANSWER with one JSON object and nothing else:
            {"days":{},"runs":[],"swaps":[]}
            - "days": the order of the TYPICAL WEEK, only when it is wrong; it is used for every week. All its codes, each as
              many times as the typical week has it, every one on its own weekday and never on a day they cannot train:
              {"MONDAY":"strength-upper","WEDNESDAY":"running-hard","THURSDAY":"strength-legs","SUNDAY":"running-long"}.
              {} when the order is right.
            - "runs": the hard runs in the order they take turns, one to four of "threshold", "intervals", "fartlek", "hills",
              only when the turn in the plan does not suit this athlete. [] when it is right, when the athlete chose the
              turn, and when the plan has no hard runs.
            - "swaps": exercises to replace, only in the cards written by Myono, at most 5:
              [{"card":1,"out":"the id in the card","in":"an id of THE EXERCISES YOU MAY USE that no card has"}]. The sets
              stay, so put an exercise of the same weight in the session. Never one marked "asked". [] when the cards are
              right.
            """;

    private String athlete(UUID userId) {
        StringBuilder text = new StringBuilder();
        IntakePrompt.appendTo(text, users.getIntake(userId));
        portrait.appendTo(text, userId, clock.today(userId), clock.zoneOf(userId));
        return text.toString();
    }

    /** The plan in words: what was asked, the weeks day by day with the code of each session, and the cards they run. */
    private String thePlan(UUID userId, PlanBookService.Request request, PlanProposals.ToReview plan, GymDraft drafted,
            GymDesigner.Hands hands) {
        List<Shown> cards = cardsOf(userId, request, plan, drafted, hands);
        Map<UUID, Integer> numbers = new java.util.HashMap<>();
        for (int i = 0; i < cards.size(); i++) {
            numbers.put(cards.get(i).id(), i + 1);
        }
        StringBuilder text = new StringBuilder("\nTHE PLAN, AS THE PROGRAM WROTE IT.\n");
        text.append("Purpose: ").append(request.purposes() == null ? "" : request.purposes().stream()
                .map(purpose -> purpose.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "))).append(". ")
                .append(plan.weeks().size()).append(" weeks.\n");
        saidBy(request, text);
        if (hands != null && hands.words() != null && !hands.words().isBlank()) {
            text.append("What they wrote for the gym cards: \"").append(hands.words().replace('"', '\'')).append("\"\n");
        }
        text.append("\nTHE WEEKS\n");
        for (MixedWeeks.Week week : plan.weeks().subList(0, Math.min(MOST_WEEKS, plan.weeks().size()))) {
            text.append("Week ").append(week.number()).append(week.deload() ? " (deload): " : ": ")
                    .append(week.sessions().stream().map(one -> dayOf(one) + " " + inWords(one.session(), numbers))
                            .collect(Collectors.joining(" | "))).append('\n');
        }
        if (plan.weeks().size() > MOST_WEEKS) {
            text.append("The weeks after these follow the same progression.\n");
        }
        MixedWeeks.Week typical = typical(plan.weeks());
        text.append("\nTHE TYPICAL WEEK is week ").append(typical.number()).append(": ")
                .append(typical.sessions().stream().map(one -> dayOf(one) + " " + MixedWeeks.slotOf(one.session()).code())
                        .collect(Collectors.joining(", "))).append(".\n");
        if (!cards.isEmpty()) {
            text.append("\nTHE GYM CARDS\n");
            for (int i = 0; i < cards.size(); i++) {
                text.append("Card ").append(i + 1).append(" \"").append(cards.get(i).name()).append("\" (")
                        .append(cards.get(i).myono() ? "written by Myono" : "chosen by the athlete: it cannot change")
                        .append("): ").append(String.join("; ", cards.get(i).exercises())).append('\n');
            }
        }
        return text.toString();
    }

    /** The days and the turns the athlete asked for: what no correction may touch. */
    private static void saidBy(PlanBookService.Request request, StringBuilder text) {
        if (request.daysOff() != null && !request.daysOff().isEmpty()) {
            text.append("They cannot train on: ").append(names(request.daysOff())).append(".\n");
        }
        PlanWishes wishes = request.wishes() == null ? PlanWishes.NONE : request.wishes();
        wishes.sports().forEach((day, sport) -> text.append("They want ").append(sport.name().toLowerCase(Locale.ROOT))
                .append(" on ").append(day.name()).append(".\n"));
        wishes.never().forEach((day, sports) -> sports.forEach(sport -> text.append("Never ")
                .append(sport.name().toLowerCase(Locale.ROOT)).append(" on ").append(day.name()).append(".\n")));
        if (!wishes.easy().isEmpty()) {
            text.append("No hard session on: ").append(names(wishes.easy())).append(".\n");
        }
        if (wishes.apart()) {
            text.append("Never the same sport two days in a row.\n");
        }
        if (!wishes.runs().isEmpty()) {
            text.append("They chose the turn of the hard runs: ").append(wishes.runs().stream()
                    .map(run -> run.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "))).append(".\n");
        }
    }

    private static String names(Set<DayOfWeek> days) {
        return days.stream().sorted().map(DayOfWeek::name).collect(Collectors.joining(", "));
    }

    private static String dayOf(MixedWeeks.Placed placed) {
        return placed.session().day().getDayOfWeek().name();
    }

    /** «strength-legs card 1», «running-long Long run · 12 km at 6:00/km». */
    private String inWords(PlanWriter.Session one, Map<UUID, Integer> numbers) {
        Integer card = one.scheduleId() == null ? null : numbers.get(one.scheduleId());
        return MixedWeeks.slotOf(one).code() + (card != null ? " card " + card : " " + calendar.inShort(one));
    }

    /** A card as the coach reads it. */
    private record Shown(UUID id, String name, boolean myono, List<String> exercises) {
    }

    /** The cards of the plan in one numbering: Myono's first, in the order of the draft, which is the one a swap names. */
    private List<Shown> cardsOf(UUID userId, PlanBookService.Request request, PlanProposals.ToReview plan, GymDraft drafted,
            GymDesigner.Hands hands) {
        List<Shown> cards = new ArrayList<>();
        if (drafted != null) {
            for (int i = 0; i < drafted.cards().size(); i++) {
                GymCard card = drafted.cards().get(i);
                cards.add(new Shown(i < plan.saved().size() ? plan.saved().get(i) : UUID.randomUUID(), card.name(),
                        hands != null, card.exercises().stream().map(one -> line(one.catalogId(), one.name(),
                                one.sets().size(), one.sets().isEmpty() ? null : one.sets().get(0).reps())
                                + (hands != null && hands.named().contains(one.catalogId()) ? " asked" : "")).toList()));
            }
        }
        List<UUID> own = request.gym() == null ? List.of() : request.gym().cards();
        for (TrainingPlanView card : plans.withIds(userId, own)) {
            cards.add(new Shown(card.id(), card.name(), false, card.exercises().stream().map(this::line).toList()));
        }
        return cards;
    }

    private String line(PlanExerciseView one) {
        return line(one.catalogId(), one.name(), one.sets() == null ? 0 : one.sets().size(),
                one.sets() == null || one.sets().isEmpty() ? null : one.sets().get(0).reps());
    }

    /** «Leg_Extensions 3x10-15 [quadriceps]»: the id where there is one, because the swaps are asked by id. */
    private String line(String id, String name, int sets, String reps) {
        Optional<CatalogExercise> known = id == null ? Optional.empty() : catalog.find(id);
        return (known.isPresent() ? id : name) + " " + sets + (reps == null || reps.isBlank() ? " sets" : "x" + reps)
                + known.map(one -> " [" + GymCatalogue.muscles(one.primaryMuscles()) + "]").orElse("");
    }

    private static Set<SportType> sportsOf(List<MixedWeeks.Week> weeks) {
        return weeks.stream().flatMap(week -> week.sessions().stream()).map(one -> one.session().sport())
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
    }

    /**
     * The week the coach orders for all of them: a loading one with every session and no test, the first; without one, the
     * first of those with the most sessions.
     */
    static MixedWeeks.Week typical(List<MixedWeeks.Week> weeks) {
        java.util.Comparator<MixedWeeks.Week> most = java.util.Comparator
                .comparingInt((MixedWeeks.Week week) -> week.sessions().size())
                .thenComparingInt(week -> week.deload() ? 0 : 1)
                .thenComparingInt(week -> week.sessions().stream()
                        .anyMatch(one -> PlanTests.Test.is(one.session().workout())) ? 0 : 1)
                .thenComparingInt(week -> -week.number());
        return weeks.stream().max(most).orElseThrow();
    }

    // ---------- what Java takes of the answer ----------

    /** The corrections that hold, on the cards and for the weeks; the others are left out, each by itself. */
    Prepared corrected(UUID userId, PlanBookService.Request request, List<MixedWeeks.Week> weeks, GymDraft cards,
            GymDesigner.Hands hands, String reply) {
        JsonNode root;
        try {
            root = json.readTree(AiPhotoRules.stripFences(reply));
        } catch (RuntimeException unreadable) {
            log.info("A plan review that does not read, for user {}", userId);
            return new Prepared(cards, PlanReview.NONE);
        }
        Map<DayOfWeek, Slot> days = days(root.path("days"), typical(weeks), request);
        List<HardRun> runs = runs(root.path("runs"), weeks, request);
        GymDraft after = cards;
        List<Swap> swaps = swaps(root.path("swaps"));
        if (cards != null && hands != null && !swaps.isEmpty()) {
            after = GymDraft.of(designer.swapped(userId, hands, cards.cards(), swaps)).withMethod(cards.method());
        }
        return new Prepared(after, new PlanReview(days, runs));
    }

    /**
     * The coach's week, or empty when it is ours already or does not hold: the same sessions as the typical week, each once, on
     * days the athlete has.
     */
    static Map<DayOfWeek, Slot> days(JsonNode node, MixedWeeks.Week typical, PlanBookService.Request request) {
        Map<DayOfWeek, Slot> ours = new EnumMap<>(DayOfWeek.class);
        typical.sessions().forEach(one -> ours.put(one.session().day().getDayOfWeek(), MixedWeeks.slotOf(one.session())));
        Map<DayOfWeek, Slot> theirs = new EnumMap<>(DayOfWeek.class);
        PlanWishes wishes = request.wishes() == null ? PlanWishes.NONE : request.wishes();
        for (Map.Entry<String, JsonNode> one : node.properties()) {
            DayOfWeek day = PlanReview.day(one.getKey());
            Slot slot = Slot.read(one.getValue().asString(""));
            if (day == null || slot == null || request.daysOff() != null && request.daysOff().contains(day)
                    || wishes.never(day, slot.sport())) {
                return Map.of();
            }
            theirs.put(day, slot);
        }
        return theirs.equals(ours) || !counts(theirs).equals(counts(ours)) ? Map.of() : theirs;
    }

    private static Map<Slot, Long> counts(Map<DayOfWeek, Slot> days) {
        return days.values().stream().collect(Collectors.groupingBy(slot -> slot, Collectors.counting()));
    }

    /** The turn of the hard runs, for a plan that has some and an athlete who did not choose it. */
    static List<HardRun> runs(JsonNode node, List<MixedWeeks.Week> weeks, PlanBookService.Request request) {
        boolean chosen = request.wishes() != null && !request.wishes().runs().isEmpty();
        boolean hard = weeks.stream().flatMap(week -> week.sessions().stream()).map(MixedWeeks.Placed::session)
                .anyMatch(one -> TrainingGuide.RUNS.contains(one.sport()) && PlanWriter.HARD_RUNS.contains(one.workout()));
        if (chosen || !hard) {
            return List.of();
        }
        List<HardRun> runs = new ArrayList<>();
        node.forEach(one -> Optional.ofNullable(PlanReview.hardRun(one.asString(""))).ifPresent(runs::add));
        return runs;
    }

    /** The changes asked, the first {@link #MOST_SWAPS}: each one is checked when it is made ({@link GymDesigner#swapped}). */
    static List<Swap> swaps(JsonNode node) {
        List<Swap> swaps = new ArrayList<>();
        node.forEach(one -> swaps.add(new Swap(one.path("card").asInt(0) - 1, one.path("out").asString(""),
                one.path("in").asString(""))));
        return swaps.subList(0, Math.min(MOST_SWAPS, swaps.size()));
    }

}
