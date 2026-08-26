package app.koraei.dto;

import java.util.EnumSet;
import java.util.Set;

import app.koraei.model.SorenessArea;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Form boundary for today's five-tap check-up and optional athlete feedback. */
public class DailyCheckInForm {

    @NotNull @Min(1) @Max(5)
    private Integer sleepQuality;
    @NotNull @Min(1) @Max(5)
    private Integer fatigueLevel;
    @NotNull @Min(1) @Max(5)
    private Integer sorenessLevel;
    @NotNull @Min(1) @Max(5)
    private Integer stressLevel;
    @NotNull @Min(1) @Max(5)
    private Integer motivationLevel;

    @Size(max = 9)
    private Set<SorenessArea> sorenessAreas = EnumSet.noneOf(SorenessArea.class);

    @Size(max = 500)
    private String feedback;

    public static DailyCheckInForm from(DailyCheckInView view) {
        DailyCheckInForm form = new DailyCheckInForm();
        form.sleepQuality = view.sleepQuality();
        form.fatigueLevel = view.fatigueLevel();
        form.sorenessLevel = view.sorenessLevel();
        form.stressLevel = view.stressLevel();
        form.motivationLevel = view.motivationLevel();
        form.sorenessAreas = view.sorenessAreas().isEmpty()
                ? EnumSet.noneOf(SorenessArea.class) : EnumSet.copyOf(view.sorenessAreas());
        form.feedback = view.feedback();
        return form;
    }

    public boolean isComplete() {
        return sleepQuality != null && fatigueLevel != null && sorenessLevel != null
                && stressLevel != null && motivationLevel != null;
    }

    public Integer getSleepQuality() { return sleepQuality; }
    public void setSleepQuality(Integer value) { this.sleepQuality = value; }
    public Integer getFatigueLevel() { return fatigueLevel; }
    public void setFatigueLevel(Integer value) { this.fatigueLevel = value; }
    public Integer getSorenessLevel() { return sorenessLevel; }
    public void setSorenessLevel(Integer value) { this.sorenessLevel = value; }
    public Integer getStressLevel() { return stressLevel; }
    public void setStressLevel(Integer value) { this.stressLevel = value; }
    public Integer getMotivationLevel() { return motivationLevel; }
    public void setMotivationLevel(Integer value) { this.motivationLevel = value; }
    public Set<SorenessArea> getSorenessAreas() { return sorenessAreas; }
    public void setSorenessAreas(Set<SorenessArea> value) {
        sorenessAreas = value == null || value.isEmpty()
                ? EnumSet.noneOf(SorenessArea.class) : EnumSet.copyOf(value);
    }
    public String getFeedback() { return feedback; }
    public void setFeedback(String value) { this.feedback = value; }
}
