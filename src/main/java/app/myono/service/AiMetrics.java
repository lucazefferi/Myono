package app.myono.service;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

/**
 * The handful of measurements worth watching (spec §12.1).
 *
 * <p>Chosen for a specific operating model: one person who needs to notice problems without
 * staring at dashboards. Each metric here corresponds to an action someone would actually take.
 *
 * <ul>
 *   <li>{@code ai.tokens} — the spend, near enough to real time to catch a runaway loop the same
 *       day rather than on the next invoice.
 *   <li>{@code ai.chat.duration} — how long answers take, and how often the provider fails.
 *   <li>{@code ai.refusals} — how often a limit turned a request away, by reason. A handful is
 *       normal use meeting the cap; a spike of {@code system_busy} is a capacity problem, and a
 *       spike of {@code too_fast} on one athlete is a script.
 * </ul>
 *
 * <p>There was a fourth, {@code ai.toolcalls}, meant to show which of the coach's tools earn their
 * keep. Nothing ever called it, so the counter never existed in the registry — a metric that reads
 * zero forever is worse than no metric, because somebody will believe it. The per-tool debug log in
 * {@code CoachTools} answers the same question when it is actually being asked.
 */
@Component
public class AiMetrics {

    private final MeterRegistry registry;

    public AiMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /**
     * What the night did to the habits: rows written or changed, rows taken down. Two counters,
     * because a night that writes nothing and a night that drops everything look the same from a
     * log line that only says "complete" (03/10, lotto B2).
     */
    public void recordHabits(int written, int dropped) {
        Counter.builder("ai.habits").tag("outcome", "written").register(registry).increment(written);
        Counter.builder("ai.habits").tag("outcome", "dropped").register(registry).increment(dropped);
    }

    /** Records a completed exchange with the model. */
    public void recordChat(long durationMillis, boolean success, Integer promptTokens, Integer completionTokens) {
        Timer.builder("ai.chat.duration")
                .tag("outcome", success ? "success" : "error")
                .register(registry)
                .record(java.time.Duration.ofMillis(durationMillis));

        if (promptTokens != null) {
            countTokens("prompt", promptTokens);
        }
        if (completionTokens != null) {
            countTokens("completion", completionTokens);
        }
    }

    /** Records a request refused by the budget limits, which is a signal of abuse or of a bug. */
    public void recordRefusal(String reason) {
        Counter.builder("ai.refusals").tag("reason", reason).register(registry).increment();
    }

    /**
     * Records a model answer the server withheld ({@link CoachTopicPolicy#screen}), per surface and
     * reason. A rule the model breaks shows up here before an athlete reports it.
     */
    public void recordWithheld(String surface, String reason) {
        Counter.builder("ai.output.withheld").tag("surface", surface).tag("reason", reason)
                .register(registry).increment();
    }

        private void countTokens(String type, int amount) {
        Counter.builder("ai.tokens").tag("type", type).register(registry).increment(amount);
    }
}
