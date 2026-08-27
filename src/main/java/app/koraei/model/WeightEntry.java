package app.koraei.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * What the athlete weighed on one morning.
 *
 * <p>A composite key of athlete and day rather than a surrogate id, because the day <em>is</em> the
 * identity here: weighing yourself twice before breakfast is one fact about one morning, and the
 * second reading replaces the first rather than joining it. Every other table in this application
 * has a UUID because two rows can genuinely be alike — two runs of 5 km, two plates of pasta. Two
 * weights on one day cannot.
 *
 * <p>The row is written alongside {@code users.weight_kg} and never instead of it. That column still
 * means "what they weigh now" and every formula that reads it — the calorie targets, the energy
 * estimates — keeps working without knowing this table exists.
 */
@Entity
@Table(name = "weight_entries")
public class WeightEntry {

    /** The lightest and heaviest a person is, past which the figure is a typo. Also in the schema. */
    public static final BigDecimal MIN_KG = new BigDecimal("25");
    public static final BigDecimal MAX_KG = new BigDecimal("400");

    @EmbeddedId
    private Key key;

    @Column(name = "weight_kg", nullable = false, precision = 5, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false)
    private Instant updatedAt;

    protected WeightEntry() {
        // JPA
    }

    public WeightEntry(UUID userId, LocalDate day, BigDecimal weightKg) {
        this.key = new Key(userId, day);
        this.weightKg = weightKg;
    }

    public UUID getUserId() {
        return key.userId();
    }

    public LocalDate getWeighedOn() {
        return key.weighedOn();
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** The later reading of a day wins and refreshes that day's reminder state. */
    public void reweigh(BigDecimal weightKg) {
        this.weightKg = weightKg;
        this.updatedAt = Instant.now();
    }

    /**
     * The key, as a class because JPA needs one it can instantiate.
     *
     * <p>A record would say this better and cannot be used: {@code @EmbeddedId} requires a no-argument
     * constructor and mutable fields.
     */
    @Embeddable
    public static class Key implements Serializable {

        @Column(name = "user_id", nullable = false, updatable = false)
        private UUID userId;

        @Column(name = "weighed_on", nullable = false, updatable = false)
        private LocalDate weighedOn;

        protected Key() {
            // JPA
        }

        Key(UUID userId, LocalDate weighedOn) {
            this.userId = userId;
            this.weighedOn = weighedOn;
        }

        UUID userId() {
            return userId;
        }

        LocalDate weighedOn() {
            return weighedOn;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key
                    && Objects.equals(userId, key.userId)
                    && Objects.equals(weighedOn, key.weighedOn);
        }

        @Override
        public int hashCode() {
            return Objects.hash(userId, weighedOn);
        }
    }
}
