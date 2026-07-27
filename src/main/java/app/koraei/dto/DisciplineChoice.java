package app.koraei.dto;

import app.koraei.model.SportType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;

/**
 * One row of the "what do you train?" list on the profile form.
 *
 * <p>A mutable bean rather than a record because Spring's form binding writes into it, and because
 * the form shows *every* selectable sport whether or not the athlete picked it — the checkbox state
 * is part of the row, not the absence of the row. That also keeps the indexes in
 * {@code disciplines[0].weeklyKm} stable between the GET and the POST, which is what makes indexed
 * binding work at all.
 *
 * <p>The ranges match the CHECK constraints in V8. They are wide but finite: there to catch a typed
 * extra zero, not to have an opinion about anyone's training.
 */
public class DisciplineChoice {

    private String sport;
    private boolean selected;

    @DecimalMin(value = "0.0", message = "{validation.weeklyKm.range}")
    @DecimalMax(value = "2000.0", message = "{validation.weeklyKm.range}")
    private BigDecimal weeklyKm;

    @Min(value = 0, message = "{validation.weeklySessions.range}")
    @Max(value = 21, message = "{validation.weeklySessions.range}")
    private Integer weeklySessions;

    public DisciplineChoice() {
        // Spring instantiates one per indexed field during binding.
    }

    public DisciplineChoice(SportType sport) {
        this.sport = sport.id();
    }

    /**
     * The row as something to store, or {@code null} when the athlete did not tick it.
     *
     * <p>Targets are cleared for the unit this sport does not use, so a value left behind by
     * switching a checkbox on and off cannot be saved against the wrong column.
     */
    public AthleteDiscipline toDiscipline() {
        if (!selected) {
            return null;
        }
        SportType type = SportType.normalize(sport);
        return type.isDistanceBased()
                ? new AthleteDiscipline(type, weeklyKm, null)
                : new AthleteDiscipline(type, null, weeklySessions);
    }

    /** True when this row asks for a distance; the template shows one field or the other. */
    public boolean isDistanceBased() {
        return SportType.normalize(sport).isDistanceBased();
    }

    /** Lower-cased name, for building the {@code sport.*} message key in the template. */
    public String getMessageSuffix() {
        return SportType.normalize(sport).id().toLowerCase(java.util.Locale.ROOT);
    }

    public String getSport() {
        return sport;
    }

    public void setSport(String sport) {
        this.sport = sport;
    }

    public boolean isSelected() {
        return selected;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public BigDecimal getWeeklyKm() {
        return weeklyKm;
    }

    public void setWeeklyKm(BigDecimal weeklyKm) {
        this.weeklyKm = weeklyKm;
    }

    public Integer getWeeklySessions() {
        return weeklySessions;
    }

    public void setWeeklySessions(Integer weeklySessions) {
        this.weeklySessions = weeklySessions;
    }
}
