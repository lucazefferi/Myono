package app.hybrx.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * One billed call to the model, from any feature that makes one.
 *
 * <p>{@link app.hybrx.service.AiBudgetGuard}'s daily cap used to be counted from stored chat
 * messages, which meant a feature calling the same model without writing a {@code ChatMessage} —
 * the gym coach's deviation feedback and session summary — spent budget the cap never saw. A row
 * here is written whenever a call is actually attempted, whichever feature made it, so the cap
 * counts every caller from one shared ledger instead of assuming there is only one.
 *
 * <p>{@code feature} exists for the metric, not for the limit: the cap sums every row for the
 * athlete regardless of which feature wrote it, because the budget it protects is the athlete's
 * spend as a whole, not a separate allowance per feature.
 */
@Entity
@Table(name = "ai_calls")
public class AiCall {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "feature", nullable = false, length = 30, updatable = false)
    private String feature;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    /**
     * What the call actually cost, once it has answered.
     *
     * <p>Null until then, and null for ever if it never answered — which is the honest value: the
     * row is written before the call is made, so at the moment it is created these are not yet
     * facts. A failed call has spent one of the athlete's attempts and no tokens at all, and those
     * are two different things that a zero would blur.
     */
    @Column(name = "input_tokens")
    private Integer inputTokens;

    @Column(name = "output_tokens")
    private Integer outputTokens;

    /** Which model answered, so the history stays calculable across a change of model. */
    @Column(name = "model", length = 60)
    private String model;

    protected AiCall() {
        // for JPA
    }

    public AiCall(UUID id, UUID userId, String feature) {
        this.id = id;
        this.userId = userId;
        this.feature = feature;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getFeature() {
        return feature;
    }

    public Integer getInputTokens() {
        return inputTokens;
    }

    public Integer getOutputTokens() {
        return outputTokens;
    }

    public String getModel() {
        return model;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
