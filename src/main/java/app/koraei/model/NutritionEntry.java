package app.koraei.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One thing eaten or drunk, on one day.
 *
 * <p>Immutable once written. A meal is a fact about the past, and the way to correct one is to
 * delete it and log it again — which is one action for the athlete and one row for the database,
 * against an edit form that would need to answer "what did the numbers used to be".
 *
 * <p>Every macro is nullable, and that is load-bearing rather than lax. "Two glasses of water" has
 * hydration and nothing else; an estimate off a photograph may have kcal and fat and no honest
 * number for the rest. Null says "not known"; zero would say "none" and drag every total down.
 */
@Entity
@Table(name = "nutrition_entries")
public class NutritionEntry {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Tenant key. Every read goes through it, so no query can reach another athlete's day. */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "logged_on", nullable = false, updatable = false)
    private LocalDate loggedOn;

    @Column(name = "description", nullable = false, length = 300, updatable = false)
    private String description;

    @Column(name = "kcal", updatable = false)
    private Integer kcal;

    @Column(name = "carbs_g", precision = 6, scale = 1, updatable = false)
    private BigDecimal carbsG;

    @Column(name = "protein_g", precision = 6, scale = 1, updatable = false)
    private BigDecimal proteinG;

    @Column(name = "fat_g", precision = 6, scale = 1, updatable = false)
    private BigDecimal fatG;

    @Column(name = "water_ml", updatable = false)
    private Integer waterMl;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 12, updatable = false)
    private NutritionSource source;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected NutritionEntry() {
        // for JPA
    }

    public NutritionEntry(UUID id, UUID userId, LocalDate loggedOn, String description,
            Integer kcal, BigDecimal carbsG, BigDecimal proteinG, BigDecimal fatG, Integer waterMl,
            NutritionSource source) {
        this.id = id;
        this.userId = userId;
        this.loggedOn = loggedOn;
        this.description = description;
        this.kcal = kcal;
        this.carbsG = carbsG;
        this.proteinG = proteinG;
        this.fatG = fatG;
        this.waterMl = waterMl;
        this.source = source;
    }

    /** True when nothing usable was estimated — a row like this is not worth storing. */
    public boolean isEmpty() {
        return kcal == null && carbsG == null && proteinG == null && fatG == null && waterMl == null;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getLoggedOn() {
        return loggedOn;
    }

    public String getDescription() {
        return description;
    }

    public Integer getKcal() {
        return kcal;
    }

    public BigDecimal getCarbsG() {
        return carbsG;
    }

    public BigDecimal getProteinG() {
        return proteinG;
    }

    public BigDecimal getFatG() {
        return fatG;
    }

    public Integer getWaterMl() {
        return waterMl;
    }

    public NutritionSource getSource() {
        return source;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
