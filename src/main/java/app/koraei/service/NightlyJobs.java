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
    private final ObjectProvider<ChatClient> chatClient;

    public NightlyJobs(
            UserActivitySummaryRepository activeUsers,
            DashboardService dashboard,
            MemoryService memory,
            ObjectProvider<ChatClient> chatClient) {
        this.activeUsers = activeUsers;
        this.dashboard = dashboard;
        this.memory = memory;
        this.chatClient = chatClient;
    }

    /**
     * Writes one observation per active athlete.
     *
     * <p>03:00 Europe/Rome: after the day's training has been uploaded, before anyone is awake to
     * notice the load.
     */
    @Scheduled(cron = "${app.ai.insight-cron:0 0 3 * * *}", zone = "Europe/Rome")
    public void generateDailyInsights() {
        ChatClient client = chatClient.getIfAvailable();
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

            String observation = client.prompt()
                    .system("""
                            You write one short observation about an endurance athlete's recent
                            training, for the coach to recall later.

                            Rules: one sentence, at most 30 words. State only what the figures
                            below show. No advice, no encouragement, no greeting. If the figures
                            show nothing noteworthy, reply exactly: NOTHING
                            """)
                    .user(describe(summary))
                    .call()
                    .content();

            if (observation == null || observation.isBlank() || observation.strip().equals("NOTHING")) {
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
        text.append("Training load last 7 days: ").append(Math.round(summary.acuteLoad())).append('\n');
        text.append("Usual weekly load (28-day average): ").append(Math.round(summary.chronicLoad())).append('\n');
        if (summary.acuteChronicRatio() != null) {
            text.append("Acute:chronic ratio: ")
                    .append(String.format("%.2f", summary.acuteChronicRatio())).append('\n');
        }
        text.append("Recent weekly distances (km): ");
        text.append(summary.weeklyVolumes().stream()
                .map(week -> String.format("%.0f", week.distanceKm()))
                .reduce((a, b) -> a + ", " + b)
                .orElse("none"));
        return text.toString();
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
