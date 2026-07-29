package app.koraei.dto;

/**
 * The athlete's own ceilings for the nutrition monitor, as the form carries them.
 *
 * <p>Every field is an {@link Integer} and every one may be null, because null is the ordinary state
 * and it means something precise: "work this one out for me". An empty field therefore goes back to
 * the estimate rather than setting a ceiling of zero, which is what an athlete clearing a box
 * expects — and the reason none of these is an {@code int}.
 *
 * <p>A mutable class rather than a record because Spring binds it from the form by setters, and the
 * numeric fields have to accept an empty string as null. That is also why nothing here validates:
 * the bounds belong with the meaning of the numbers, in {@code NutritionTargets}, so the form and the
 * database cannot disagree about what is acceptable.
 */
public class MacroTargetForm {

    private Integer kcal;
    private Integer proteinG;
    private Integer carbsG;
    private Integer fatG;
    private Integer waterMl;

    public MacroTargetForm() {
    }

    public MacroTargetForm(Integer kcal, Integer proteinG, Integer carbsG, Integer fatG,
            Integer waterMl) {
        this.kcal = kcal;
        this.proteinG = proteinG;
        this.carbsG = carbsG;
        this.fatG = fatG;
        this.waterMl = waterMl;
    }

    /** True when the athlete has overridden at least one of the five. */
    public boolean hasAny() {
        return kcal != null || proteinG != null || carbsG != null || fatG != null || waterMl != null;
    }

    public Integer getKcal() {
        return kcal;
    }

    public void setKcal(Integer kcal) {
        this.kcal = kcal;
    }

    public Integer getProteinG() {
        return proteinG;
    }

    public void setProteinG(Integer proteinG) {
        this.proteinG = proteinG;
    }

    public Integer getCarbsG() {
        return carbsG;
    }

    public void setCarbsG(Integer carbsG) {
        this.carbsG = carbsG;
    }

    public Integer getFatG() {
        return fatG;
    }

    public void setFatG(Integer fatG) {
        this.fatG = fatG;
    }

    public Integer getWaterMl() {
        return waterMl;
    }

    public void setWaterMl(Integer waterMl) {
        this.waterMl = waterMl;
    }
}
