package app.koraei.dto;

import java.math.BigDecimal;

/**
 * A correction to one logged meal, as the form carries it.
 *
 * <p>The reason this exists is arithmetic rather than aesthetics: logging a meal spends an AI
 * interaction, so the previous advice — delete the wrong entry and log it again — charged the athlete
 * twice for one mistake. And it is the ordinary mistake: an estimate off a photograph read 150 g of
 * pasta where there were 100. Correcting it must cost nothing, which means no model and therefore this
 * form.
 *
 * <p>A mutable class rather than a record, following {@link MacroTargetForm}: Spring binds it by
 * setters, and every numeric field has to accept an empty string as null. Null is a real answer here
 * too — clearing the protein box means "no honest figure for this", which is what the column already
 * says with a null, and is not the same as zero.
 *
 * <p>The ceilings are {@link MealEstimate}'s, not this class's. An athlete typing 40 000 kcal is doing
 * what a misread label does, and a figure the estimator would have thrown away must not get in through
 * the form instead — one set of bounds, both doors.
 */
public class MealCorrectionForm {

    private String description;
    private Integer kcal;
    private BigDecimal carbsG;
    private BigDecimal proteinG;
    private BigDecimal fatG;
    private Integer waterMl;

    public MealCorrectionForm() {
    }

    public MealCorrectionForm(String description, Integer kcal, BigDecimal carbsG,
            BigDecimal proteinG, BigDecimal fatG, Integer waterMl) {
        this.description = description;
        this.kcal = kcal;
        this.carbsG = carbsG;
        this.proteinG = proteinG;
        this.fatG = fatG;
        this.waterMl = waterMl;
    }

    /**
     * The description to store: what was typed, or what was already there.
     *
     * <p>An athlete correcting only the calories should not have to retype the meal, and a blank field
     * must not blank the row — the description is what makes the numbers reviewable at all.
     *
     * <p>Not sanitised for markup here, because it is rendered with {@code th:text} and escaped at the
     * point of display. What it is is capped, so a paste of a whole recipe cannot fail the update.
     */
    public String cleanDescription(String existing) {
        String typed = description == null ? "" : description.strip();
        if (typed.isEmpty()) {
            return existing;
        }
        return typed.length() > MealEstimate.MAX_DESCRIPTION
                ? typed.substring(0, MealEstimate.MAX_DESCRIPTION)
                : typed;
    }

    /** Calories, or null; anything outside the plausible range is dropped rather than stored. */
    public Integer kcal() {
        return inRange(kcal, MealEstimate.MAX_KCAL);
    }

    public BigDecimal carbsG() {
        return grams(carbsG);
    }

    public BigDecimal proteinG() {
        return grams(proteinG);
    }

    public BigDecimal fatG() {
        return grams(fatG);
    }

    public Integer waterMl() {
        return inRange(waterMl, MealEstimate.MAX_WATER_ML);
    }

    private static Integer inRange(Integer value, int max) {
        if (value == null || value < 0 || value > max) {
            return null;
        }
        return value;
    }

    private static BigDecimal grams(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.compareTo(MealEstimate.MAX_MACRO_G) > 0) {
            return null;
        }
        return value.setScale(1, java.math.RoundingMode.HALF_UP);
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getKcal() {
        return kcal;
    }

    public void setKcal(Integer kcal) {
        this.kcal = kcal;
    }

    public BigDecimal getCarbsG() {
        return carbsG;
    }

    public void setCarbsG(BigDecimal carbsG) {
        this.carbsG = carbsG;
    }

    public BigDecimal getProteinG() {
        return proteinG;
    }

    public void setProteinG(BigDecimal proteinG) {
        this.proteinG = proteinG;
    }

    public BigDecimal getFatG() {
        return fatG;
    }

    public void setFatG(BigDecimal fatG) {
        this.fatG = fatG;
    }

    public Integer getWaterMl() {
        return waterMl;
    }

    public void setWaterMl(Integer waterMl) {
        this.waterMl = waterMl;
    }
}
