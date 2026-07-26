package app.koraei.service;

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
 *   <li>{@code ai.toolcalls} — which tools the coach actually uses. Some will turn out to be dead
 *       weight, and knowing which is the only honest way to decide what to remove.
 * </ul>
 */
@Component
public class AiMetrics {

    private final MeterRegistry registry;

    public AiMetrics(MeterRegistry registry) {
        this.registry = registry;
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

    /** Records that the coach used one of its tools. */
    public void recordToolCall(String toolName) {
        Counter.builder("ai.toolcalls").tag("tool", toolName).register(registry).increment();
    }

    /** Records a request refused by the budget limits, which is a signal of abuse or of a bug. */
    public void recordRefusal(String reason) {
        Counter.builder("ai.refusals").tag("reason", reason).register(registry).increment();
    }

    private void countTokens(String type, int amount) {
        Counter.builder("ai.tokens").tag("type", type).register(registry).increment(amount);
    }
}
