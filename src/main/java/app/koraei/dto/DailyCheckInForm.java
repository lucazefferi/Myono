package app.koraei.dto;

import java.util.EnumSet;
import java.util.Set;

import app.koraei.model.SorenessArea;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The five tap-only answers submitted by the daily check-in.
 *
 * <p>All values are nullable until touched. That distinction is intentional: a default value would
 * let an athlete submit an answer they never chose. Bean Validation guards the HTTP boundary and
 * the service repeats the range check as defence in depth.
 */
public class DailyCheckInForm {

    @NotNull
    @Min(1)
    @Max(5)
    private Integer sleepQuality;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer fatigueLevel;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer sorenessLevel;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer stressLevel;

    @NotNull
    @Min(1)
    @Max(5)
    private Integer motivationLevel;

    @Size(max = 9)
    private Set<SorenessArea> sorenessAreas = EnumSet.noneOf(SorenessArea.class);

    public static DailyCheckInForm from(DailyCheckInView view) {
        DailyCheckInForm form = new DailyCheckInForm();
        form.sleepQuality = view.sleepQuality();
        form.fatigueLevel = view.fatigueLevel();
        form.sorenessLevel = view.sorenessLevel();
        form.stressLevel = view.stressLevel();
        form.motivationLevel = view.motivationLevel();
        form.sorenessAreas = view.sorenessAreas().isEmpty()
                ? EnumSet.noneOf(SorenessArea.class)
                : EnumSet.copyOf(view.sorenessAreas());
        return form;
    }

    public boolean isComplete() {
        return sleepQuality != null && fatigueLevel != null && sorenessLevel != null
                && stressLevel != null && motivationLevel != null;
    }

    public Integer getSleepQuality() {
        return sleepQuality;
    }

    public void setSleepQuality(Integer sleepQuality) {
        this.sleepQuality = sleepQuality;
    }

    public Integer getFatigueLevel() {
        return fatigueLevel;
    }

    public void setFatigueLevel(Integer fatigueLevel) {
        this.fatigueLevel = fatigueLevel;
    }

    public Integer getSorenessLevel() {
        return sorenessLevel;
    }

    public void setSorenessLevel(Integer sorenessLevel) {
        this.sorenessLevel = sorenessLevel;
    }

    public Integer getStressLevel() {
        return stressLevel;
    }

    public void setStressLevel(Integer stressLevel) {
        this.stressLevel = stressLevel;
    }

    public Integer getMotivationLevel() {
        return motivationLevel;
    }

    public void setMotivationLevel(Integer motivationLevel) {
        this.motivationLevel = motivationLevel;
    }

    public Set<SorenessArea> getSorenessAreas() {
        return sorenessAreas;
    }

    public void setSorenessAreas(Set<SorenessArea> sorenessAreas) {
        this.sorenessAreas = sorenessAreas == null || sorenessAreas.isEmpty()
                ? EnumSet.noneOf(SorenessArea.class)
                : EnumSet.copyOf(sorenessAreas);
    }
}
