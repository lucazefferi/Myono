package app.hybrx.dto;

/**
 * The athlete's own ceilings for the nutrition monitor, as the form carries them.
 *
 * <p>There were five and there are four: hydration is gone from the monitor, and a ceiling that
 * cannot be seen anywhere is worse than none — it is a number the athlete believes they have put to
 * work. La colonna che lo teneva - {@code users.target_water_ml} - e' stata tolta con la migrazione
 * V56, quando la pulizia e' stata chiesta: una colonna che nessun codice nomina piu' e' un campo che
 * il prossimo schema deve spiegare a chi lo legge.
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
 *
 * <p>Serializzabile dal 26/09 (taglio 6, D2): un rifiuto senza script torna con il modulo com'era
 * scritto, e il flash sta nella sessione - come {@code ManualActivityForm}.
 */
public class MacroTargetForm implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private Integer kcal;
    private Integer proteinG;
    private Integer carbsG;
    private Integer fatG;

    public MacroTargetForm() {
    }

    public MacroTargetForm(Integer kcal, Integer proteinG, Integer carbsG, Integer fatG) {
        this.kcal = kcal;
        this.proteinG = proteinG;
        this.carbsG = carbsG;
        this.fatG = fatG;
    }

    /** True when the athlete has overridden at least one of the four. */
    public boolean hasAny() {
        return kcal != null || proteinG != null || carbsG != null || fatG != null;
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
}
