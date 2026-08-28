package app.koraei.model;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One written eating plan, as the coach produced it.
 *
 * <p>The meals live in {@code planJson} as one document rather than in rows of their own. This is
 * written whole and read whole — see the migration for why that is a decision and not laziness — and
 * the totals beside it are the same figures the document carries, kept as columns so the card can
 * show what a plan adds up to without parsing it.
 *
 * <p>Ownership, source and creation time are immutable. A newly imported sheet replaces the current
 * document, while corrections made from the page update only the normalized JSON for that same row.
 * The uploaded image is never part of this entity.
 */
@Entity
@Table(name = "diet_plans")
public class DietPlan {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    /** Tenant key. Every read goes through it (spec §7.6). */
    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "plan_json", nullable = false)
    private String planJson;

    @Column(name = "kcal", updatable = false)
    private Integer kcal;

    @Column(name = "protein_g", updatable = false)
    private Short proteinG;

    @Column(name = "carbs_g", updatable = false)
    private Short carbsG;

    @Column(name = "fat_g", updatable = false)
    private Short fatG;

    /** Who wrote it — see {@link DietPlanSource} for why this is stored rather than inferred. */
    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 16, updatable = false)
    private DietPlanSource source;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected DietPlan() {
        // JPA
    }

    public DietPlan(UUID id, UUID userId, String planJson, Integer kcal, Short proteinG,
            Short carbsG, Short fatG, DietPlanSource source) {
        this.id = id;
        this.source = source;
        this.userId = userId;
        this.planJson = planJson;
        this.kcal = kcal;
        this.proteinG = proteinG;
        this.carbsG = carbsG;
        this.fatG = fatG;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getPlanJson() {
        return planJson;
    }

    /** Replaces only the normalized editable document; ownership, source and creation stay fixed. */
    public void replacePlanJson(String planJson) {
        if (planJson == null || planJson.isBlank()) {
            throw new IllegalArgumentException("planJson is required");
        }
        this.planJson = planJson;
    }

    public Integer getKcal() {
        return kcal;
    }

    public Short getProteinG() {
        return proteinG;
    }

    public Short getCarbsG() {
        return carbsG;
    }

    public Short getFatG() {
        return fatG;
    }

    public DietPlanSource getSource() {
        return source;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
