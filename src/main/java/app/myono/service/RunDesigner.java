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
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.RunBrief;
import app.myono.dto.RunBrief.Kind;
import app.myono.dto.RunDraft;
import app.myono.model.SportType;
import app.myono.model.TrainingPlanBlock;
import app.myono.repository.UserDisciplineRepository;

/**
 * The coach that writes a run or trail card (12/12, Luca: <i>«Le schede devono potersi fare anche di corsa e trail running, da
 * Myono scritte o upload»</i>, and <i>«B le crea il modello»</i>).
 *
 * <p><b>Java the numbers, the model the shape.</b> Java works out the athlete's zones - the paces from their flat kilometre, the
 * same offsets as the plan ({@link PlanWriter}), and zone 2 as a heart-rate range from their maximum, declared or from their
 * age ({@link HeartRateZoneCalculator}) - and the model picks the structure and names a zone for every block, never a number of
 * its own. Its answer is closed values and bounded integers, no free text: the name is written by Java.
 *
 * <p><b>Java checks</b> ({@link #faults}): the blocks, the bounds, the zone the session asked for, and how long it lasts against
 * what the athlete asked. What fails goes back to the model once, with the reasons; what still fails is no card, and the page
 * says so. Every call goes through {@link AiBudgetGuard}, in the {@value #LANE} lane, outside any transaction.
 */
@Service
public class RunDesigner {

    private static final Logger log = LoggerFactory.getLogger(RunDesigner.class);

    /** The ledger lane of these calls. */
    static final String LANE = "run-plan";

    /** A dozen blocks with their numbers: a few hundred tokens of answer. The ceiling is for the reasoning. */
    static final int MAX_REPLY_TOKENS = 3000;

    /** How many times the model is asked to fix what Java refused. */
    static final int REPAIRS = 1;

    /** The reasoning when the property is missing: low, one card is a small design. */
    static final String REASONING = "low";

    /** At most this many blocks in a card. */
    static final int MOST_BLOCKS = 12;

    /** The time a card may take against the minutes asked: from 70% to 125%. */
    static final double SHORTEST = 0.70;
    static final double LONGEST = 1.25;

    /** The distance a card may cover against the kilometres asked: from 85% to 115%. */
    static final double NEAREST = 0.85;
    static final double FARTHEST = 1.15;

    /** Zone 2, as a share of the maximum heart rate: the floor of zone 2 and of zone 3 ({@link HeartRateZoneCalculator}). */
    static final double Z2_FLOOR = 0.60;
    static final double Z2_CEILING = 0.70;

    /** The slowest walking pace a block is timed at: 10 minutes a kilometre. */
    static final int WALK_PACE = 600;

    /** An uphill rep is timed at the easy pace plus this much a kilometre. */
    static final int UPHILL_OVER_EASY = 90;

    /** The zones the model may name. */
    public enum Zone { Z2, EASY, LONG, PROGRESSIVE, THRESHOLD, INTERVALS, STRIDES, UPHILL, DOWNHILL, WALK }

    /** The kinds of block the model may write. */
    private static final Set<TrainingPlanBlock.Kind> KINDS =
            EnumSet.of(TrainingPlanBlock.Kind.WARMUP, TrainingPlanBlock.Kind.WORK, TrainingPlanBlock.Kind.COOLDOWN);

    private static final String SURFACE = "run designer";

    /** The answer the model must give. Part of the prompt: rewording it changes what is asked. */
    static final String CONTRACT = """

            You write ONE running card for the athlete below: the blocks of a single session.
            Answer ONLY with JSON, no prose:
            {"blocks":[{"kind":"WARMUP|WORK|COOLDOWN","repeats":1,"metres":null,"seconds":600,"zone":"Z2",\
            "recoverySeconds":null,"recovery":null}]}
            - Every block has EITHER "metres" (100-50000) OR "seconds" (10-14400), never both, for ONE repeat.
            - "repeats" 1-30: how many times the block is run. "recoverySeconds" (10-900) and "recovery" (JOGGING, WALKING or
              STANDING) only on a block with more than one repeat: the rest after each repeat.
            - "zone" is one of the athlete's zones listed below, by name: Z2, EASY, LONG, PROGRESSIVE, THRESHOLD, INTERVALS,
              STRIDES, UPHILL, DOWNHILL, WALK. Never write a pace or a heart rate: Java writes them from the zone.
            - Warm up before hard work and cool down after it; a Z2, easy or long run can be one WORK block.
            - At most 12 blocks. The whole session lasts about the minutes asked, recoveries included; or, when kilometres
              are asked, covers about that distance, warm-up and cool-down included.
            - Respect the athlete's injuries, pains and notes: an injury that running loads means an easier session, never a
              harder one.
            """;

    /** How a run is built here. Part of the prompt. */
    static final String RULES = """

            HOW MYONO BUILDS A RUN:
            - Z2: the whole work in zone 2, by heart rate; for most athletes the main aerobic session.
            - EASY and LONG: conversational; a long run may end with a few minutes at PROGRESSIVE.
            - THRESHOLD: 2-4 reps of 6-12 minutes, or a continuous 15-25 minutes, with short jogging recoveries.
            - INTERVALS: 4-8 reps of 400-1200 m with recoveries close to the rep's time.
            - FARTLEK: alternating THRESHOLD or INTERVALS stretches and easy stretches, by time.
            - HILLS: 6-12 UPHILL reps of 30-90 seconds, back down easy (recovery JOGGING or WALKING).
            - TRAIL: time over distance; Z2, UPHILL, DOWNHILL and WALK fit better than paces; on a long trail, walk the steep
              climbs.
            - Strides (STRIDES, 15-20 seconds) fit at the end of a warm-up before quality work.
            """;

    private final CoachClient coach;
    private final AiBudgetGuard budget;
    private final AthleteLanguage language;
    private final UserService users;
    private final AthleteClock clock;
    private final AthletePortrait portrait;
    private final UserDisciplineRepository disciplines;
    private final HeartRateZoneCalculator heartRates;
    private final ObjectMapper json;
    private final MessageSource messages;

    private String reasoningEffort = REASONING;

    @org.springframework.beans.factory.annotation.Autowired
    void setReasoningEffort(
            @org.springframework.beans.factory.annotation.Value("${app.ai.reasoning.run-cards:low}") String effort) {
        this.reasoningEffort = effort == null || effort.isBlank() ? REASONING : effort.strip();
    }

    public RunDesigner(CoachClient coach, AiBudgetGuard budget, AthleteLanguage language, UserService users,
            AthleteClock clock, AthletePortrait portrait, UserDisciplineRepository disciplines,
            HeartRateZoneCalculator heartRates, ObjectMapper json, MessageSource messages) {
        this.coach = coach;
        this.budget = budget;
        this.language = language;
        this.users = users;
        this.clock = clock;
        this.portrait = portrait;
        this.disciplines = disciplines;
        this.heartRates = heartRates;
        this.json = json;
        this.messages = messages;
    }

    /** Whether there is a model to ask: without, the choice stays «Soon». */
    public boolean isAvailable() {
        return coach.withoutTools().isPresent();
    }

    /**
     * The athlete's zones: the paces from the flat kilometre and the plan's offsets, and zone 2 from the maximum heart rate.
     *
     * @param flatKm the flat kilometre in seconds, or null when unknown (then {@link ScheduleTemplates#PACE_IF_UNSAID})
     * @param maxHr  the maximum heart rate
     */
    public record Zones(int flatKm, int maxHr) {

        public static Zones of(Integer flatKm, int maxHr) {
            return new Zones(flatKm != null && flatKm > 0 ? flatKm : ScheduleTemplates.PACE_IF_UNSAID, maxHr);
        }

        /** The low end of zone 2, in beats a minute. */
        public int z2Low() {
            return (int) Math.round(maxHr * Z2_FLOOR);
        }

        /** The high end of zone 2, in beats a minute. */
        public int z2High() {
            return (int) Math.round(maxHr * Z2_CEILING);
        }

        /** The seconds a kilometre of a zone takes, to time a block given in metres. */
        public int secondsPerKm(Zone zone) {
            return switch (zone) {
                case Z2, EASY, DOWNHILL, STRIDES -> flatKm + PlanWriter.EASY_OFFSET;
                case LONG -> flatKm + PlanWriter.LONG_OFFSET;
                case PROGRESSIVE -> flatKm + PlanWriter.PROGRESSIVE_END_OFFSET;
                case THRESHOLD -> flatKm + PlanWriter.THRESHOLD_OFFSET;
                case INTERVALS -> flatKm + PlanWriter.INTERVALS_OFFSET;
                case UPHILL -> flatKm + PlanWriter.EASY_OFFSET + UPHILL_OVER_EASY;
                case WALK -> Math.max(WALK_PACE, flatKm * 2);
            };
        }

        /** The zone as the card shows it: a pace, or zone 2 with its beats, or a word. */
        String target(Zone zone, MessageSource messages, Locale locale) {
            return switch (zone) {
                case Z2 -> "Z2 · " + z2Low() + "–" + z2High() + " bpm";
                case EASY, LONG, PROGRESSIVE, THRESHOLD, INTERVALS -> ScheduleTemplates.km(secondsPerKm(zone));
                case STRIDES, UPHILL, DOWNHILL, WALK ->
                        messages.getMessage("run.write.zone." + zone.name(), null, zone.name(), locale);
            };
        }

        /** The block of the prompt that lists the zones, with the numbers Java worked out. */
        String promptBlock() {
            return "\nTHE ATHLETE'S ZONES (worked out by Java from their data; name them, never write the numbers):\n"
                    + "- Z2: heart rate " + z2Low() + "-" + z2High() + " bpm (60-70% of max " + maxHr + "), about "
                    + ScheduleTemplates.km(secondsPerKm(Zone.Z2)) + "\n"
                    + "- EASY: " + ScheduleTemplates.km(secondsPerKm(Zone.EASY)) + "\n"
                    + "- LONG: " + ScheduleTemplates.km(secondsPerKm(Zone.LONG)) + "\n"
                    + "- PROGRESSIVE (end of a progressive run): " + ScheduleTemplates.km(secondsPerKm(Zone.PROGRESSIVE)) + "\n"
                    + "- THRESHOLD: " + ScheduleTemplates.km(secondsPerKm(Zone.THRESHOLD)) + "\n"
                    + "- INTERVALS: " + ScheduleTemplates.km(secondsPerKm(Zone.INTERVALS)) + "\n"
                    + "- STRIDES: fast but relaxed, 15-20 seconds\n"
                    + "- UPHILL: hard effort uphill; DOWNHILL: relaxed downhill; WALK: walking\n";
        }
    }

    /** The athlete's zones, from what they declared. */
    public Zones zonesOf(UUID userId) {
        List<AthleteDiscipline> mine = disciplines.findFor(userId);
        app.myono.dto.AthleteProfile profile = users.getProfile(userId);
        Integer max = profile.effectiveMaxHr();
        return Zones.of(ScheduleTemplates.flatPaceOf(mine),
                max != null ? max : heartRates.estimateMaxHeartRate(profile.birthDate()));
    }

    /**
     * The instructions of a run card: the answer, Myono's way of building a run and, after them, the running guide (21/12,
     * Luca: «Guida nella scheda di corsa»), which the card follows on the kinds of session and their limits.
     */
    static String systemPrompt(String languageInstruction) {
        return languageInstruction + CONTRACT + RULES + TrainingGuide.runCard();
    }

    /**
     * The card the athlete asked for, not saved: the proposal.
     */
    public RunDraft design(UUID userId, RunBrief brief) {
        GymProgress progress = GymProgress.current();
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            return RunDraft.problem("plan.write.error.unavailable");
        }
        Zones zones = zonesOf(userId);
        String system = systemPrompt(language.instructionFor(language.of(userId)));
        StringBuilder athlete = new StringBuilder();
        IntakePrompt.appendTo(athlete, users.getIntake(userId));
        portrait.appendTo(athlete, userId, clock.today(userId), clock.zoneOf(userId));
        athlete.append(zones.promptBlock());
        String request = requestBlock(brief);
        progress.writing(1);
        Answer answer = ask(userId, client, system, athlete + request);
        if (answer.failed()) {
            return RunDraft.problem(answer.errorKey());
        }
        progress.checking();
        List<Written> written = fitted(read(answer.text()), brief, zones);
        List<String> faults = faults(written, brief, zones);
        for (int round = 0; round < REPAIRS && !faults.isEmpty(); round++) {
            log.info("Run card for user {}: asking again, {} fault(s)", userId, faults.size());
            Answer again = ask(userId, client, system,
                    athlete + request + "\nYOUR LAST ANSWER:\n" + summary(written)
                            + "\nIT WAS REFUSED, for these reasons:\n- " + String.join("\n- ", faults)
                            + "\nAnswer again with the whole card, in the same JSON, with the key \"blocks\".\n");
            if (again.failed()) {
                return RunDraft.problem(again.errorKey());
            }
            written = fitted(read(again.text()), brief, zones);
            faults = faults(written, brief, zones);
        }
        if (!faults.isEmpty()) {
            log.info("Run card for user {}: not usable, {}; blocks {}", userId, faults, summary(written));
            return RunDraft.problem("plan.write.error.notUsable");
        }
        Locale locale = LocaleContextHolder.getLocale();
        List<RunDraft.Block> blocks = new ArrayList<>();
        for (Written block : written) {
            blocks.add(new RunDraft.Block(block.kind(), block.repeats(), block.metres(), block.seconds(),
                    zones.target(block.zone(), messages, locale), block.repeats() > 1 ? block.recoveryS() : null,
                    block.repeats() > 1 ? block.recovering() : null));
        }
        return RunDraft.of(nameOf(brief, locale), blocks);
    }

    /** The card's name: the session and its length («Zona 2 · 45′», «Lungo · 18 km»), written by Java. */
    String nameOf(RunBrief brief, Locale locale) {
        String what = brief.kind() == Kind.ANY
                ? messages.getMessage("run.write.name." + brief.sport().id(), null, brief.sport().id(), locale)
                : messages.getMessage("run.write.kind." + brief.kind().name(), null, brief.kind().name(), locale);
        return what + " · " + (brief.byDistance() ? brief.km() + " km" : brief.minutes() + "′");
    }

    /** What the athlete asked, for the model. Their words travel on their side of the conversation. */
    static String requestBlock(RunBrief brief) {
        StringBuilder text = new StringBuilder("\nTHE CARD TO WRITE:\n")
                .append("- sport: ").append(brief.sport() == SportType.TRAIL ? "trail running" : "road running").append('\n')
                .append("- session: ").append(brief.kind() == Kind.ANY ? "the one that suits the athlete best now"
                        : brief.kind().name()).append('\n')
                .append(brief.byDistance() ? "- about " + brief.km() + " km in all\n"
                        : "- about " + brief.minutes() + " minutes in all\n");
        if (!brief.wishes().isBlank()) {
            text.append("- the athlete adds, in their words: \"").append(brief.wishes().replace('"', '\'')).append("\"\n");
        }
        return text.toString();
    }

    /** One block as the model wrote it; a value it could not read is null, and {@link #faults} says so. */
    record Written(TrainingPlanBlock.Kind kind, int repeats, Integer metres, Integer seconds, Zone zone,
            Integer recoveryS, TrainingPlanBlock.Recovery recovering) {
    }

    /**
     * The blocks of an answer, or an empty list when it is not the JSON asked. A bare list of blocks, or the blocks one level
     * down, are read too: on 12/12 a repair came back with no "blocks" at the top and the card was refused.
     */
    List<Written> read(String reply) {
        List<Written> blocks = new ArrayList<>();
        if (reply == null || reply.isBlank()) {
            log.info("Run card answer is empty");
            return blocks;
        }
        try {
            JsonNode list = blocksIn(json.readTree(AiPhotoRules.stripFences(reply)));
            if (list == null) {
                log.info("Run card answer has no blocks: {} characters", reply.length());
                return blocks;
            }
            for (JsonNode block : list) {
                if (blocks.size() > MOST_BLOCKS) {
                    break;
                }
                blocks.add(new Written(named(TrainingPlanBlock.Kind.class, block.path("kind")),
                        block.path("repeats").isIntegralNumber() ? block.path("repeats").asInt(0) : 0,
                        whole(block.path("metres")), whole(block.path("seconds")),
                        named(Zone.class, block.path("zone")), whole(block.path("recoverySeconds")),
                        named(TrainingPlanBlock.Recovery.class, block.path("recovery"))));
            }
        } catch (RuntimeException notJson) {
            log.info("Run card answer is not the JSON asked: {}", notJson.getClass().getSimpleName());
            return new ArrayList<>();
        }
        return blocks;
    }

    private static JsonNode blocksIn(JsonNode root) {
        if (root == null) {
            return null;
        }
        if (root.isArray()) {
            return root;
        }
        if (root.path("blocks").isArray()) {
            return root.path("blocks");
        }
        for (JsonNode inner : root) {
            if (inner.isObject() && inner.path("blocks").isArray()) {
                return inner.path("blocks");
            }
        }
        return null;
    }

    /**
     * The blocks stretched or shortened to the length asked: the model picks the shape, Java does the sum (12/12: asked
     * for 10 km, the model wrote about 3 twice and the card was refused). Only the blocks run once change - the single
     * WORK blocks, or the warm-up and cool-down when the work is repeats - in whole minutes or hundreds of metres; when
     * nothing can stretch, or the repeats alone are already too long, the card stays as written and {@link #faults} asks
     * the model again.
     */
    static List<Written> fitted(List<Written> blocks, RunBrief brief, Zones zones) {
        boolean far = brief.byDistance();
        boolean singleWork = blocks.stream()
                .anyMatch(block -> block.repeats() == 1 && block.kind() == TrainingPlanBlock.Kind.WORK);
        double fixed = 0;
        double stretch = 0;
        for (Written block : blocks) {
            if (block.zone() == null || (block.metres() == null) == (block.seconds() == null) || block.repeats() < 1) {
                return blocks;
            }
            double one = far ? metresOf(block, zones) : secondsOf(block, zones);
            if (stretches(block, singleWork)) {
                stretch += one;
            } else {
                fixed += one * block.repeats();
                if (!far && block.repeats() > 1 && block.recoveryS() != null) {
                    fixed += (double) block.recoveryS() * (block.repeats() - 1);
                }
            }
        }
        double target = far ? brief.km() * 1000.0 : brief.minutes() * 60.0;
        if (stretch <= 0 || target - fixed <= 0 || Math.abs(fixed + stretch - target) < target * 0.02) {
            return blocks;
        }
        double factor = (target - fixed) / stretch;
        List<Written> out = new ArrayList<>();
        for (Written block : blocks) {
            if (!stretches(block, singleWork)) {
                out.add(block);
                continue;
            }
            Integer metres = block.metres() == null ? null : rounded(block.metres() * factor, 100);
            Integer seconds = block.seconds() == null ? null : rounded(block.seconds() * factor, 60);
            out.add(new Written(block.kind(), 1, metres, seconds, block.zone(), block.recoveryS(), block.recovering()));
        }
        return out;
    }

    private static boolean stretches(Written block, boolean singleWork) {
        return block.repeats() == 1 && (!singleWork || block.kind() == TrainingPlanBlock.Kind.WORK);
    }

    private static double metresOf(Written block, Zones zones) {
        return block.metres() != null ? block.metres().doubleValue()
                : block.seconds() * 1000.0 / zones.secondsPerKm(block.zone());
    }

    private static double secondsOf(Written block, Zones zones) {
        return block.seconds() != null ? block.seconds().doubleValue()
                : block.metres() * zones.secondsPerKm(block.zone()) / 1000.0;
    }

    private static int rounded(double value, int step) {
        return (int) Math.max(step, Math.round(value / step) * step);
    }

    /** The blocks in a few words, for the repair and the log: nothing of the athlete is in them. */
    static String summary(List<Written> blocks) {
        if (blocks.isEmpty()) {
            return "none";
        }
        StringBuilder text = new StringBuilder();
        for (Written block : blocks) {
            text.append(text.isEmpty() ? "" : "; ").append(block.kind()).append(' ').append(block.repeats()).append('x')
                    .append(block.metres() != null ? block.metres() + "m" : block.seconds() + "s").append(' ')
                    .append(block.zone());
            if (block.recoveryS() != null) {
                text.append(" rest ").append(block.recoveryS()).append('s');
            }
        }
        return text.toString();
    }

    private static Integer whole(JsonNode node) {
        return node.isIntegralNumber() ? Integer.valueOf(node.asInt(0)) : null;
    }

    private static <E extends Enum<E>> E named(Class<E> type, JsonNode node) {
        String name = node.isString() ? node.asString("").strip().toUpperCase(Locale.ROOT) : "";
        for (E value : type.getEnumConstants()) {
            if (value.name().equals(name)) {
                return value;
            }
        }
        return null;
    }

    /** What is wrong with a card, in words the model reads; empty when it can be shown. */
    static List<String> faults(List<Written> blocks, RunBrief brief, Zones zones) {
        List<String> faults = new ArrayList<>();
        if (blocks.isEmpty()) {
            faults.add("no blocks: answer with the JSON asked");
            return faults;
        }
        if (blocks.size() > MOST_BLOCKS) {
            faults.add("more than " + MOST_BLOCKS + " blocks");
        }
        double seconds = 0;
        double metresRun = 0;
        int n = 0;
        for (Written block : blocks) {
            n++;
            if (block.kind() == null || !KINDS.contains(block.kind())) {
                faults.add("block " + n + ": kind must be WARMUP, WORK or COOLDOWN");
            }
            if (block.repeats() < 1 || block.repeats() > 30) {
                faults.add("block " + n + ": repeats must be 1-30");
            }
            boolean metres = block.metres() != null;
            boolean timed = block.seconds() != null;
            if (metres == timed) {
                faults.add("block " + n + ": give either metres or seconds, one of the two");
            } else if (metres && (block.metres() < 100 || block.metres() > 50_000)) {
                faults.add("block " + n + ": metres must be 100-50000");
            } else if (timed && (block.seconds() < 10 || block.seconds() > 14_400)) {
                faults.add("block " + n + ": seconds must be 10-14400");
            }
            if (block.zone() == null) {
                faults.add("block " + n + ": zone must be one of the athlete's zones, by name");
            }
            if (block.recoveryS() != null && (block.recoveryS() < 10 || block.recoveryS() > 900)) {
                faults.add("block " + n + ": recoverySeconds must be 10-900");
            }
            if (block.zone() != null && metres != timed && block.repeats() >= 1) {
                double one = timed ? block.seconds().doubleValue() : block.metres() * zones.secondsPerKm(block.zone()) / 1000.0;
                seconds += one * block.repeats();
                metresRun += (metres ? block.metres().doubleValue() : block.seconds() * 1000.0 / zones.secondsPerKm(block.zone()))
                        * block.repeats();
                if (block.repeats() > 1 && block.recoveryS() != null) {
                    seconds += (double) block.recoveryS() * (block.repeats() - 1);
                }
            }
        }
        if (blocks.stream().noneMatch(block -> block.kind() == TrainingPlanBlock.Kind.WORK)) {
            faults.add("there is no WORK block");
        }
        Set<Zone> wanted = wantedFor(brief.kind());
        if (!wanted.isEmpty() && blocks.stream().noneMatch(block -> block.kind() == TrainingPlanBlock.Kind.WORK
                && block.zone() != null && wanted.contains(block.zone()))) {
            faults.add("the session asked is " + brief.kind().name() + ": a WORK block must be in " + wanted);
        }
        if (brief.kind() == Kind.ZONE2 && blocks.stream().anyMatch(block -> block.kind() == TrainingPlanBlock.Kind.WORK
                && block.zone() != null && block.zone() != Zone.Z2)) {
            faults.add("a zone 2 session keeps every WORK block in Z2");
        }
        if (faults.isEmpty() && brief.byDistance()) {
            double km = metresRun / 1000.0;
            if (km < brief.km() * NEAREST || km > brief.km() * FARTHEST) {
                faults.add("the session covers about " + Math.round(km) + " km; it must cover about " + brief.km()
                        + " km");
            }
        } else if (faults.isEmpty()) {
            double minutes = seconds / 60.0;
            if (minutes < brief.minutes() * SHORTEST || minutes > brief.minutes() * LONGEST) {
                faults.add("the session lasts about " + Math.round(minutes) + " minutes; it must last about "
                        + brief.minutes());
            }
        }
        return faults;
    }

    /** The zones a WORK block must have for the session asked; empty for {@link Kind#ANY}. */
    static Set<Zone> wantedFor(Kind kind) {
        return switch (kind) {
            case ZONE2 -> EnumSet.of(Zone.Z2);
            case EASY -> EnumSet.of(Zone.EASY, Zone.Z2);
            case LONG -> EnumSet.of(Zone.LONG, Zone.Z2);
            case PROGRESSIVE -> EnumSet.of(Zone.PROGRESSIVE);
            case THRESHOLD -> EnumSet.of(Zone.THRESHOLD);
            case INTERVALS -> EnumSet.of(Zone.INTERVALS);
            case FARTLEK -> EnumSet.of(Zone.THRESHOLD, Zone.INTERVALS);
            case HILLS -> EnumSet.of(Zone.UPHILL);
            case ANY -> EnumSet.noneOf(Zone.class);
        };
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
            log.warn("Writing the run card failed for user {}: {}", userId, e.toString());
            return new Answer(null, "plan.write.error.providerDown");
        } finally {
            budget.releaseCallSlot(userId);
        }
    }
}
