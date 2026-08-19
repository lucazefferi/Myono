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
 * <p>These rows used to be immutable, on the reasoning that a meal is a fact about the past and the
 * way to correct one is to delete it and log it again. That reasoning had a cost nobody had counted:
 * logging a meal spends an AI interaction, so delete-and-relog charged the athlete a second
 * interaction to fix the first one's mistake. And the mistake is not rare — it is the normal outcome
 * of estimating from a photograph. Reported as exactly that: "it read 150 g of pasta off the photo
 * and it was 100, and I have to be able to correct it."
 *
 * <p>So the figures are editable and the day, the athlete and the creation time are not: what is
 * corrected is the reading, never which day it belongs to or whose it is. The old objection —
 * "an edit form would have to answer what the numbers used to be" — turned out to have an answer,
 * which is that nobody asked: the athlete is correcting a guess, not amending a record, and the
 * source changes to {@link NutritionSource#MANUAL} to say the figures are now theirs.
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

    @Column(name = "description", nullable = false, length = 300)
    private String description;

    /**
     * What the athlete typed, normalised, so the same meal typed again costs nothing.
     *
     * <p>Null for anything not typed — a photograph has no words to match on — and null for every
     * row written before this column existed. Both are simply never matched, which is why there is no
     * backfill: the rule for computing a key lives in one place in Java, and an SQL backfill would be
     * a second implementation of it that had to agree forever.
     *
     * <p>Writable, and it has to be. This column used to be {@code updatable = false}, from when a
     * correction changed only the figures and the words it was keyed under stayed true. A correction
     * is now a change to the words themselves, so leaving the old key would file the new figures under
     * the old meal — an entry corrected from "150 g di pasta" to "100 g" would answer for "150 g"
     * forever after, which is the estimate the athlete had just said was wrong. Hibernate omits a
     * non-updatable column from every UPDATE silently, so this would have failed without a word in any
     * log.
     */
    @Column(name = "description_key", length = 300)
    private String descriptionKey;

    @Column(name = "kcal")
    private Integer kcal;

    @Column(name = "carbs_g", precision = 6, scale = 1)
    private BigDecimal carbsG;

    @Column(name = "protein_g", precision = 6, scale = 1)
    private BigDecimal proteinG;

    @Column(name = "fat_g", precision = 6, scale = 1)
    private BigDecimal fatG;

    @Column(name = "water_ml")
    private Integer waterMl;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 12)
    private NutritionSource source;

    /**
     * Whether these figures were copied from an earlier entry rather than estimated again.
     *
     * <p>Orthogonal to {@link #source}, which says where the numbers came from originally. A reused
     * correction is both MANUAL and reused, and the athlete wants to know both things: that the
     * figures are their own, and that asking for them cost nothing.
     */
    @Column(name = "reused", nullable = false)
    private boolean reused;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    protected NutritionEntry() {
        // for JPA
    }

    public NutritionEntry(UUID id, UUID userId, LocalDate loggedOn, String description,
            String descriptionKey, Integer kcal, BigDecimal carbsG, BigDecimal proteinG,
            BigDecimal fatG, Integer waterMl, NutritionSource source, boolean reused) {
        this.id = id;
        this.userId = userId;
        this.loggedOn = loggedOn;
        this.description = description;
        this.descriptionKey = descriptionKey;
        this.kcal = kcal;
        this.carbsG = carbsG;
        this.proteinG = proteinG;
        this.fatG = fatG;
        this.waterMl = waterMl;
        this.source = source;
        this.reused = reused;
    }

    /**
     * Replaces the whole reading: the athlete corrected what they ate, and these are the figures for
     * what they actually ate.
     *
     * <p>One method rather than a setter each, because a correction is one act — the words, the
     * figures and the key that finds them again all move together, and a half-applied one is a row
     * whose numbers belong to a different meal than its description.
     *
     * <p>{@code source} moves with them and is the model's again, because these figures are the
     * model's reading of the corrected words. It is no longer MANUAL: nothing hand-types a figure any
     * more. The enum keeps that constant for the rows written before this changed, which are still
     * the athlete's own numbers and still say so.
     */
    public void reestimatedAs(String description, String descriptionKey, Integer kcal,
            BigDecimal carbsG, BigDecimal proteinG, BigDecimal fatG, Integer waterMl,
            NutritionSource source, boolean reused) {

        this.description = description;
        this.descriptionKey = descriptionKey;
        this.kcal = kcal;
        this.carbsG = carbsG;
        this.proteinG = proteinG;
        this.fatG = fatG;
        this.waterMl = waterMl;
        this.source = source;
        this.reused = reused;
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

    /** The normalised words this entry answers for, or null when there are none to match on. */
    public String getDescriptionKey() {
        return descriptionKey;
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

    public boolean isReused() {
        return reused;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
