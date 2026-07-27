package app.koraei.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * One billed call to the model, from any feature that makes one.
 *
 * <p>{@link app.koraei.service.AiBudgetGuard}'s daily cap used to be counted from stored chat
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

    public Instant getCreatedAt() {
        return createdAt;
    }
}
