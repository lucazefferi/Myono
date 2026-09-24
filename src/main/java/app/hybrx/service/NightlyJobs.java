package app.hybrx.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.hybrx.dto.DashboardSummary;
import app.hybrx.model.MemorySource;
import app.hybrx.repository.AiCallRepository;
import app.hybrx.repository.UserActivitySummaryRepository;

/**
 * The nightly batch (spec §2.3.3, §9.8).
 *
 * <p>Every night the coach reads each active athlete's record and, <b>if that record supports
 * one</b>, writes down a habit — "tends to miss about a third of the runs booked". Those
 * observations become memories, which is what makes the coach able to say something useful before
 * being asked.
 *
 * <p><b>Four halves of a record, not one.</b> It read training and only training, which is why the
 * complaint arrived as <i>"i coach non stanno più imparando dall'utente, il sistema non crea più note
 * ai automatiche"</i>: an athlete weighing in, filling in the check-up and logging meals every day
 * gave the batch nothing it was able to look at, and the coach's silence was mistaken — reasonably —
 * for the coach being broken. Now the weigh-ins ({@link WeightEvidence}), the daily check-up
 * ({@link CheckInEvidence}) and the food diary ({@link NutritionEvidence}) each count their own
 * facts, with their own thresholds, and are added to the training ones. The rule is unchanged and is
 * the whole point: every line is counted in Java from rows the athlete typed, and the model may only
 * put one of them into a sentence.
 *
 * <p>The conditional is the whole design and it was learned the hard way: this job used to ask for an
 * observation every night about every active athlete, from a list of weekly kilometres, and got one
 * every night whether or not there was anything to see. See {@link HabitEvidence} for what it cost.
 * Now the facts are counted first and most athletes, most weeks, produce nothing at all.
 *
 * <p>Doing it on a schedule rather than when a dashboard is opened costs at most one model call per
 * athlete per night, and only for those whose counted facts support an observation, at a
 * predictable hour with no users waiting. On demand would multiply that by however many times
 * someone refreshes a page.
 *
 * <p>Runs on a single instance. With more than one, two instances would generate duplicate
 * insights; that is the point at which a scheduler lock (ShedLock) becomes necessary — noted here
 * so it is not discovered in production.
 */
@Service
public class NightlyJobs {

    private static final Logger log = LoggerFactory.getLogger(NightlyJobs.class);

    /** Athletes who trained within this window are looked at. */
    private static final Duration ACTIVE_WINDOW = Duration.ofDays(7);

    /**
     * Whole past weeks the athlete's record is read over.
     *
     * <p>Four, because that is long enough for a habit to be one and short enough to still be about
     * the athlete of today. Not the volume chart's span: the running volume in the training half
     * comes from the dashboard summary, which carries the chart's eight weeks
     * ({@code DashboardService.VOLUME_WEEKS}); these four are the adherence, the check-ups and the
     * food diary. The weigh-ins keep a window of their own.
     */
    private static final int EVIDENCE_WEEKS = 4;

    /**
     * The same span in days, for the halves of the record that are kept by the day.
     *
     * <p>Twenty-eight rather than "four weeks" because a check-up and a meal belong to an
     * athlete-local day, not to a week that starts on a Monday. Same month either way.
     */
    private static final int EVIDENCE_DAYS = 7 * EVIDENCE_WEEKS;

    /**
     * Pause between model calls, to stay well inside the provider's rate limits. Nobody is
     * waiting, so there is no reason to rush.
     */
    private static final Duration PAUSE_BETWEEN_CALLS = Duration.ofSeconds(2);

    /** How much of the AI ledger is kept. Every cap is daily; this window is for billing questions. */
    private static final Duration KEEP_AI_CALLS_FOR = Duration.ofDays(90);
    /** Rows removed per statement, so no single delete holds a long transaction. */
    private static final int PURGE_SLICE = 5_000;
    /**
     * How long the purge may keep deleting in one night.
     *
     * <p>Time, not a number of passes. Four passes of 5,000 were 20,000 rows a night, and at 15-30
     * ledger rows per athlete a day that is the break-even around 700-1,300 active athletes: past
     * it the "ninety days" stopped being true and the only sign was a fixed "Purged 20000" (scan
     * S-044). A slice takes milliseconds, so two minutes is a backlog of hundreds of thousands and
     * still nothing anybody at 03:50 would notice.
     */
    static final Duration PURGE_BUDGET = Duration.ofMinutes(2);
    /** And a hard ceiling under the budget, so a clock that misbehaves cannot make it unbounded. */
    static final int MAX_PURGE_PASSES = 400;

    private final UserActivitySummaryRepository activeUsers;
    private final DashboardService dashboard;
    private final PlannedSessionService planned;
    private final WeightLogService weight;
    private final DailyCheckInService checkIns;
    private final NutritionService nutrition;
    private final MemoryService memory;
    private final CoachClient coach;
    private final ChatCompactionService compaction;
    private final AiBudgetGuard budget;
    private final AthleteLanguage language;
    private final AiCallRepository aiCalls;
    private final app.hybrx.repository.RememberedDeviceRepository rememberedDevices;
    private final int rememberMeDays;

    /** What checks every answer before the athlete reads it (see CoachTopicPolicy#screen). */
    private final CoachTopicPolicy topicPolicy;

    public NightlyJobs(
            UserActivitySummaryRepository activeUsers,
            DashboardService dashboard,
            PlannedSessionService planned,
            WeightLogService weight,
            DailyCheckInService checkIns,
            NutritionService nutrition,
            MemoryService memory,
            CoachClient coach,
            ChatCompactionService compaction,
            AiBudgetGuard budget,
            AthleteLanguage language,
            AiCallRepository aiCalls,
            app.hybrx.repository.RememberedDeviceRepository rememberedDevices,
            @org.springframework.beans.factory.annotation.Value("${app.security.remember-me-days:30}")
            int rememberMeDays,
            CoachTopicPolicy topicPolicy) {
        this.topicPolicy = topicPolicy;
        this.activeUsers = activeUsers;
        this.dashboard = dashboard;
        this.planned = planned;
        this.weight = weight;
        this.checkIns = checkIns;
        this.nutrition = nutrition;
        this.memory = memory;
        this.coach = coach;
        this.compaction = compaction;
        this.budget = budget;
        this.language = language;
        this.aiCalls = aiCalls;
        this.rememberedDevices = rememberedDevices;
        this.rememberMeDays = rememberMeDays;
    }

    /**
     * Forgets remembered devices nobody has used within the remember-me window.
     *
     * <p>The cookie stops being sent after thirty days; the row it pointed at did not stop existing,
     * and it carries the athlete's email and the last time each of their devices was seen. The same
     * number as the cookie's validity, read from the same property, so the table and the cookie
     * agree on what "thirty days" means. Security audit of September 2026, M-2.
     */
    @Scheduled(cron = "${app.security.remembered-devices-purge-cron:0 55 3 * * *}", zone = "Europe/Rome")
    public void purgeStaleRememberedDevices() {
        int gone = rememberedDevices.deleteUnusedBefore(
                Instant.now().minus(Duration.ofDays(rememberMeDays)));
        if (gone > 0) {
            log.info("Purged {} remembered devices unused for {} days", gone, rememberMeDays);
        }
    }

    /**
     * Trims the AI ledger to the last {@link #KEEP_AI_CALLS_FOR}.
     *
     * <p>Why it has to exist: every billed call writes a row, and before every billed call the guard
     * counts the rows the whole platform wrote in the last 24 hours. Without pruning, that count
     * reads a table that only ever grows — the admission check gets slower for the life of the
     * deployment, and fastest-growing exactly when the user base grows. V65 adds the index that
     * makes the count cheap; this keeps the table from being the thing that undoes it.
     *
     * <p>Ninety days, and nothing reads a row nearly that old: every cap in the application is
     * daily. The window exists to answer a billing question after the fact, not to serve a feature.
     *
     * <p>Deleted in slices, each its own short statement, for as long as the slices come back full
     * and the night's {@link #PURGE_BUDGET} lasts. One statement over a months-old backlog would be
     * a long transaction and a pile of WAL at the same hour as the other nightly work; slices of a
     * few thousand are invisible. When the budget runs out with rows still to go, the log says so -
     * that is the line that means the retention is no longer being kept.
     */
    @Scheduled(cron = "${app.ai.ledger-purge-cron:0 50 3 * * *}", zone = "Europe/Rome")
    public void purgeOldAiCalls() {
        Instant before = Instant.now().minus(KEEP_AI_CALLS_FOR);
        long stopAt = System.nanoTime() + PURGE_BUDGET.toNanos();
        int removed = 0;
        boolean backlogLeft = false;
        for (int pass = 0; pass < MAX_PURGE_PASSES; pass++) {
            int gone = aiCalls.deleteOlderThan(before, PURGE_SLICE);
            removed += gone;
            backlogLeft = gone == PURGE_SLICE;
            if (!backlogLeft || System.nanoTime() - stopAt > 0) {
                break;
            }
        }
        if (removed > 0) {
            log.info("Purged {} AI ledger rows older than {} days",
                    removed, KEEP_AI_CALLS_FOR.toDays());
        }
        if (backlogLeft) {
            log.warn("AI ledger purge stopped with rows older than {} days still there; it resumes "
                    + "tomorrow", KEEP_AI_CALLS_FOR.toDays());
        }
    }

    /**
     * Replaces each athlete's oldest conversation with one note.
     *
     * <p>A separate job, half an hour after the insights, rather than more work inside that loop.
     * They touch different athletes — insights go to whoever trained this week, compaction to
     * whoever has talked a lot, and those are not the same people — and a failure in one has no
     * business stopping the other.
     *
     * <p>Bounded by construction: at most one model call per athlete per night, and only for those
     * past the threshold, so on a quiet week this costs nothing at all.
     */
    @Scheduled(cron = "${app.ai.compaction-cron:0 30 3 * * *}", zone = "Europe/Rome")
    public void compactOldConversations() {
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            log.debug("Skipping chat compaction: no AI provider configured");
            return;
        }

        List<UUID> athletes = compaction.athletesNeedingCompaction();
        if (athletes.isEmpty()) {
            return;
        }
        log.info("Compacting chat history for {} athlete(s)", athletes.size());

        int compacted = 0;
        for (UUID athlete : athletes) {
            try {
                compacted += compaction.compact(client, athlete);
            } catch (RuntimeException e) {
                // One athlete's failure must not stop the batch; tomorrow tries again.
                log.warn("Chat compaction failed for user {}: {}", athlete, e.toString());
            }
            pause();
        }
        log.info("Chat compaction complete: {} message(s) replaced by notes", compacted);
    }

    /**
     * Writes one observation about each active athlete whose record supports one.
     *
     * <p><b>Every night at 03:00 Europe/Rome</b>, and it was weekly until now. Worth writing down
     * carefully, because going back to nightly is undoing a decision that was made for a real
     * failure: two near-identical <em>invented</em> notes turned up a day apart, because a habit was
     * being asked for every twenty-four hours from data that barely moves in twenty-four hours, and
     * moving to Monday made them stop.
     *
     * <p>What has changed is that neither half of that failure can happen the same way now. The
     * inventing was cured at the source rather than by asking less often — nothing is asked at all
     * unless the facts have already been counted from the database ({@link HabitEvidence}) — and the
     * repetition is cured by {@code MemoryService.rememberIfNew}, which compares a new note against
     * what is already stored by embedding rather than by string, so the same claim in different
     * words does not get written twice. Weekly was the right dose of a medicine for a disease that
     * has since been treated properly.
     *
     * <p>And weekly is now actively wrong. Three of the four halves of the record move by the day:
     * a weigh-in, a check-up and a meal are daily acts, and an athlete who reports the same calf
     * for three weeks should not wait until Monday for the coach to have noticed. Asked nightly, an
     * athlete whose record supports nothing costs nothing at all — the gate is a few bounded reads
     * — and one whose record supports something has it written down the next morning.
     */
    @Scheduled(cron = "${app.ai.insight-cron}", zone = "Europe/Rome")
    public void generateHabitInsights() {
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            log.debug("Skipping habit insights: no AI provider configured");
            return;
        }

        Instant since = Instant.now().minus(ACTIVE_WINDOW);
        List<UUID> athletes = activeUsers.findEngagedSince(
                since, LocalDate.ofInstant(since, ZoneId.of("Europe/Rome")));
        log.info("Looking for habits worth writing down for {} active athlete(s)", athletes.size());

        int asked = 0;
        // Tallied by reason, not counted. A batch that says "1 athlete had evidence, 0 written" is
        // exactly what ran in production the first night the wider evidence shipped, and it is not
        // a diagnosis: it could mean the model declined to write, or that the note already existed,
        // or that memory is switched off entirely. Those are one healthy case and two faults, and
        // they used to look the same from outside.
        java.util.EnumMap<Outcome, Integer> outcomes = new java.util.EnumMap<>(Outcome.class);
        for (UUID athlete : athletes) {
            HabitEvidence evidence = evidenceFor(athlete);
            if (evidence.isEmpty()) {
                // The common case, and the one the old job could not produce: nothing in this
                // athlete's record supports a claim about them, so nothing is said and no completion
                // is bought. Silence is the honest output of a night with no habit in it.
                continue;
            }
            asked++;
            outcomes.merge(writeInsightFor(client, athlete, evidence), 1, Integer::sum);
            pause();
        }
        log.info("Habit insights complete: {} athlete(s) had evidence, {} written{}",
                asked, outcomes.getOrDefault(Outcome.WRITTEN, 0), tallyOf(outcomes));
    }

    /**
     * What this athlete's record actually supports, read from the database and nothing else.
     *
     * <p>Free — a handful of bounded reads and some counting. That it costs nothing is what lets it
     * be the gate in front of the model rather than a check on the model's answer.
     *
     * <p>Each half is read on its own and a failure in one loses only that half. An athlete whose
     * training summary will not load still has weigh-ins worth reading, and the alternative — one
     * try block around all four — means a broken chart silences the coach about somebody's sleep.
     */
    private HabitEvidence evidenceFor(UUID athlete) {
        return trainingEvidenceFor(athlete)
                .and(safely(athlete, "weigh-ins", () -> weight.evidence(athlete)))
                .and(safely(athlete, "check-ups", () -> checkIns.evidence(athlete, EVIDENCE_DAYS)))
                .and(safely(athlete, "food diary", () -> nutrition.evidence(athlete, EVIDENCE_DAYS)));
    }

    /** Planned-session adherence and running volume: the half this job started with. */
    private HabitEvidence trainingEvidenceFor(UUID athlete) {
        try {
            DashboardSummary summary = dashboard.summaryFor(athlete);
            if (!summary.hasData()) {
                return new HabitEvidence(List.of(), false);
            }
            return HabitEvidence.of(
                    planned.adherence(athlete, EVIDENCE_WEEKS),
                    summary.weeklyVolumes().stream()
                            .map(DashboardSummary.WeeklyVolumePoint::distanceKm)
                            .toList());
        } catch (RuntimeException e) {
            log.warn("Could not read the record for athlete {}: {}", athlete, e.toString());
            return new HabitEvidence(List.of(), false);
        }
    }

    /** One half of the record, or nothing at all if reading it threw. */
    private List<String> safely(UUID athlete, String half, Supplier<List<String>> read) {
        try {
            return read.get();
        } catch (RuntimeException e) {
            log.warn("Could not read the {} of athlete {}: {}", half, athlete, e.toString());
            return List.of();
        }
    }

    /**
     * Asks the model to put one of the established facts into a sentence.
     *
     * <p>The model is a writer here and not a judge. Everything it is allowed to say has already been
     * counted from the database; its whole job is to turn one of those lines into a sentence in the
     * athlete's language that will still read properly in a month. That is the difference between
     * this and what it replaced, where the model was handed a list of kilometres and asked what kind
     * of person the athlete was.
     *
     * <p>A failure for one athlete must not stop the batch: the others still deserve their insight,
     * and the failure will be retried the next night anyway.
     *
     * @return what happened, so the batch can say why it wrote nothing rather than only that it did
     */
    private Outcome writeInsightFor(ChatClient client, UUID athlete, HabitEvidence evidence) {
        // A slot first, and only then the ledger. This job used to call the provider holding no
        // slot at all, so the "at most twenty concurrent calls" invariant did not cover it and a
        // batch running while people were awake put its calls on top of the twenty. The batch quota
        // is small, so it can never be the reason somebody is told the system is busy.
        //
        // Before reserve() and not after, because reserve() writes the ledger row: reserving first
        // and then failing to get a slot would spend the athlete's allowance on a call never made.
        if (!budget.tryAcquireBatchSlot()) {
            log.info("Habit insight skipped for user {}: no batch slot free", athlete);
            return Outcome.NO_BATCH_SLOT;
        }
        try {
            // Reserved before the call, not after: this is a billed completion, and it used to be
            // made without the ledger hearing about it - so an athlete who had spent their whole
            // daily allowance still got one more call every night, and the cap that was supposed
            // to bound their spend could not see it. Checked after the evidence gate, so an athlete
            // with nothing to say about them costs nothing at all, not even a row. On the service
            // lane, with its share of the platform ceiling: the night must not spend the day, nor
            // the athlete's questions (scan S-113, S-007).
            AiBudgetGuard.Reservation reserved = budget.reserveService(athlete, "insight");
            if (reserved.refused()) {
                log.info("Habit insight skipped for user {}: AI budget refused", athlete);
                return Outcome.BUDGET_REFUSED;
            }

            // In the athlete's own language: this sentence is shown to them on the dashboard and
            // in their notes, not kept for the machine.
            org.springframework.ai.chat.model.ChatResponse response = client.prompt()
                    .system(language.instructionFor(athlete) + """
                            You put ONE established fact about an athlete into a sentence, to be
                            remembered for months.

                            The facts are listed below. Every one of them was counted from the
                            athlete's own record - their training, their weigh-ins, the daily
                            check-up they fill in, their food diary. You may not add to them, soften
                            them, explain them or infer anything from them. If a fact is not in the
                            list, it is not true and you may not write it: in particular, do NOT say
                            anything about skipped, missed or interrupted sessions or meals unless a
                            line below says so in those terms.

                            Choose the single most useful line and write it as a habit, so it still
                            reads properly in a month. This sits in the coach's long-term memory
                            beside things like "has tibial fasciitis", which are still true next
                            month. A figure is not: written down, it gets quoted back as current
                            long after it stopped being so. So no percentage, no count, no distance,
                            no weight, and no "this week" or any other word that ties it to the day
                            it was written.

                            You are not a doctor and these are not symptoms.

                            AND SORENESS AFTER TRAINING IS NOT A HABIT, IT IS PHYSIOLOGY. Aching
                            legs the day after a race, a long run or a heavy session are what that
                            session does to legs - every athlete's legs, not this athlete's. Writing
                            "tends to report leg soreness" turns the ordinary consequence of
                            training into a standing characteristic, and the coach then quotes it
                            back for months as though it were a weakness of theirs.
                            So: never write an observation about a symptom unless a line below
                            states the symptom AND states that it happens apart from the training
                            that would explain it. If no line below mentions it, you were not told
                            about it and you may not write about it.

                            Fact: "Of the 12 running sessions booked in the last whole weeks, 5 did
                            not happen." -> "tende a saltare circa una seduta di corsa su tre".
                            Fact: "Weekly running distance has risen in each of the last 4 weeks."
                            -> "il volume di corsa è in crescita costante da un mese".
                            Fact: "On 14 of the 18 days in the last weeks where the athlete logged a
                            full day of meals, the protein they logged was below their daily protein
                            target." -> "tende a stare sotto il proprio obiettivo proteico".

                            One sentence, at most 30 words. No advice, no encouragement, no
                            greeting. If no line below is worth remembering, reply exactly: NOTHING.
                            Write NOTHING in capitals in English, exactly like that, whatever
                            language you are writing the observation in.
                            """ + SecureCoachPrompt.HEALTH_BOUNDARY)
                    .user(evidence.asPrompt())
                    .call()
                    .chatResponse();
            budget.recordSpend(reserved.callId(), response);
            String observation = response == null || response.getResult() == null
                    ? null : response.getResult().getOutput().getText();

            if (observation == null || observation.isBlank()
                    || observation.strip().equals("NOTHING")) {
                // The model read the facts and judged none of them worth remembering for months.
                // A legitimate answer, and it used to be the one indistinguishable from every
                // other reason nothing appeared.
                log.info("Habit insight for user {}: the model had nothing worth keeping", athlete);
                return Outcome.NOTHING_TO_SAY;
            }
            String written = observation.strip();
            if (!topicPolicy.passes(written, "nightly insight")) {
                // Goes into the coach's memory for months, and is shown on the home.
                return Outcome.WITHHELD;
            }
            if (!isDurable(written)) {
                // Refused rather than stored. The prompt asks for a habit; a prompt is guidance and
                // this is the guarantee, because the cost of one snapshot getting through is months
                // of the coach quoting it as current.
                log.info("Habit insight for user {} discarded: it states a figure, not a habit",
                        athlete);
                return Outcome.NOT_DURABLE;
            }
            if (claimsSkipping(written) && !evidence.coversAdherence()) {
                log.info("Habit insight for user {} discarded: it claims skipped sessions and the "
                        + "evidence does not mention any", athlete);
                return Outcome.UNGROUNDED_CLAIM;
            }
            if (claimsSymptom(written) && !evidence.coversSymptoms()) {
                // Stessa guardia di sopra, per un difetto arrivato allo stesso modo: e' comparsa la
                // nota "tende a riferire indolenzimento alle gambe" il giorno dopo una gara di 5 km,
                // e nell'evidenza non c'era una sola riga sull'indolenzimento. Il modello l'aveva
                // presa dall'ESEMPIO del prompt, che adesso non c'e' piu'.
                log.info("Habit insight for user {} discarded: it claims a symptom and the evidence "
                        + "does not mention one", athlete);
                return Outcome.UNGROUNDED_CLAIM;
            }
            return switch (memory.rememberIfNew(athlete, written, MemorySource.INSIGHT)) {
                case STORED -> Outcome.WRITTEN;
                case ALREADY_SAID -> Outcome.ALREADY_SAID;
                case NO_EMBEDDING_MODEL -> Outcome.MEMORY_OFF;
                case UNUSABLE_TEXT, WRITE_FAILED -> Outcome.WRITE_FAILED;
            };

        } catch (RuntimeException e) {
            log.warn("Could not generate an insight for athlete {}: {}", athlete, e.toString());
            return Outcome.CALL_FAILED;
        } finally {
            budget.releaseBatchSlot();
        }
    }

    /**
     * What became of one athlete's insight.
     *
     * <p>Every one of these was a {@code false} or a {@code log.debug}, and one line in the batch
     * summary counted how many of them were not. The night the wider evidence first ran in
     * production the line read <i>"1 athlete(s) had evidence, 0 written"</i> and there was nothing
     * else in the log: no way to tell a coach that had nothing to add from a coach whose memory was
     * switched off. Naming the outcomes is what makes that line answer the question instead of
     * raising it.
     */
    private enum Outcome {
        WRITTEN("written"),
        NOTHING_TO_SAY("nothing worth keeping"),
        ALREADY_SAID("already said"),
        NOT_DURABLE("stated a figure"),
        UNGROUNDED_CLAIM("claimed skipping without evidence"),
        WITHHELD("withheld by the topic policy"),
        MEMORY_OFF("NO EMBEDDING MODEL"),
        WRITE_FAILED("write failed"),
        BUDGET_REFUSED("budget refused"),
        NO_BATCH_SLOT("no batch slot"),
        CALL_FAILED("call failed");

        private final String label;

        Outcome(String label) {
            this.label = label;
        }
    }

    /** The outcomes as " (already said 1, NO EMBEDDING MODEL 2)", or nothing when all were writes. */
    private static String tallyOf(java.util.Map<Outcome, Integer> outcomes) {
        StringBuilder said = new StringBuilder();
        outcomes.forEach((outcome, count) -> {
            if (outcome != Outcome.WRITTEN) {
                said.append(said.isEmpty() ? " (" : ", ").append(outcome.label).append(' ')
                        .append(count);
            }
        });
        return said.isEmpty() ? "" : said.append(')').toString();
    }

    /**
     * Whether a sentence is about sessions not happening.
     *
     * <p>A backstop aimed squarely at the reported failure, and narrow on purpose. It only refuses
     * when the evidence contains no line about adherence at all — so an athlete whose record shows
     * missed sessions can still be told they miss them, and one whose record shows only a rising
     * volume cannot be told anything about skipping, which is exactly the sentence that appeared
     * twice in production about somebody who had not skipped anything.
     *
     * <p>Word stems in both languages the application speaks, matched loosely: "salta", "saltare" and
     * "saltate" all begin the same way, and a guard that has to enumerate conjugations is a guard
     * that misses one.
     */
    static boolean claimsSkipping(String observation) {
        String text = observation.toLowerCase(java.util.Locale.ROOT);
        for (String stem : new String[] {
                "salta", "salti", "interromp", "abbandon", "rinunc", "mancat", "perde le",
                "skip", "miss", "drop", "abandon", "cut short"}) {
            if (text.contains(stem)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Se l'osservazione parla di un sintomo.
     *
     * <p><b>Il difetto:</b> il giorno dopo una gara di 5 km e' comparsa la nota <i>"tende a riferire
     * indolenzimento alle gambe"</i>, marcata OSSERVATO, cioe' una cosa che il sistema crede di aver
     * capito sull'atleta. Riferito cosi': <i>"dovrebbe capire che l'indolenzimento e' dovuto
     * all'allenamento se ieri ho fatto una gara di corsa"</i>. Ha ragione due volte: le gambe dopo
     * una gara fanno male a chiunque, ed e' quindi fisiologia e non una caratteristica di questa
     * persona - ma soprattutto <b>nell'evidenza non c'era una sola riga sull'indolenzimento</b>.
     * {@link HabitEvidence} porta l'aderenza e l'andamento dei chilometri, e nient'altro.
     *
     * <p>Quella frase veniva dall'<b>esempio del prompt</b>, che ne conteneva una quasi identica. Il
     * modello non ha dedotto male: ha copiato. L'esempio e' stato tolto, e questa e' la garanzia
     * sotto - perche' un esempio tolto e' una richiesta, e in questa sessione se ne sono viste
     * cinque scavalcate.
     *
     * <p>Oggi {@code coversSymptoms()} e' sempre falso, quindi ogni osservazione su un sintomo viene
     * rifiutata. E' voluto: finche' nessuno raccoglie quei giorni, non c'e' niente su cui fondarla.
     * Il giorno in cui l'evidenza li portera' davvero, la guardia si aprira' da sola e restera' la
     * regola scritta nel prompt - un sintomo che segue l'allenamento che lo spiega non e'
     * un'abitudine.
     *
     * <p>Radici in tutte e due le lingue, come la guardia sull'aderenza: una guardia che deve
     * elencare le coniugazioni e' una guardia che ne dimentica una.
     */
    static boolean claimsSymptom(String observation) {
        String text = observation.toLowerCase(java.util.Locale.ROOT);
        for (String stem : new String[] {
                "indolenz", "dolor", "dolent", "fastidi", "infiamm", "affatic", "crampi",
                "rigid", "gonfi", "male a", "male al", "male ai", "male alle",
                "sore", "ache", "aching", "pain", "stiff", "swell", "cramp", "inflam",
                "fatigue", "discomfort"}) {
            if (text.contains(stem)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether an observation is about the athlete rather than about one week.
     *
     * <p>The line between the two is whether it survives being read a month later. "Tends to skip
     * the second strength session" does; "completed 34% of planned sessions this week" does not -
     * and nothing takes it down, so it is quoted as current for as long as the note exists. That is
     * how a card reading 17% ended up sitting under a paragraph saying 34%.
     *
     * <p>Digits are the tell, and they are refused outright rather than judged: a percentage, a
     * count and a distance are all snapshots, and a habit worth remembering for months can always
     * be written without one. The words that pin a sentence to its day are refused for the same
     * reason, and that half of the rule lives in {@link DurableNote} because the notes written from
     * the athlete's own words need it too — the digit half is only right here, where a figure is
     * always a snapshot.
     */
    static boolean isDurable(String observation) {
        return !observation.matches(".*\\d.*") && !DurableNote.tiedToTheDay(observation);
    }

    private void pause() {
        try {
            Thread.sleep(PAUSE_BETWEEN_CALLS);
        } catch (InterruptedException e) {
            // Shutdown while pausing: stop politely rather than swallowing the signal.
            Thread.currentThread().interrupt();
        }
    }
}
