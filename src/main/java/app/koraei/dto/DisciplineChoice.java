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

    /**
     * The discipline this one is done on the same day as, as a {@link SportType} id, or blank.
     *
     * <p>"Faccio palestra e poi camminata sempre nello stesso giorno, percio' devo poterle unire in
     * modo che la programmazione capisca che deve metterle nello stesso giorno."
     *
     * <p>A plain String with no annotation, read through the enum below: anything that is not a
     * declarable sport becomes no pairing at all rather than a rejected form. This is a preference,
     * and a hand-made value should cost the athlete nothing.
     */
    private String sameDayAs;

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
        // Both, not one or the other. This used to keep only the kilometres for a distance sport
        // and only the sessions for the rest, which meant a runner who wrote "15 km a week" had
        // declared no sessions at all - and the dashboard's percentage counts sessions, so their
        // running was left out of both the numerator and the denominator. An athlete training six
        // times a week read "0% of the 3 sessions you set yourself" and was counted as doing
        // nothing. A week is a number of sessions whatever the sport; distance is the extra a
        // runner or a cyclist can add, and dropping it for a gym session is right because there
        // is no distance to drop.
        return new AthleteDiscipline(type, type.isDistanceBased() ? weeklyKm : null, weeklySessions,
                partner(type));
    }

    /**
     * The declared partner, or null.
     *
     * <p>Null for anything that is not one of the sports somebody can declare, and null for itself:
     * "on the same day as itself" is not a statement. Which disciplines are actually selected is
     * settled when the set is stored — a pairing pointing at a discipline that was unticked in the
     * same submission is dropped there, where the whole set is visible.
     */
    private SportType partner(SportType self) {
        if (sameDayAs == null || sameDayAs.isBlank()) {
            return null;
        }
        for (SportType candidate : SportType.declarable()) {
            if (candidate.id().equals(sameDayAs) && candidate != self) {
                return candidate;
            }
        }
        return null;
    }

    /** True when a distance means something for this sport; the template adds a km field for it. */
    public String getSameDayAs() {
        return sameDayAs;
    }

    public void setSameDayAs(String sameDayAs) {
        this.sameDayAs = sameDayAs;
    }

    public boolean isDistanceBased() {
        return SportType.normalize(sport).isDistanceBased();
    }

    /** Lower-cased name, for building the {@code sport.*} message key in the template. */
    /** Whether the weekly-kilometres box belongs beside this one. See SportType.declaresWeeklyKm. */
    public boolean isWeeklyKmAsked() {
        return sport != null && SportType.valueOf(sport).declaresWeeklyKm();
    }

    /**
     * Which group of goals folds open under this discipline, or blank when it has none.
     *
     * <p>The page reads it to filter the goal rows: everything with this suffix belongs inside this
     * discipline's own fold. Blank for walking and trail, which have nothing to be training *for*
     * beyond doing them — and an empty fold under a checkbox promises something that is not there.
     */
    public String getGoalCategory() {
        SportType parsed = sport == null ? null : SportType.valueOf(sport);
        return parsed == null || parsed.goalCategory() == null
                ? "" : parsed.goalCategory().messageSuffix();
    }

    /** Whether anything opens under it at all. */
    public boolean isHasGoals() {
        return !getGoalCategory().isEmpty();
    }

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
