package app.myono.service;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import app.myono.dto.SportCardBrief;
import app.myono.dto.SportCardDraft;
import app.myono.dto.TextLimits;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;

/**
 * The coach that writes a card of a sport the app does not have (12/12, Luca: <i>«modello deve capire che disciplina e
 * creare delle schede opportune, situazionalmente (tipo per corsa a ostacoli, bicicletta, nuoto, calcio, mma ecc deve capire
 * e creare delle schede sensate)»</i>).
 *
 * <p><b>The model reads the sport and writes the session in words</b>: a title and how it is done for each block, because
 * a block of MMA or of swimming has no pace and no station. It also says when the name is one of our sports
 * ({@code "ours"}): then the page opens that sport's creation instead.
 *
 * <p><b>Java checks</b> ({@link #faults}): the blocks, their bounds, the words' length, and how long the session lasts
 * against the minutes asked - after stretching the single work blocks to them ({@link #fitted}). The words are the coach's
 * free text for the athlete, so they pass {@link CoachTopicPolicy} and the {@link SecondCheck}: what crosses is asked again
 * once, with the reason, and what still crosses is not shown. Every call goes through {@link AiBudgetGuard}, in the
 * {@value #LANE} lane, outside any transaction.
 */
@Service
public class SportCardDesigner {

    private static final Logger log = LoggerFactory.getLogger(SportCardDesigner.class);

    /** The ledger lane of these calls. */
    static final String LANE = "sport-card";

    /** Ten blocks with their words: about a thousand tokens of answer. The ceiling is for the reasoning. */
    static final int MAX_REPLY_TOKENS = 4000;

    /** How many times the model is asked to fix what Java refused. */
    static final int REPAIRS = 1;

    /** The reasoning when the property is missing: low, one card is a small design. */
    static final String REASONING = "low";

    /** At most this many blocks in a card. */
    static final int MOST_BLOCKS = 10;

    /** The time a card may take against the minutes asked: from 70% to 125%. */
    static final double SHORTEST = 0.70;
    static final double LONGEST = 1.25;

    /** The longest «how» the model may write; the column takes {@link TextLimits#BLOCK_HOW}. */
    static final int HOW_MOST = 300;

    /** The longest «why». */
    static final int WHY_MOST = 200;

    /** The sports of ours the model may name. */
    static final Set<SportType> OURS = EnumSet.of(SportType.RUNNING, SportType.TRAIL, SportType.STRENGTH,
            SportType.HYROX, SportType.CROSSFIT, SportType.OCR);

    private static final Set<TrainingPlanBlock.Kind> KINDS =
            EnumSet.of(TrainingPlanBlock.Kind.WARMUP, TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Kind.COOLDOWN);

    private static final String SURFACE = "sport card designer";

    /** The answer the model must give. Part of the prompt: rewording it changes what is asked. */
    static final String CONTRACT = """

            You write ONE training session for the sport the athlete names below, a sport this app has no card of its own
            for. First decide what the sport is.
            - If it is one of the app's own sports - road running (RUNNING), trail running (TRAIL), gym or weight training
              or calisthenics (STRENGTH), Hyrox (HYROX), CrossFit (CROSSFIT), obstacle course racing (OCR) - answer ONLY
              {"ours":"RUNNING"} with that sport.
            - Otherwise answer ONLY with JSON, no prose:
            {"why":"...","blocks":[{"kind":"WARMUP|WORK|COOLDOWN","title":"...","how":"...","repeats":1,"seconds":600,\
            "metres":null,"aboutSeconds":null,"recoverySeconds":null}]}
            - "title": 2-6 words, at most 60 characters. "how": what the athlete does in this block, concretely for this
              sport - drills, exercises, technique, intensity as an effort (easy, steady, hard, all-out) - at most 300
              characters. "why": one sentence, at most 200 characters, on why this session for this athlete. All three in the
              athlete's language.
            - Every block has EITHER "seconds" (10-7200) for ONE repeat, OR "metres" (25-100000) when the sport counts
              distance (swimming lengths, cycling) together with "aboutSeconds", how long one repeat takes.
            - "repeats" 1-30. "recoverySeconds" (10-900) only on a block with more than one repeat: the rest after each.
            - 3 to 10 blocks: a warm-up first, at least one WORK block, a cool-down last. The whole session lasts about the
              minutes asked, rests included.
            - A team sport is trained alone here: technique with the ball or the tool, footwork, conditioning for its
              efforts - never a match or a drill that needs a team.
            - Never write a heart rate or a pace: the athlete did not give them. Never a diet, a supplement or a medicine.
            - Respect the athlete's injuries, pains and notes: an injury the sport loads means an easier session, never a
              harder one.
            """;

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AthleteLanguage language;
    private final UserService users;
    private final AthleteClock clock;
    private final AthletePortrait portrait;
    private final CoachTopicPolicy topicPolicy;
    private final SecondCheck secondCheck;
    private final ObjectMapper json;

    private String reasoningEffort = REASONING;

    @org.springframework.beans.factory.annotation.Autowired
    void setReasoningEffort(
            @org.springframework.beans.factory.annotation.Value("${app.ai.reasoning.sport-cards:low}") String effort) {
        this.reasoningEffort = effort == null || effort.isBlank() ? REASONING : effort.strip();
    }

    public SportCardDesigner(CoachClient coach, AiBudgetGuard budget, AthleteLanguage language, UserService users,
            AthleteClock clock, AthletePortrait portrait, CoachTopicPolicy topicPolicy, SecondCheck secondCheck,
            ObjectMapper json) {
        this.coach = coach;
        this.budget = budget;
        this.language = language;
        this.users = users;
        this.clock = clock;
        this.portrait = portrait;
        this.topicPolicy = topicPolicy;
        this.secondCheck = secondCheck;
        this.json = json;
    }

    /** Whether there is a model to ask: without, «Me la scrive Myono» is not drawn. */
    public boolean isAvailable() {
        return coach.withoutTools().isPresent();
    }

    /** The card the athlete asked for, not saved: the proposal. */
    public SportCardDraft design(UUID userId, SportCardBrief brief) {
        GymProgress progress = GymProgress.current();
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            return SportCardDraft.problem("plan.write.error.unavailable");
        }
        String system = language.instructionFor(language.of(userId)) + CONTRACT;
        StringBuilder athlete = new StringBuilder();
        IntakePrompt.appendTo(athlete, users.getIntake(userId));
        portrait.appendTo(athlete, userId, clock.today(userId), clock.zoneOf(userId));
        String request = requestBlock(brief);
        progress.writing(1);
        Answer answer = ask(userId, client, system, athlete + request);
        if (answer.failed()) {
            return SportCardDraft.problem(answer.errorKey());
        }
        progress.checking();
        Reading reading = read(answer.text());
        if (reading.ours() != null) {
            return SportCardDraft.oursIs(brief.sportName(), reading.ours());
        }
        List<Written> written = fitted(reading.blocks(), brief);
        List<String> faults = faults(written, reading.why(), brief);
        faults.addAll(crossings(userId, reading.why(), written, faults.isEmpty()));
        for (int round = 0; round < REPAIRS && !faults.isEmpty(); round++) {
            log.info("Sport card for user {}: asking again, {} fault(s)", userId, faults.size());
            Answer again = ask(userId, client, system,
                    athlete + request + "\nYOUR LAST ANSWER:\n" + summary(written)
                            + "\nIT WAS REFUSED, for these reasons:\n- " + String.join("\n- ", faults)
                            + "\nAnswer again with the whole session, in the same JSON.\n");
            if (again.failed()) {
                return SportCardDraft.problem(again.errorKey());
            }
            reading = read(again.text());
            written = fitted(reading.blocks(), brief);
            faults = faults(written, reading.why(), brief);
            faults.addAll(crossings(userId, reading.why(), written, faults.isEmpty()));
        }
        if (!faults.isEmpty()) {
            log.info("Sport card for user {}: not usable, {}; blocks {}", userId, faults, summary(written));
            return faults.contains(CROSSED) ? SportCardDraft.problem(CoachTopicPolicy.WITHHELD_KEY)
                    : SportCardDraft.problem("plan.write.error.notUsable");
        }
        List<SportCardDraft.Block> blocks = new ArrayList<>();
        for (Written block : written) {
            blocks.add(new SportCardDraft.Block(block.kind(), block.title(), block.how(), block.repeats(),
                    block.metres(), block.metres() == null ? block.seconds() : null,
                    block.repeats() > 1 ? block.recoveryS() : null));
        }
        return SportCardDraft.of(brief.sportName(), nameOf(brief), reading.why(), blocks);
    }

    /** The card's name: the sport and its length («MMA · 60′»), written by Java. */
    static String nameOf(SportCardBrief brief) {
        return brief.sportName() + " · " + brief.minutes() + "′";
    }

    /** What the athlete asked, for the model. Their words travel on their side of the conversation. */
    static String requestBlock(SportCardBrief brief) {
        StringBuilder text = new StringBuilder("\nTHE SESSION TO WRITE:\n")
                .append("- the sport, as the athlete wrote it: \"").append(brief.sportName().replace('"', '\''))
                .append("\"\n")
                .append("- about ").append(brief.minutes()).append(" minutes in all\n")
                .append("- what to train: ").append(brief.focus() == SportCardBrief.Focus.ANY
                        ? "what suits the athlete best now" : brief.focus().name().toLowerCase(Locale.ROOT))
                .append('\n')
                .append("- the athlete's level in this sport: ").append(brief.level().name().toLowerCase(Locale.ROOT))
                .append('\n');
        if (!brief.wishes().isBlank()) {
            text.append("- the athlete adds, in their words: \"").append(brief.wishes().replace('"', '\'')).append("\"\n");
        }
        return text.toString();
    }

    /** The fault a crossing of the health boundary is told with. */
    static final String CROSSED = "the words must stay on training: no diet, no supplement, no medicine, no diagnosis";

    /** The words checked by the rules and the second check, once the rest passes: a refusal costs nothing more then. */
    private List<String> crossings(UUID userId, String why, List<Written> blocks, boolean otherwiseFine) {
        if (!otherwiseFine) {
            return new ArrayList<>();
        }
        String said = wordsOf(why, blocks);
        if (topicPolicy.passes(said, SURFACE) && secondCheck.passes(userId, said, SURFACE)) {
            return new ArrayList<>();
        }
        return new ArrayList<>(List.of(CROSSED));
    }

    /** Everything the coach wrote in words. */
    static String wordsOf(String why, List<Written> blocks) {
        StringBuilder text = new StringBuilder(why == null ? "" : why);
        for (Written block : blocks) {
            text.append('\n').append(block.title() == null ? "" : block.title()).append(". ")
                    .append(block.how() == null ? "" : block.how());
        }
        return text.toString();
    }

    /** One block as the model wrote it; a value it could not read is null, and {@link #faults} says so. */
    record Written(TrainingPlanBlock.Kind kind, String title, String how, int repeats, Integer metres, Integer seconds,
            Integer recoveryS) {
    }

    /** An answer read: the sport of ours it named, or the why and the blocks. */
    record Reading(SportType ours, String why, List<Written> blocks) {
    }

    /** The answer, or nothing read when it is not the JSON asked. */
    Reading read(String reply) {
        List<Written> blocks = new ArrayList<>();
        if (reply == null || reply.isBlank()) {
            log.info("Sport card answer is empty");
            return new Reading(null, null, blocks);
        }
        try {
            JsonNode root = json.readTree(AiPhotoRules.stripFences(reply));
            String ours = root.path("ours").isString() ? root.path("ours").asString("").strip() : "";
            for (SportType sport : OURS) {
                if (sport.name().equalsIgnoreCase(ours)) {
                    return new Reading(sport, null, blocks);
                }
            }
            JsonNode list = root.isArray() ? root : root.path("blocks");
            String why = root.path("why").isString() ? root.path("why").asString("").strip() : null;
            for (JsonNode block : list) {
                if (blocks.size() > MOST_BLOCKS) {
                    break;
                }
                Integer metres = whole(block.path("metres"));
                Integer seconds = metres != null ? whole(block.path("aboutSeconds")) : whole(block.path("seconds"));
                blocks.add(new Written(named(block.path("kind")), text(block.path("title")), text(block.path("how")),
                        block.path("repeats").isIntegralNumber() ? block.path("repeats").asInt(0) : 0, metres, seconds,
                        whole(block.path("recoverySeconds"))));
            }
            return new Reading(null, why == null || why.isBlank() ? null : why, blocks);
        } catch (RuntimeException notJson) {
            log.info("Sport card answer is not the JSON asked: {}", notJson.getClass().getSimpleName());
            return new Reading(null, null, new ArrayList<>());
        }
    }

    /**
     * The blocks stretched or shortened to the minutes asked: the model picks the shape, Java does the sum, as for a run
     * ({@link RunDesigner#fitted}). Only the timed work blocks done once change, in whole minutes; when none can, the card
     * stays as written and {@link #faults} asks the model again.
     */
    static List<Written> fitted(List<Written> blocks, SportCardBrief brief) {
        double fixed = 0;
        double stretch = 0;
        for (Written block : blocks) {
            if (block.seconds() == null || block.repeats() < 1) {
                return blocks;
            }
            if (stretches(block)) {
                stretch += block.seconds();
            } else {
                fixed += secondsOf(block);
            }
        }
        double target = brief.minutes() * 60.0;
        if (stretch <= 0 || target - fixed <= 0 || Math.abs(fixed + stretch - target) < target * 0.05) {
            return blocks;
        }
        double factor = (target - fixed) / stretch;
        List<Written> out = new ArrayList<>();
        for (Written block : blocks) {
            out.add(stretches(block)
                    ? new Written(block.kind(), block.title(), block.how(), 1, null,
                            (int) Math.max(60, Math.round(block.seconds() * factor / 60.0) * 60), block.recoveryS())
                    : block);
        }
        return out;
    }

    private static boolean stretches(Written block) {
        return block.repeats() == 1 && block.metres() == null && block.kind() == TrainingPlanBlock.Kind.WORK;
    }

    /** How long a block takes, rests included. */
    private static double secondsOf(Written block) {
        double seconds = (double) block.seconds() * block.repeats();
        if (block.repeats() > 1 && block.recoveryS() != null) {
            seconds += (double) block.recoveryS() * (block.repeats() - 1);
        }
        return seconds;
    }

    /** The blocks in a few words, for the repair and the log: the titles only, nothing of the athlete. */
    static String summary(List<Written> blocks) {
        if (blocks.isEmpty()) {
            return "none";
        }
        StringBuilder text = new StringBuilder();
        for (Written block : blocks) {
            text.append(text.isEmpty() ? "" : "; ").append(block.kind()).append(' ').append(block.repeats()).append('x')
                    .append(block.metres() != null ? block.metres() + "m" : block.seconds() + "s");
            if (block.recoveryS() != null) {
                text.append(" rest ").append(block.recoveryS()).append('s');
            }
        }
        return text.toString();
    }

    private static Integer whole(JsonNode node) {
        return node.isIntegralNumber() ? Integer.valueOf(node.asInt(0)) : null;
    }

    private static String text(JsonNode node) {
        String value = node.isString() ? node.asString("").strip() : "";
        return value.isEmpty() ? null : value;
    }

    private static TrainingPlanBlock.Kind named(JsonNode node) {
        String name = node.isString() ? node.asString("").strip().toUpperCase(Locale.ROOT) : "";
        for (TrainingPlanBlock.Kind kind : KINDS) {
            if (kind.name().equals(name)) {
                return kind;
            }
        }
        return null;
    }

    /** What is wrong with a card, in words the model reads; empty when it can be shown. */
    static List<String> faults(List<Written> blocks, String why, SportCardBrief brief) {
        List<String> faults = new ArrayList<>();
        if (blocks.isEmpty()) {
            faults.add("no blocks: answer with the JSON asked");
            return faults;
        }
        if (blocks.size() < 3 || blocks.size() > MOST_BLOCKS) {
            faults.add("write 3 to " + MOST_BLOCKS + " blocks");
        }
        if (why == null) {
            faults.add("\"why\" is missing");
        } else if (why.length() > WHY_MOST) {
            faults.add("\"why\" is longer than " + WHY_MOST + " characters");
        }
        double seconds = 0;
        int n = 0;
        for (Written block : blocks) {
            n++;
            if (block.kind() == null) {
                faults.add("block " + n + ": kind must be WARMUP, WORK or COOLDOWN");
            }
            if (block.title() == null || block.title().length() > TextLimits.BLOCK_TITLE) {
                faults.add("block " + n + ": a title of at most " + TextLimits.BLOCK_TITLE + " characters");
            }
            if (block.how() == null || block.how().length() > HOW_MOST) {
                faults.add("block " + n + ": a \"how\" of at most " + HOW_MOST + " characters");
            }
            if (block.repeats() < 1 || block.repeats() > 30) {
                faults.add("block " + n + ": repeats must be 1-30");
            }
            if (block.metres() != null && (block.metres() < 25 || block.metres() > 100_000)) {
                faults.add("block " + n + ": metres must be 25-100000");
            }
            if (block.seconds() == null || block.seconds() < 10 || block.seconds() > 7200) {
                faults.add("block " + n + (block.metres() != null ? ": aboutSeconds" : ": seconds") + " must be 10-7200");
            }
            if (block.recoveryS() != null && (block.recoveryS() < 10 || block.recoveryS() > 900)) {
                faults.add("block " + n + ": recoverySeconds must be 10-900");
            }
            if (block.seconds() != null && block.repeats() >= 1) {
                seconds += secondsOf(block);
            }
        }
        if (blocks.stream().noneMatch(block -> block.kind() == TrainingPlanBlock.Kind.WORK)) {
            faults.add("there is no WORK block");
        }
        if (faults.isEmpty()) {
            double minutes = seconds / 60.0;
            if (minutes < brief.minutes() * SHORTEST || minutes > brief.minutes() * LONGEST) {
                faults.add("the session lasts about " + Math.round(minutes) + " minutes; it must last about "
                        + brief.minutes());
            }
        }
        return faults;
    }

    private record Answer(String text, String errorKey) {
        boolean failed() {
            return errorKey != null;
        }
    }

    private Answer ask(UUID userId, ChatClient client, String instructions, String user) {
        AiBudgetGuard.Refusal refusal = budget.checkAllowance(userId);
        if (refusal != null) {
            return new Answer(null, switch (refusal) {
                case TOO_FAST -> "plan.write.error.tooFast";
                case DAILY_CAP_REACHED -> "plan.write.error.dailyCap";
                case SYSTEM_BUSY -> "plan.write.error.busy";
                case PLAN_DAY_REACHED, PLAN_WEEK_REACHED, PLAN_MONTH_REACHED, PHOTOS_DAY_REACHED,
                        PHOTOS_WEEK_REACHED -> refusal.planMessageKey();
            });
        }
        if (!budget.tryAcquireCallSlot(userId)) {
            return new Answer(null, "plan.write.error.busy");
        }
        try {
            AiBudgetGuard.Reservation reservation = budget.reserve(userId, LANE);
            if (reservation.refused()) {
                return new Answer(null, "plan.write.error.busy");
            }
            long began = System.nanoTime();
            ChatResponse response = client.prompt()
                    .options(org.springframework.ai.openai.OpenAiChatOptions.builder().maxTokens(MAX_REPLY_TOKENS)
                            .reasoningEffort(reasoningEffort))
                    .system(instructions + SecureCoachPrompt.HOW_MYONO_DECIDES + SecureCoachPrompt.HEALTH_BOUNDARY)
                    .user(user)
                    .call()
                    .chatResponse();
            budget.recordSpend(reservation.callId(), response);
            log.info("{} call for user {}: {} ms", SURFACE, userId, (System.nanoTime() - began) / 1_000_000);
            return new Answer(ModelReply.text(response), null);
        } catch (RuntimeException e) {
            log.warn("Writing the sport card failed for user {}: {}", userId, e.toString());
            return new Answer(null, "plan.write.error.providerDown");
        } finally {
            budget.releaseCallSlot(userId);
        }
    }
}
