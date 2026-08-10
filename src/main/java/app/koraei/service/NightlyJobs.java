package app.koraei.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import app.koraei.dto.DashboardSummary;
import app.koraei.model.MemorySource;
import app.koraei.repository.UserActivitySummaryRepository;

/**
 * The nightly batch (spec §2.3.3, §9.8).
 *
 * <p>Once a night the coach looks at each active athlete's week and writes down one observation —
 * "paces have drifted slower on long runs while heart rate held steady". Those observations become
 * memories, which is what makes the coach able to say something useful before being asked.
 *
 * <p>Generating them at night rather than when a dashboard is opened costs one model call per
 * active athlete per day, at a predictable hour with no users waiting. Doing it on demand would
 * multiply the cost by however many times someone refreshes a page.
 *
 * <p>Runs on a single instance. With more than one, two instances would generate duplicate
 * insights; that is the point at which a scheduler lock (ShedLock) becomes necessary — noted here
 * so it is not discovered in production.
 */
@Service
public class NightlyJobs {

    private static final Logger log = LoggerFactory.getLogger(NightlyJobs.class);

    /** Athletes who trained within this window get an insight. */
    private static final Duration ACTIVE_WINDOW = Duration.ofDays(7);

    /**
     * Pause between model calls, to stay well inside the provider's rate limits. Nobody is
     * waiting, so there is no reason to rush.
     */
    private static final Duration PAUSE_BETWEEN_CALLS = Duration.ofSeconds(2);

    private final UserActivitySummaryRepository activeUsers;
    private final DashboardService dashboard;
    private final MemoryService memory;
    private final CoachClient coach;
    private final ChatCompactionService compaction;
    private final AiBudgetGuard budget;
    private final AthleteLanguage language;

    public NightlyJobs(
            UserActivitySummaryRepository activeUsers,
            DashboardService dashboard,
            MemoryService memory,
            CoachClient coach,
            ChatCompactionService compaction,
            AiBudgetGuard budget,
            AthleteLanguage language) {
        this.activeUsers = activeUsers;
        this.dashboard = dashboard;
        this.memory = memory;
        this.coach = coach;
        this.compaction = compaction;
        this.budget = budget;
        this.language = language;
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
     * Writes one observation per active athlete.
     *
     * <p>03:00 Europe/Rome: after the day's training has been uploaded, before anyone is awake to
     * notice the load.
     */
    @Scheduled(cron = "${app.ai.insight-cron:0 0 3 * * *}", zone = "Europe/Rome")
    public void generateDailyInsights() {
        ChatClient client = coach.withoutTools().orElse(null);
        if (client == null) {
            log.debug("Skipping nightly insights: no AI provider configured");
            return;
        }

        List<UUID> athletes = activeUsers.findActiveSince(Instant.now().minus(ACTIVE_WINDOW));
        log.info("Generating nightly insights for {} active athlete(s)", athletes.size());

        int written = 0;
        for (UUID athlete : athletes) {
            if (writeInsightFor(client, athlete)) {
                written++;
            }
            pause();
        }
        log.info("Nightly insights complete: {} written", written);
    }

    /**
     * Asks the model for one observation about an athlete's recent training.
     *
     * <p>A failure for one athlete must not stop the batch: the others still deserve their
     * insight, and the failure will be retried tomorrow anyway.
     *
     * @return true when something was stored
     */
    private boolean writeInsightFor(ChatClient client, UUID athlete) {
        try {
            DashboardSummary summary = dashboard.summaryFor(athlete);
            if (!summary.hasData()) {
                return false;
            }
            // Reserved before the call, not after: this is a billed completion, and it used to be
            // made without the ledger hearing about it - so an athlete who had spent their whole
            // daily allowance still got one more call every night, and the cap that was supposed
            // to bound their spend could not see it. Checked after hasData() so a quiet week
            // costs nothing at all, not even a row.
            if (budget.reserve(athlete, "insight") != null) {
                log.debug("Nightly insight skipped for user {}: AI budget refused", athlete);
                return false;
            }

            // In the athlete's own language: this sentence is shown to them on the dashboard and
            // in their notes, not kept for the machine.
            String observation = client.prompt()
                    .system(language.instructionFor(athlete) + """
                            You write one short observation about an endurance athlete's
                            training, to be remembered for months.

                            This goes into the coach's long-term memory, beside things like "has
                            tibial fasciitis" and "dislocated a collarbone in August". Those are
                            still true next month. A figure is not: written down, it is quoted back
                            as though it were current long after it stopped being so.

                            So write a HABIT or a TENDENCY that the weeks below reveal - something
                            that would still be worth knowing in a month. Never a percentage, never
                            a count, never a distance, and never "this week" or any other word that
                            ties the sentence to the day it was written.

                            Good: "tends to skip the second strength session of the week".
                            Good: "running volume has been climbing steadily for a month".
                            Bad: "completed 34% of planned sessions this week" - true for a day.
                            Bad: "ran 16 km" - a fact about one week, not about the athlete.

                            Rules: one sentence, at most 30 words. No advice, no encouragement, no
                            greeting. If the weeks below show no habit worth remembering - which is
                            the common case, and costs nothing - reply exactly: NOTHING. Write
                            NOTHING in capitals in English, exactly like that, whatever language
                            you are writing the observation in.
                            """)
                    .user(describe(summary))
                    .call()
                    .content();

            if (observation == null || observation.isBlank() || observation.strip().equals("NOTHING")) {
                return false;
            }
            if (!isDurable(observation.strip())) {
                // Refused rather than stored. The prompt asks for a habit; a prompt is guidance and
                // this is the guarantee, because the cost of one snapshot getting through is months
                // of the coach quoting it as current.
                log.info("Nightly insight for user {} discarded: it states a figure, not a habit",
                        athlete);
                return false;
            }
            return memory.remember(athlete, observation.strip(), MemorySource.INSIGHT);

        } catch (RuntimeException e) {
            log.warn("Could not generate an insight for athlete {}: {}", athlete, e.toString());
            return false;
        }
    }

    /**
     * Describes the week in figures.
     *
     * <p>Only aggregates leave the server — no identifiers, no raw telemetry (spec §7.8).
     */
    private String describe(DashboardSummary summary) {
        StringBuilder text = new StringBuilder();
        // No load points, and no acute:chronic ratio either. This block used to hand over "training
        // load last 7 days: 70" and "usual weekly load: 79", and the observation quoted them
        // straight back at the athlete - a unit that appears nowhere in the interface, in a
        // sentence sitting under a tile that said 0% of the sessions they planned. The same figure
        // the page shows, in the same words, or nothing.
        // No percentage for the current week. Handing over "34% of planned sessions" and asking
        // for an observation gets "completed 34% of planned sessions" back - a sentence that was
        // true for a few hours and then sat in the coach's memory for four days, being quoted at
        // an athlete whose page said 17%. What is durable is the shape of several weeks, which is
        // below; one week's standing is not a fact about the athlete.
        text.append("Recent weekly distances (km), oldest first: ");
        text.append(summary.weeklyVolumes().stream()
                .map(week -> String.format("%.0f", week.distanceKm()))
                .reduce((a, b) -> a + ", " + b)
                .orElse("none"));
        return text.toString();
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
     * reason, in both languages the application speaks.
     */
    static boolean isDurable(String observation) {
        String text = observation.toLowerCase(java.util.Locale.ROOT);
        if (text.matches(".*\\d.*")) {
            return false;
        }
        for (String tiedToToday : new String[] {
                "questa settimana", "this week", "oggi", "today", "ieri", "yesterday",
                "settimana scorsa", "last week"}) {
            if (text.contains(tiedToToday)) {
                return false;
            }
        }
        return true;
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
